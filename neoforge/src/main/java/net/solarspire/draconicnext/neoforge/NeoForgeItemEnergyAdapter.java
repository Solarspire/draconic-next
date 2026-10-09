package net.solarspire.draconicnext.neoforge;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.item.CapacitorItem;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/** ItemAccess owns mutation and rollback; no mutable stack is retained across transfers. */
public final class NeoForgeItemEnergyAdapter implements EnergyHandler {
    private final ItemAccess access;
    public NeoForgeItemEnergyAdapter(ItemAccess access) { this.access = access; }
    @Override public long getAmountAsLong() {
        var stack = access.getResource().toStack();
        return stack.getItem() instanceof net.solarspire.draconicnext.common.item.EnergyItem capacitor ? capacitor.detachedEnergy(stack).amount() : 0;
    }
    @Override public long getCapacityAsLong() {
        var stack = access.getResource().toStack();
        return stack.getItem() instanceof net.solarspire.draconicnext.common.item.EnergyItem capacitor ? capacitor.detachedEnergy(stack).limits().capacity() : 0;
    }
    @Override public int insert(int amount, TransactionContext transaction) { return transfer(amount, transaction, true); }
    @Override public int extract(int amount, TransactionContext transaction) { return transfer(amount, transaction, false); }
    private int transfer(int amount, TransactionContext transaction, boolean insert) {
        if (amount < 0) throw new IllegalArgumentException("Negative energy request");
        var resource = access.getResource();
        var stack = resource.toStack();
        if (access.getAmount() != 1 || !(stack.getItem() instanceof net.solarspire.draconicnext.common.item.EnergyItem capacitor)) return 0;
        var store = capacitor.detachedEnergy(stack);
        int moved = (int) (insert ? store.insert(amount, false) : store.extract(amount, false));
        if (moved == 0) return 0;
        var replacement = resource.with(DraconicNext.content().portableEnergy.get(), CapacitorItem.data(stack).withEnergy(store.amount()));
        return replacement.equals(resource) || access.exchange(replacement, 1, transaction) == 1 ? moved : 0;
    }
}
