package net.solarspire.draconicnext.core.reactor;

import net.solarspire.draconicnext.api.reactor.ReactorController;
import net.solarspire.draconicnext.api.reactor.ReactorPhase;
import net.solarspire.draconicnext.api.reactor.ReactorSignal;
import net.solarspire.draconicnext.api.reactor.ReactorState;
import java.util.Objects;

/**
 * Draconic Next reactor model ({@code docs/next/reactor.md}): a throttled reaction with lag, heat that relaxes towards a
 * reaction-set equilibrium, a heat-squared containment upkeep, back-pressure from a full reservoir, thermal runaway,
 * and failure through integrated containment stress. Deterministic: no randomness in the simulation.
 */
public final class ReactorSimulation implements ReactorController {
    // region Model constants (spec section 7)
    static final double MIN_PRIME_FUEL = 648;
    static final double IGNITION = 2000, FLAME_OUT = 800, SUSTAIN_SPAN = 700, PRIME_CEILING = 2500, OFFLINE_HEAT = 100;
    static final double RUNAWAY_ONSET = 7500, RUNAWAY_SPAN = 2000, OVERHEAT = 9000, FAIL_SAFE_HEAT = 8500;
    static final double HEAT_PER_FLUX = 4480, BACK_PRESSURE_HEAT = 0.6, PRIME_HEATING = 5;
    static final double NOMINAL_GENERATION = 750_000, NOMINAL_BURN = 0.072, NOMINAL_UPKEEP = 120_000, UPKEEP_REFERENCE_HEAT = 4500;
    static final double CHAOS_UPKEEP = 1.5, YIELD_EXPONENT = 0.4, SCALE_EXPONENT = 0.75;
    static final double CONTAINMENT_PER_UNIT = 5_000, RESERVOIR_TICKS = 100;
    static final double FLUX_LAG = 40, SCRAM_LAG = 30, BASE_THERMAL_LAG = 400, MASS_THERMAL_LAG = 800, DECAY_HEAT = 2;
    static final double PRIME_FIELD = 0.25, IGNITION_FIELD = 0.5, RESTART_FIELD = 0.2;
    static final double DEFICIT_LEVEL = 0.3, DEFICIT_TICKS = 500, OVERHEAT_TICKS = 400, RECOVERY_TICKS = 1800;
    static final double FAIL_SAFE_STRESS = 0.25, FAIL_SAFE_FUEL = 0.03, FAIL_SAFE_FIELD = 0.2, LOAD_FOLLOW_FILL = 0.9, LOAD_FOLLOW_FLOOR = 0.25, LOAD_FOLLOW_MIN = 0.45;
    static final double UNSTABLE_STRESS = 0.3, CRITICAL_STRESS = 0.7, COOLED_REACTION = 0.02;
    static final double LOSS_FAILURE_HEAT = 2500, LOSS_BURST_HEAT = 800;
    // endregion

    private final double outputMultiplier, fuelUsageMultiplier;
    private ReactorPhase phase = ReactorPhase.INVALID;
    private boolean structureValid, failSafe;
    private double fuel, chaos, temperature = ReactorState.AMBIENT, flux, drive = ReactorState.DEFAULT_DRIVE, stress, containment, maxContainment;
    private long reservoir, maxReservoir;
    /** A stabilizer loss failed containment outside {@link #tick()}; reported by the next tick. */
    private boolean failurePending;

    public ReactorSimulation(double outputMultiplier, double fuelUsageMultiplier) {
        if (!Double.isFinite(outputMultiplier) || !Double.isFinite(fuelUsageMultiplier) || outputMultiplier < 0 || fuelUsageMultiplier < 0) {
            throw new IllegalArgumentException("Reactor multipliers must be finite and non-negative");
        }
        this.outputMultiplier = outputMultiplier;
        this.fuelUsageMultiplier = fuelUsageMultiplier;
    }

    // region Derived quantities
    private double mass() { return fuel + chaos; }
    private double massRatio() { return Math.min(1, mass() / FUEL_CAPACITY); }
    private double freshFraction() { return mass() > 0 ? fuel / mass() : 0; }
    private double burnUp() { return mass() > 0 ? chaos / mass() : 0; }
    private double field() { return maxContainment > 0 ? containment / maxContainment : 0; }
    private double fill() { return maxReservoir > 0 ? reservoir / (double) maxReservoir : 0; }
    private double thermalLag() { return BASE_THERMAL_LAG + MASS_THERMAL_LAG * massRatio(); }
    private double decayLag() { return thermalLag() * (1 + DECAY_HEAT * burnUp()); }
    private static double clamp(double value, double min, double max) { return Math.max(min, Math.min(max, value)); }
    private static double square(double value) { return value * value; }
    private static double runaway(double heat) { return heat > RUNAWAY_ONSET ? 1 + square((heat - RUNAWAY_ONSET) / RUNAWAY_SPAN) : 1; }
    private static double sustain(double heat) { return clamp((heat - FLAME_OUT) / SUSTAIN_SPAN, 0, 1); }
    private static double heatWeight(double heat) { return clamp((heat - 1000) / 3500, 0, 1.5); }
    private boolean reacting() { return phase == ReactorPhase.RUNNING || phase == ReactorPhase.STOPPING; }
    private boolean stressSource() { return temperature > OVERHEAT || field() < DEFICIT_LEVEL && heatWeight(temperature) > 0; }
    private long reservoirCapacity() {
        double capacity = RESERVOIR_TICKS * NOMINAL_GENERATION * Math.pow(massRatio(), SCALE_EXPONENT) * outputMultiplier;
        return Math.max(1, (long) Math.min(capacity, Long.MAX_VALUE / 4D));
    }
    private double upkeep() {
        if (maxContainment <= 0) return 0;
        return NOMINAL_UPKEEP * Math.pow(massRatio(), 2D / 3D) * square(temperature / UPKEEP_REFERENCE_HEAT)
                * (1 + CHAOS_UPKEEP * burnUp()) * (1 + stress);
    }
    // endregion

    // region Controls
    @Override public void setStructureValid(boolean valid) {
        structureValid = valid;
        if (phase == ReactorPhase.BEYOND_HOPE) return;
        if (!valid) { phase = ReactorPhase.INVALID; flux = 0; return; }
        if (phase == ReactorPhase.INVALID) {
            if (temperature > OFFLINE_HEAT) phase = ReactorPhase.COOLING;
            else goCold();
        }
    }
    @Override public void setFuel(double fuel, double chaos) {
        if (phase != ReactorPhase.COLD && phase != ReactorPhase.INVALID) throw new IllegalStateException("Fuel can only change while offline");
        if (!Double.isFinite(fuel) || !Double.isFinite(chaos) || fuel < 0 || chaos < 0 || !Double.isFinite(fuel + chaos)) {
            throw new IllegalArgumentException("Invalid reactor fuel");
        }
        this.fuel = fuel;
        this.chaos = chaos;
    }
    @Override public boolean exchange(double fuelIn, double chaosOut) {
        if (phase == ReactorPhase.BEYOND_HOPE || !Double.isFinite(fuelIn) || !Double.isFinite(chaosOut) || fuelIn < 0) return false;
        double newFuel = fuel + fuelIn, newChaos = chaos - chaosOut;
        if (newChaos < -1e-6 || fuelIn > 0 && newFuel + newChaos > FUEL_CAPACITY + 1e-6) return false;
        fuel = newFuel;
        chaos = Math.max(0, newChaos);
        return true;
    }
    @Override public void setFailSafe(boolean enabled) { failSafe = enabled; }
    @Override public void setDrive(double drive) {
        if (Double.isNaN(drive)) throw new IllegalArgumentException("Drive must be a number");
        if (phase != ReactorPhase.BEYOND_HOPE) this.drive = clamp(drive, 0, ReactorState.MAX_DRIVE);
    }
    @Override public boolean canCharge() {
        return structureValid && (phase == ReactorPhase.COLD || phase == ReactorPhase.COOLING) && fuel >= MIN_PRIME_FUEL;
    }
    @Override public boolean canActivate() {
        if (!structureValid || fuel <= 0 || temperature < IGNITION) return false;
        return switch (phase) {
            case WARMING_UP -> field() >= IGNITION_FIELD;
            case STOPPING, COOLING -> field() >= RESTART_FIELD && maxReservoir > 0;
            default -> false;
        };
    }
    @Override public boolean canStop() { return phase == ReactorPhase.RUNNING || phase == ReactorPhase.WARMING_UP; }
    @Override public boolean charge() {
        if (!canCharge()) return false;
        maxContainment = CONTAINMENT_PER_UNIT * mass();
        containment = Math.min(containment, maxContainment);
        maxReservoir = Math.max(reservoirCapacity(), reservoir);
        phase = ReactorPhase.WARMING_UP;
        return true;
    }
    @Override public boolean activate() {
        if (!canActivate()) return false;
        phase = ReactorPhase.RUNNING;
        return true;
    }
    @Override public boolean shutdown() {
        if (phase == ReactorPhase.RUNNING) { phase = ReactorPhase.STOPPING; return true; }
        if (phase == ReactorPhase.WARMING_UP) { phase = ReactorPhase.COOLING; return true; }
        return false;
    }
    @Override public StructureLoss componentLost() {
        if (phase == ReactorPhase.BEYOND_HOPE) throw new IllegalStateException("Containment already failed");
        structureValid = false;
        boolean reacting = reacting();
        if (reacting && temperature >= LOSS_FAILURE_HEAT) {
            failContainment();
            failurePending = true;
            return StructureLoss.CONTAINMENT_FAILURE;
        }
        StructureLoss loss = reacting || temperature >= LOSS_BURST_HEAT ? StructureLoss.MINOR_EXPLOSION : StructureLoss.SAFE;
        phase = ReactorPhase.INVALID;
        flux = 0;
        return loss;
    }
    // endregion

    // region Energy
    @Override public long inject(long amount, boolean simulate) {
        if (amount <= 0) return 0;
        if (phase != ReactorPhase.WARMING_UP && phase != ReactorPhase.RUNNING && phase != ReactorPhase.STOPPING && phase != ReactorPhase.COOLING) return 0;
        long accepted = (long) Math.min((double) amount, Math.floor(maxContainment - containment));
        if (accepted <= 0) return 0;
        if (!simulate) containment = Math.min(maxContainment, containment + accepted);
        return accepted;
    }
    @Override public long extract(long amount, boolean simulate) {
        if (amount <= 0 || phase == ReactorPhase.BEYOND_HOPE) return 0;
        long moved = Math.min(amount, reservoir);
        if (!simulate) reservoir -= moved;
        return moved;
    }
    // endregion

    // region Simulation
    @Override public Tick tick() {
        Rates rates = switch (phase) {
            case INVALID, COLD -> idle();
            case WARMING_UP -> prime();
            case RUNNING, STOPPING -> react();
            case COOLING -> cool();
            case BEYOND_HOPE -> collapse();
        };
        boolean failed = failurePending;
        failurePending = false;
        return new Tick(rates, failed);
    }
    /** Offline or broken: heat and any leftover field bleed away. */
    private Rates idle() {
        flux = 0;
        temperature += (ReactorState.AMBIENT - temperature) / thermalLag();
        if (phase == ReactorPhase.COLD) { containment = 0; maxContainment = 0; }
        else containment *= 0.95;
        if (containment < 1) containment = 0;
        stress = Math.max(0, stress - 1 / RECOVERY_TICKS);
        return Rates.NONE;
    }
    /** Priming: a compressed field heats the core towards ignition. */
    private Rates prime() {
        flux = 0;
        if (field() >= PRIME_FIELD && temperature < PRIME_CEILING) temperature = Math.min(PRIME_CEILING, temperature + PRIME_HEATING * field());
        else if (field() < PRIME_FIELD) temperature += (ReactorState.AMBIENT - temperature) / decayLag();
        double upkeep = drainField();
        double change = updateStress();
        return new Rates(0, upkeep, 0, change);
    }
    private Rates react() {
        boolean stopping = phase == ReactorPhase.STOPPING;
        double target = 0;
        if (!stopping && fuel > 0) {
            double effectiveDrive = drive;
            if (failSafe && fill() > LOAD_FOLLOW_FILL) {
                double share = Math.max(LOAD_FOLLOW_FLOOR, 1 - (fill() - LOAD_FOLLOW_FILL) / (1 - LOAD_FOLLOW_FILL) * (1 - LOAD_FOLLOW_FLOOR));
                // Never throttle a healthy reaction into flame-out.
                effectiveDrive = Math.max(Math.min(drive, LOAD_FOLLOW_MIN), drive * share);
            }
            target = effectiveDrive * runaway(temperature) * sustain(temperature);
        }
        flux += (target - flux) / (stopping ? SCRAM_LAG : FLUX_LAG);
        if (flux < 1e-6) flux = 0;
        double scale = Math.pow(massRatio(), SCALE_EXPONENT);
        double burn = Math.min(fuel, NOMINAL_BURN * flux * scale * fuelUsageMultiplier);
        fuel -= burn;
        chaos += burn;
        if (fuel < 1e-9) fuel = 0;
        double generation = NOMINAL_GENERATION * flux * scale * Math.pow(freshFraction(), YIELD_EXPONENT) * outputMultiplier;
        double room = maxReservoir - reservoir;
        reservoir += (long) Math.min(room, generation);
        double backPressure = generation > room && generation > 0 ? (generation - room) / generation : 0;
        double equilibrium = ReactorState.AMBIENT + HEAT_PER_FLUX * flux * (1 + BACK_PRESSURE_HEAT * backPressure);
        temperature += (equilibrium - temperature) / (stopping ? decayLag() : thermalLag());
        double upkeep = drainField();
        double change = updateStress();
        if (stress >= 1) {
            failContainment();
            failurePending = true;
        } else if (!stopping) {
            if (fuel <= 0 || temperature < FLAME_OUT
                    || failSafe && (stress >= FAIL_SAFE_STRESS || temperature >= FAIL_SAFE_HEAT || freshFraction() < FAIL_SAFE_FUEL || field() < FAIL_SAFE_FIELD)) {
                phase = ReactorPhase.STOPPING;
            }
        } else if (flux < COOLED_REACTION) {
            flux = 0;
            phase = ReactorPhase.COOLING;
        }
        return new Rates(generation, upkeep, burn, change);
    }
    /** After the reaction: decay heat bleeds away while the field must still hold. */
    private Rates cool() {
        flux = 0;
        temperature += (ReactorState.AMBIENT - temperature) / decayLag();
        double upkeep = drainField();
        double change = updateStress();
        if (stress >= 1) {
            failContainment();
            failurePending = true;
        } else if (temperature <= OFFLINE_HEAT) {
            goCold();
        }
        return new Rates(0, upkeep, 0, change);
    }
    /** Failed containment: heat climbs towards the top of the scale, the field dies, nothing comes out. */
    private Rates collapse() {
        temperature += (HEAT_DISPLAY_MAX - temperature) / 200;
        containment *= 0.97;
        if (containment < 1) containment = 0;
        return Rates.NONE;
    }
    private double drainField() {
        double upkeep = upkeep();
        containment = Math.max(0, containment - upkeep);
        return upkeep;
    }
    private double updateStress() {
        double rise = 0;
        if (field() < DEFICIT_LEVEL) rise += (DEFICIT_LEVEL - field()) / DEFICIT_LEVEL * heatWeight(temperature) / DEFICIT_TICKS;
        if (temperature > OVERHEAT) rise += (temperature - OVERHEAT) / 1000 / OVERHEAT_TICKS;
        double before = stress;
        stress = rise > 0 ? Math.min(1, stress + rise) : Math.max(0, stress - 1 / RECOVERY_TICKS);
        return stress - before;
    }
    private void failContainment() {
        phase = ReactorPhase.BEYOND_HOPE;
        stress = 1;
    }
    private void goCold() {
        phase = structureValid ? ReactorPhase.COLD : ReactorPhase.INVALID;
        flux = 0;
        stress = 0;
        containment = 0;
        maxContainment = 0;
    }
    // endregion

    // region Readouts
    @Override public Stability stability() {
        if (phase == ReactorPhase.BEYOND_HOPE) return Stability.FAILING;
        if (stress >= CRITICAL_STRESS) return Stability.CRITICAL;
        if (stress >= UNSTABLE_STRESS) return Stability.UNSTABLE;
        if (stress > 0 || stressSource() || phase == ReactorPhase.RUNNING && temperature > RUNAWAY_ONSET) return Stability.STRAINED;
        return Stability.STABLE;
    }
    @Override public int signal(ReactorSignal signal) {
        double fraction = switch (signal) {
            case HEAT, HEAT_INV -> temperature / HEAT_DISPLAY_MAX;
            case CONTAINMENT, CONTAINMENT_INV -> field();
            case RESERVOIR, RESERVOIR_INV -> fill();
            case FUEL, FUEL_INV -> burnUp();
            case STRESS, STRESS_INV -> stress;
        };
        int value = (int) Math.ceil(15 * clamp(fraction, 0, 1) - 1e-9);
        boolean inverted = switch (signal) {
            case HEAT_INV, CONTAINMENT_INV, RESERVOIR_INV, FUEL_INV, STRESS_INV -> true;
            default -> false;
        };
        return inverted ? 15 - value : value;
    }
    @Override public double coreDiameter() {
        double heatShare = clamp((temperature - ReactorState.AMBIENT) / HEAT_DISPLAY_MAX, 0, 1);
        return 0.75 + 3.25 * Math.cbrt(massRatio()) * (1 + 0.2 * heatShare);
    }
    @Override public int explosionRadius(double scale) {
        if (!Double.isFinite(scale) || scale < 0) throw new IllegalArgumentException("Explosion scale must be finite and non-negative");
        return (int) Math.round(scale * (24 + 300 * Math.pow(massRatio(), 0.6) * (0.9 + 0.2 * burnUp())));
    }
    @Override public ReactorState snapshot() {
        return new ReactorState(ReactorState.SCHEMA, phase, structureValid, failSafe, fuel, chaos, temperature, flux, drive, stress,
                containment, maxContainment, reservoir, maxReservoir);
    }
    @Override public void restore(ReactorState state) {
        Objects.requireNonNull(state);
        phase = state.phase(); structureValid = state.structureValid(); failSafe = state.failSafe();
        fuel = state.fuel(); chaos = state.chaos(); temperature = state.temperature(); flux = state.flux(); drive = state.drive();
        stress = state.stress(); containment = state.containment(); maxContainment = state.maxContainment();
        reservoir = state.reservoir(); maxReservoir = state.maxReservoir();
        failurePending = false;
    }
    // endregion
}
