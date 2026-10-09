package net.solarspire.draconicnext.fabric;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.item.CapacitorItem;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import team.reborn.energy.api.EnergyStorage;

/** Optional bridge. Component exchanges use the caller's item transaction. */
public final class FabricItemEnergyAdapter implements EnergyStorage {
    private final ContainerItemContext context;
    public FabricItemEnergyAdapter(ContainerItemContext context) { this.context = context; }
    @Override public long getAmount() {
        var stack = context.getItemVariant().toStack();
        return stack.getItem() instanceof net.solarspire.draconicnext.common.item.EnergyItem capacitor ? capacitor.detachedEnergy(stack).amount() : 0;
    }
    @Override public long getCapacity() {
        var stack = context.getItemVariant().toStack();
        return stack.getItem() instanceof net.solarspire.draconicnext.common.item.EnergyItem capacitor ? capacitor.detachedEnergy(stack).limits().capacity() : 0;
    }
    @Override public boolean supportsInsertion() { return true; }
    @Override public boolean supportsExtraction() { return true; }
    @Override public long insert(long amount, TransactionContext transaction) { return transfer(amount, transaction, true); }
    @Override public long extract(long amount, TransactionContext transaction) { return transfer(amount, transaction, false); }
    private long transfer(long amount, TransactionContext transaction, boolean insert) {
        if (amount < 0) throw new IllegalArgumentException("Negative energy request");
        var variant = context.getItemVariant();
        var stack = variant.toStack();
        if (variant.isBlank() || context.getAmount() != 1 || !(stack.getItem() instanceof net.solarspire.draconicnext.common.item.EnergyItem capacitor)) return 0;
        var store = capacitor.detachedEnergy(stack);
        long moved = insert ? store.insert(amount, false) : store.extract(amount, false);
        if (moved == 0) return 0;
        stack.set(DraconicNext.content().portableEnergy.get(), CapacitorItem.data(stack).withEnergy(store.amount()));
        var replacement = ItemVariant.of(stack);
        return replacement.equals(variant) || context.exchange(replacement, 1, transaction) == 1 ? moved : 0;
    }
}
