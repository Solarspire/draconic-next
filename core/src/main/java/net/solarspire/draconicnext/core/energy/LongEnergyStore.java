package net.solarspire.draconicnext.core.energy;

import net.solarspire.draconicnext.api.energy.EnergyLimits;
import net.solarspire.draconicnext.api.energy.EnergyState;
import net.solarspire.draconicnext.api.energy.EnergyStore;
import java.util.Objects;

public final class LongEnergyStore implements EnergyStore {
    private long amount;
    private EnergyLimits limits;

    public LongEnergyStore(EnergyLimits limits) { this.limits = Objects.requireNonNull(limits); }
    @Override public long amount() { return amount; }
    @Override public EnergyLimits limits() { return limits; }

    @Override
    public long insert(long requested, boolean simulate) {
        requireNonNegative(requested);
        long accepted = Math.min(requested, Math.min(limits.receive(), limits.capacity() - amount));
        if (!simulate) amount += accepted;
        return accepted;
    }

    @Override
    public long extract(long requested, boolean simulate) {
        requireNonNegative(requested);
        long extracted = Math.min(requested, Math.min(limits.extract(), amount));
        if (!simulate) amount -= extracted;
        return extracted;
    }

    @Override public EnergyState snapshot() { return new EnergyState(amount, limits); }
    @Override public void restore(EnergyState state) { Objects.requireNonNull(state); amount = state.amount(); limits = state.limits(); }
    @Override public void configure(EnergyLimits limits) { this.limits = Objects.requireNonNull(limits); amount = Math.min(amount, limits.capacity()); }

    private static void requireNonNegative(long value) {
        if (value < 0) throw new IllegalArgumentException("Energy request must be non-negative");
    }
}
