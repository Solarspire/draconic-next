package net.solarspire.draconicnext.fabric;

import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.solarspire.draconicnext.common.block.EnergyOwner;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import team.reborn.energy.api.EnergyStorage;
import java.util.function.Supplier;

/** Block lookups share one endpoint-owned journal, so nested transactions never depend on lookup identity. */
final class FabricEnergyAdapter implements EnergyStorage {
    private final Supplier<EnergyStore> store;
    private final Supplier<FabricNativeJournals.EnergyJournal> journal;
    FabricEnergyAdapter(EnergyStore store, Runnable changed) {
        this.store = () -> store;
        var journal = new FabricNativeJournals.EnergyJournal(this.store, changed);
        this.journal = () -> journal;
    }
    private FabricEnergyAdapter(EnergyOwner owner, Supplier<EnergyStore> store) { this.store = store; this.journal = () -> FabricNativeJournals.energy(owner); }
    static FabricEnergyAdapter forBlock(EnergyOwner owner, Supplier<EnergyStore> store) { return new FabricEnergyAdapter(owner, store); }
    @Override public long getAmount() { var current = store.get(); return current == null ? 0 : current.amount(); }
    @Override public long getCapacity() { var current = store.get(); return current == null ? 0 : current.limits().capacity(); }
    @Override public boolean supportsInsertion() { var current = store.get(); return current != null && current.limits().receive() > 0; }
    @Override public boolean supportsExtraction() { var current = store.get(); return current != null && current.limits().extract() > 0; }
    @Override public long insert(long amount, TransactionContext transaction) { return transfer(amount, transaction, true); }
    @Override public long extract(long amount, TransactionContext transaction) { return transfer(amount, transaction, false); }
    private long transfer(long amount, TransactionContext transaction, boolean insert) {
        if (amount < 0) throw new IllegalArgumentException("Negative energy request");
        var current = store.get(); if (current == null) return 0;
        journal.get().capture(transaction);
        return insert ? current.insert(amount, false) : current.extract(amount, false);
    }
}
