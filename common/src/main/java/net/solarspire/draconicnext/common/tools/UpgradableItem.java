package net.solarspire.draconicnext.common.tools;

import net.solarspire.draconicnext.api.tools.ToolUpgrade;
import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.world.item.ItemStack;
import java.util.Set;

/**
 * Items accepting upgrade keys through fusion. Levels live in the {@code draconicnext:tool_upgrades} component;
 * tools, bows, armor and capacitors implement this. The total of {@code upgradePoints} over installed levels may not
 * exceed {@link #upgradeBudget} (docs/next/gear.md section 2).
 */
public interface UpgradableItem {
    Set<ToolUpgrade> validUpgrades(ItemStack stack);
    int maxUpgradeLevel(ItemStack stack, ToolUpgrade upgrade);
    /** Upgrade points the item can hold; negative for unlimited. */
    int upgradeBudget(ItemStack stack);

    static ToolData.Upgrades upgrades(ItemStack stack) {
        return stack.getOrDefault(ToolsContent.get().upgrades.get(), ToolData.Upgrades.EMPTY);
    }
    static int level(ItemStack stack, ToolUpgrade upgrade) { return upgrades(stack).level(upgrade); }
    /** Points used by every valid upgrade installed on the stack. */
    static int pointsUsed(ItemStack stack) {
        if (!(stack.getItem() instanceof UpgradableItem item)) return 0;
        int points = 0;
        for (ToolUpgrade upgrade : item.validUpgrades(stack)) points += DraconicNext.core().toolRules().upgradePoints(level(stack, upgrade));
        return points;
    }
    static void setLevel(ItemStack stack, ToolUpgrade upgrade, int level) {
        stack.set(ToolsContent.get().upgrades.get(), upgrades(stack).with(upgrade, level));
        // Attack damage and capacity (which decides whether a tool is powered) change the melee attributes.
        if (stack.getItem() instanceof ToolItem tool) tool.refreshAttributes(stack);
    }
}
