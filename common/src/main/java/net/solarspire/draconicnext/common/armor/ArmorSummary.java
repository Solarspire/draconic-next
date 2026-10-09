package net.solarspire.draconicnext.common.armor;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;

/** Snapshot of the DE armor a player wears, recomputed whenever needed. */
public final class ArmorSummary {
    /** Worn pieces in piece order (boots, leggings, chestplate, helmet). */
    public final List<ItemStack> stacks = new ArrayList<>();
    public final List<DraconicArmorItem> items = new ArrayList<>();
    /** {@code meanRecovery}: mean entropy recovery rating of the worn pieces. */
    public float maxPoints, points, meanRecovery, fireProtection;
    public long energy, maxEnergy;
    public boolean hasDraconic;

    /** Returns null when the player wears no DE armor. */
    public static ArmorSummary of(Player player) {
        ArmorSummary summary = null;
        float recovery = 0;
        for (int piece = 0; piece < 4; piece++) {
            ItemStack stack = player.getItemBySlot(DraconicArmorItem.SLOTS[piece]);
            if (!(stack.getItem() instanceof DraconicArmorItem armor) || armor.piece() != piece) continue;
            if (summary == null) summary = new ArmorSummary();
            summary.stacks.add(stack);
            summary.items.add(armor);
            float capacity = armor.shieldCapacity(stack);
            summary.points += Math.min(DraconicArmorItem.shield(stack).points(), capacity);
            summary.maxPoints += capacity;
            recovery += armor.recoveryRate(stack);
            summary.energy = saturatingAdd(summary.energy, armor.stored(stack));
            summary.maxEnergy = saturatingAdd(summary.maxEnergy, armor.capacity(stack));
            summary.hasDraconic |= armor.tier() >= 1;
            summary.fireProtection += armor.fireProtection();
        }
        if (summary != null) summary.meanRecovery = recovery / summary.stacks.size();
        return summary;
    }
    /** The worn piece of a slot index (0 boots .. 3 helmet), or null. */
    public DraconicArmorItem item(int piece) {
        for (DraconicArmorItem item : items) if (item.piece() == piece) return item;
        return null;
    }
    public ItemStack stack(int piece) {
        for (int i = 0; i < items.size(); i++) if (items.get(i).piece() == piece) return stacks.get(i);
        return ItemStack.EMPTY;
    }
    private static long saturatingAdd(long a, long b) { return a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b; }
}
