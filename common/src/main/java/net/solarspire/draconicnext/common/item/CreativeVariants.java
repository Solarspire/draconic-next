package net.solarspire.draconicnext.common.item;

import net.solarspire.draconicnext.api.tools.ToolUpgrade;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.tools.UpgradableItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Creative tab (and therefore JEI/EMI) entries per item: energy items appear empty and fully charged, and upgradable
 * ones also as a charged showcase build: every upgrade raised one level at a time, in upgrade order, while the item's
 * upgrade capacity allows.
 */
public final class CreativeVariants {
    private CreativeVariants() {}
    public static List<ItemStack> of(Item item) {
        List<ItemStack> stacks = new ArrayList<>();
        ItemStack base = new ItemStack(item);
        stacks.add(base);
        if (!(item instanceof EnergyItem energy)) return stacks;
        add(stacks, charged(energy, base.copy()));
        if (item instanceof UpgradableItem upgradable && showcase(upgradable, base.copy()) instanceof ItemStack built) add(stacks, charged(energy, built));
        return stacks;
    }
    private static ItemStack showcase(UpgradableItem item, ItemStack stack) {
        var rules = DraconicNext.core().toolRules();
        List<ToolUpgrade> upgrades = item.validUpgrades(stack).stream().sorted(Comparator.comparingInt(ToolUpgrade::ordinal)).toList();
        int budget = item.upgradeBudget(stack);
        boolean raised = true, any = false;
        while (raised) {
            raised = false;
            for (ToolUpgrade upgrade : upgrades) {
                int level = UpgradableItem.level(stack, upgrade);
                if (level >= item.maxUpgradeLevel(stack, upgrade)) continue;
                int cost = rules.upgradePoints(level + 1) - rules.upgradePoints(level);
                if (budget >= 0 && UpgradableItem.pointsUsed(stack) + cost > budget) continue;
                UpgradableItem.setLevel(stack, upgrade, level + 1);
                raised = any = true;
            }
        }
        return any ? stack : null;
    }
    private static ItemStack charged(EnergyItem energy, ItemStack stack) {
        long capacity = energy.detachedEnergy(stack).limits().capacity();
        stack.set(DraconicNext.content().portableEnergy.get(), CapacitorItem.data(stack).withEnergy(capacity));
        return stack;
    }
    private static void add(List<ItemStack> stacks, ItemStack stack) {
        for (ItemStack existing : stacks) if (ItemStack.isSameItemSameComponents(existing, stack)) return;
        stacks.add(stack);
    }
}
