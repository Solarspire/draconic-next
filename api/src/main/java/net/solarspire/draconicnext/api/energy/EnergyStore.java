package net.solarspire.draconicnext.api.energy;

/** Server-thread-owned storage. Simulation must never mutate state. */
public interface EnergyStore {
    long amount();
    EnergyLimits limits();
    long insert(long requested, boolean simulate);
    long extract(long requested, boolean simulate);
    EnergyState snapshot();
    void restore(EnergyState state);
    /** Captures all mutable transfer state, including forwarding budgets. Not a persistence format. */
    default Runnable rollbackPoint() {
        EnergyState state = snapshot();
        return () -> restore(state);
    }

    /** Shrinking capacity clamps existing charge; changing limits is not an energy transfer. */
    void configure(EnergyLimits limits);
}
