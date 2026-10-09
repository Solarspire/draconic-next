package net.solarspire.draconicnext.core.energy;

import net.solarspire.draconicnext.api.energy.EnergyLimits;
import net.solarspire.draconicnext.api.energy.EnergyState;
import net.solarspire.draconicnext.api.energy.EnergyStore;
import java.util.Objects;

/**
 * Store with a per-tick bandwidth in each direction ({@code limits.receive()} / {@code limits.extract()} per tick,
 * not per call). {@link #refill()} starts a new tick; rollback points include the remaining budgets.
 */
final class MeteredEnergyStore implements EnergyStore {
    private long amount;
    private EnergyLimits limits;
    private long receiveBudget, extractBudget;

    MeteredEnergyStore(EnergyLimits limits) {
        this.limits = Objects.requireNonNull(limits);
        refill();
    }
    void refill() { receiveBudget = limits.receive(); extractBudget = limits.extract(); }
    @Override public long amount() { return amount; }
    @Override public EnergyLimits limits() { return limits; }
    @Override public long insert(long requested, boolean simulate) {
        if (requested < 0) throw new IllegalArgumentException("Energy request must be non-negative");
        long accepted = Math.min(requested, Math.min(receiveBudget, limits.capacity() - amount));
        if (!simulate) { amount += accepted; receiveBudget -= accepted; }
        return accepted;
    }
    @Override public long extract(long requested, boolean simulate) {
        if (requested < 0) throw new IllegalArgumentException("Energy request must be non-negative");
        long extracted = Math.min(requested, Math.min(extractBudget, amount));
        if (!simulate) { amount -= extracted; extractBudget -= extracted; }
        return extracted;
    }
    @Override public EnergyState snapshot() { return new EnergyState(amount, limits); }
    @Override public void restore(EnergyState state) {
        Objects.requireNonNull(state);
        amount = state.amount();
        limits = state.limits();
        receiveBudget = Math.min(receiveBudget, limits.receive());
        extractBudget = Math.min(extractBudget, limits.extract());
    }
    @Override public Runnable rollbackPoint() {
        long savedAmount = amount, savedReceive = receiveBudget, savedExtract = extractBudget;
        EnergyLimits savedLimits = limits;
        return () -> { amount = savedAmount; limits = savedLimits; receiveBudget = savedReceive; extractBudget = savedExtract; };
    }
    @Override public void configure(EnergyLimits limits) {
        this.limits = Objects.requireNonNull(limits);
        amount = Math.min(amount, limits.capacity());
        refill();
    }
}
