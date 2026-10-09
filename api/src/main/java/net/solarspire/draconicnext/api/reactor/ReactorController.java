package net.solarspire.draconicnext.api.reactor;

/** Reactor simulation contract; the model is described in {@code docs/next/reactor.md}. */
public interface ReactorController {
    /** Installed material limit (fresh plus spent): twelve draconium blocks. */
    int FUEL_CAPACITY = 12 * 1296;
    /** Heat at the top of the heat gauge and of the heat comparator mode. */
    double HEAT_DISPLAY_MAX = 12000;
    /** Per-tick rates of the last simulation step: energy produced, containment drain, fuel burnt, stress change. */
    record Rates(double generation, double containmentUpkeep, double fuelBurn, double stressChange) {
        public static final Rates NONE = new Rates(0, 0, 0, 0);
    }
    record Tick(Rates rates, boolean containmentFailed) {}
    /** Consequence of losing a stabilizer from a formed structure. */
    enum StructureLoss { SAFE, MINOR_EXPLOSION, CONTAINMENT_FAILURE }
    /** Warning stage shown to the player. Persist by name, never by ordinal. */
    enum Stability { STABLE, STRAINED, UNSTABLE, CRITICAL, FAILING }
    void setStructureValid(boolean valid);
    /** Replaces installed fuel; only while offline. */
    void setFuel(double fuel, double chaos);
    /**
     * Live material exchange through the stabilizers, in any phase but {@code BEYOND_HOPE}: adds {@code fuelIn} fresh
     * fuel (at least 0) and takes {@code chaosOut} chaos out (negative gives back chaos taken out earlier). Refused, with
     * nothing changed, when chaos would go below zero or added fuel would pass the installed limit. Chaos given back is
     * never refused for room: it was in the core a moment ago.
     */
    boolean exchange(double fuelIn, double chaosOut);
    void setFailSafe(boolean enabled);
    /** Sets the throttle, clamped to 0..{@link ReactorState#MAX_DRIVE}; ignored once containment failed. */
    void setDrive(double drive);
    boolean canCharge();
    boolean canActivate();
    boolean canStop();
    boolean charge();
    boolean activate();
    boolean shutdown();
    /** Invalidates the formed structure after a stabilizer is removed; never called once containment failed. */
    StructureLoss componentLost();
    /** Feeds the containment field. */
    long inject(long amount, boolean simulate);
    /** Draws generated energy from the reservoir. */
    long extract(long amount, boolean simulate);
    Tick tick();
    Stability stability();
    /** Comparator strength for a component, from 0 to 15. */
    int signal(ReactorSignal signal);
    /** Visual and physical core diameter in blocks; also bounds block intrusion and entity contact. */
    double coreDiameter();
    /** Large explosion radius in blocks before world limits are applied. */
    int explosionRadius(double scale);
    ReactorState snapshot();
    void restore(ReactorState state);
}
