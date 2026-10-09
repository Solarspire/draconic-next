package net.solarspire.draconicnext.common.armor;

import net.solarspire.draconicnext.api.energy.EnergyLimits;
import net.solarspire.draconicnext.api.energy.EnergyState;
import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.item.PortableEnergyData;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import java.util.function.Function;

/**
 * Energy of tools, bows and armor in the shared {@code portable_energy} component. External handlers see receive-only
 * stores (gear never exports energy); gameplay drains energy directly with {@link #drain}.
 */
public final class EquipmentEnergy {
    private EquipmentEnergy() {}
    public static PortableEnergyData data(ItemStack stack) {
        return stack.getOrDefault(DraconicNext.content().portableEnergy.get(), PortableEnergyData.EMPTY);
    }
    public static long stored(ItemStack stack, long capacity) { return Math.min(data(stack).energy(), capacity); }
    public static void set(ItemStack stack, long energy) {
        stack.set(DraconicNext.content().portableEnergy.get(), data(stack).withEnergy(Math.max(0, energy)));
    }
    /** Removes up to {@code amount}, returning what was removed. */
    public static long drain(ItemStack stack, long capacity, long amount) {
        long stored = stored(stack, capacity), removed = Math.clamp(amount, 0, stored);
        if (removed > 0) set(stack, stored - removed);
        return removed;
    }
    public static EnergyStore detached(ItemStack stack, EnergyLimits limits) {
        EnergyStore store = DraconicNext.core().createEnergyStore(limits);
        store.restore(new EnergyState(Math.min(data(stack).energy(), limits.capacity()), limits));
        return store;
    }
    public static EnergyStore live(ItemStack stack, Function<ItemStack, EnergyLimits> limitsOf) { return live(stack, limitsOf, changed -> {}); }
    /** A live store; {@code onChange} runs after every committed change (e.g. to refresh attribute components). */
    public static EnergyStore live(ItemStack stack, Function<ItemStack, EnergyLimits> limitsOf, java.util.function.Consumer<ItemStack> onChange) {
        return new EnergyStore() {
            @Override public long amount() { return detached(stack, limits()).amount(); }
            @Override public EnergyLimits limits() { return limitsOf.apply(stack); }
            @Override public long insert(long amount, boolean simulate) { return transfer(amount, simulate, true); }
            @Override public long extract(long amount, boolean simulate) { return transfer(amount, simulate, false); }
            private long transfer(long amount, boolean simulate, boolean insert) {
                EnergyStore store = detached(stack, limits());
                long changed = insert ? store.insert(amount, simulate) : store.extract(amount, simulate);
                if (!simulate && changed > 0) { set(stack, store.amount()); onChange.accept(stack); }
                return changed;
            }
            @Override public EnergyState snapshot() { return detached(stack, limits()).snapshot(); }
            @Override public void restore(EnergyState state) {
                if (!state.limits().equals(limits())) throw new IllegalArgumentException("Item energy limits changed during transaction");
                set(stack, state.amount());
                onChange.accept(stack);
            }
            @Override public void configure(EnergyLimits limits) {
                if (!limits.equals(limits())) throw new IllegalArgumentException("Item limits are determined by tier and upgrades");
            }
        };
    }
    public static boolean barVisible(ItemStack stack, long capacity) { return stored(stack, capacity) < capacity; }
    public static int barWidth(ItemStack stack, long capacity) {
        return capacity <= 0 ? 0 : (int) Math.round(13D * stored(stack, capacity) / capacity);
    }
    /** Charge bar from magenta (empty) through violet to cyan (full). */
    public static int barColor(ItemStack stack, long capacity) {
        float fraction = capacity <= 0 ? 0 : (float) ((double) stored(stack, capacity) / capacity);
        return Mth.hsvToRgb(0.83F - 0.33F * Math.clamp(fraction, 0F, 1F), 0.85F, 1F);
    }
    public static Component tooltip(ItemStack stack, long capacity) {
        return Component.translatable("info.draconicnext.gear_energy",
                net.solarspire.draconicnext.common.tools.ToolTooltips.formatNumber(stored(stack, capacity)),
                net.solarspire.draconicnext.common.tools.ToolTooltips.formatNumber(capacity))
                .withStyle(net.minecraft.ChatFormatting.GRAY);
    }
}
