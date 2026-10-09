package net.solarspire.draconicnext.core.machine;

import net.solarspire.draconicnext.api.energy.*;
import net.solarspire.draconicnext.api.machine.*;
import net.solarspire.draconicnext.core.energy.LongEnergyStore;

/** docs/next/machines.md section 1. */
public final class GeneratorEngine implements GeneratorController {
    private static final EnergyLimits LIMITS = new EnergyLimits(200_000, 0, 4_000);
    private static final int MAX_BURN = 5, HEAT_GAIN = 25, HEAT_LOSS = 8, COLD_YIELD = 12, WARM_BONUS = 12;
    /** A new item is only consumed below this share of the buffer (per mille). */
    private static final long REFUEL_BELOW = 900;
    private final EnergyStore energy = new LongEnergyStore(LIMITS);
    private int remaining, duration, heat;

    @Override public EnergyStore energy() { return energy; }
    @Override public int heat() { return heat; }
    @Override public boolean needsFuel(boolean powered) {
        return !powered && remaining == 0 && energy.amount() * 1000 < LIMITS.capacity() * REFUEL_BELOW;
    }
    @Override public void refuel(int ticks) {
        if (ticks <= 0) throw new IllegalArgumentException("Fuel must burn for a positive number of ticks");
        if (remaining > 0) throw new IllegalStateException("Generator already has burning fuel");
        duration = remaining = ticks;
    }
    @Override public long tick(boolean powered) {
        long space = LIMITS.capacity() - energy.amount();
        if (powered || remaining == 0 || space == 0) {
            heat = Math.max(0, heat - HEAT_LOSS);
            return 0;
        }
        int burned = Math.min(remaining, burnRate(space));
        long generated = Math.min(space, (long) burned * (COLD_YIELD * MAX_HEAT + WARM_BONUS * heat) / MAX_HEAT);
        remaining -= burned;
        if (remaining == 0) duration = 0;
        heat = Math.min(MAX_HEAT, heat + HEAT_GAIN);
        energy.restore(new EnergyState(energy.amount() + generated, LIMITS));
        return generated;
    }
    /** Full rate while at most half charged, then proportional to the free share of the buffer (at least one). */
    private static int burnRate(long free) {
        if (free * 2 >= LIMITS.capacity()) return MAX_BURN;
        return (int) Math.max(1, Math.ceilDiv(MAX_BURN * 2 * free, LIMITS.capacity()));
    }
    @Override public GeneratorState snapshot() { return new GeneratorState(GeneratorState.SCHEMA, remaining, duration, heat, energy.snapshot()); }
    @Override public void restore(GeneratorState state) {
        if (!state.energy().limits().equals(LIMITS)) throw new IllegalArgumentException("Invalid generator energy limits");
        energy.restore(state.energy()); remaining = state.fuelRemaining(); duration = state.fuelDuration(); heat = state.heat();
    }
}
