package net.solarspire.draconicnext.neoforge;

import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.solarspire.draconicnext.common.block.EnergyOwner;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import java.util.function.Supplier;

final class NeoForgeEnergyAdapter implements EnergyHandler {
    private final Supplier<EnergyStore> store;
    private final Supplier<NeoForgeNativeJournals.EnergyJournal> journal;
    NeoForgeEnergyAdapter(EnergyStore store, Runnable changed) {
        this.store = () -> store;
        var journal = new NeoForgeNativeJournals.EnergyJournal(this.store, changed);
        this.journal = () -> journal;
    }
    private NeoForgeEnergyAdapter(EnergyOwner owner, Supplier<EnergyStore> store) { this.store = store; this.journal = () -> NeoForgeNativeJournals.energy(owner); }
    static NeoForgeEnergyAdapter forBlock(EnergyOwner owner, Supplier<EnergyStore> store) { return new NeoForgeEnergyAdapter(owner, store); }
    public long getAmountAsLong() { var current = store.get(); return current == null ? 0 : current.amount(); }
    public long getCapacityAsLong() { var current = store.get(); return current == null ? 0 : current.limits().capacity(); }
    public int insert(int amount, TransactionContext transaction) { return transfer(amount, transaction, true); }
    public int extract(int amount, TransactionContext transaction) { return transfer(amount, transaction, false); }
    private int transfer(int amount, TransactionContext transaction, boolean insert) {
        if (amount < 0) throw new IllegalArgumentException("Negative energy request");
        var current = store.get(); if (current == null) return 0;
        journal.get().capture(transaction);
        return (int) (insert ? current.insert(amount, false) : current.extract(amount, false));
    }
}
