package net.solarspire.draconicnext.common.tools;

import net.minecraft.world.item.ItemStack;

/**
 * Weapons raising mob soul drop chances. The soul-drop handler divides the configured
 * drop chance by this level plus the reaper enchantment level; zero means no soul drops from this item.
 */
public interface ReaperItem {
    int reaperLevel(ItemStack stack);
}
