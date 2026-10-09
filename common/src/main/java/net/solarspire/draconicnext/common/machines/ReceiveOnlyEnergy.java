package net.solarspire.draconicnext.common.machines;

import net.solarspire.draconicnext.api.energy.EnergyLimits;
import net.solarspire.draconicnext.api.energy.EnergyState;
import net.solarspire.draconicnext.api.energy.EnergyStore;

/** External view of a machine buffer: neighbours and items may insert, only the machine itself consumes. */
public final class ReceiveOnlyEnergy implements EnergyStore {
    private final EnergyStore store;
    public ReceiveOnlyEnergy(EnergyStore store) { this.store = store; }
    @Override public long amount() { return store.amount(); }
    @Override public EnergyLimits limits() { return new EnergyLimits(store.limits().capacity(), store.limits().receive(), 0); }
    @Override public long insert(long requested, boolean simulate) { return store.insert(requested, simulate); }
    @Override public long extract(long requested, boolean simulate) {
        if (requested < 0) throw new IllegalArgumentException("Negative energy request");
        return 0;
    }
    @Override public EnergyState snapshot() { return store.snapshot(); }
    @Override public void restore(EnergyState state) { store.restore(state); }
    @Override public void configure(EnergyLimits limits) { throw new UnsupportedOperationException("Machine input limits are fixed"); }
}
