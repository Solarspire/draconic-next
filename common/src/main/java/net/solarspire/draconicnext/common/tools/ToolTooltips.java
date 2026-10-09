package net.solarspire.draconicnext.common.tools;

import net.solarspire.draconicnext.api.tools.ToolUpgrade;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Tooltip shared by tools, bows and armor: the energy line, then either the "Hold CTRL for Upgrades" hint or the
 * installed upgrades and the used upgrade capacity.
 */
public final class ToolTooltips {
    /** Client CTRL state; installed by {@code ToolsClient} so the dedicated server never loads client classes. */
    public static volatile BooleanSupplier controlDown = () -> false;

    private ToolTooltips() {}

    public static void append(ItemStack stack, List<ToolUpgrade> upgrades, int budget, long energy, long capacity, Consumer<Component> tooltip) {
        tooltip.accept(Component.translatable("info.draconicnext.gear_energy", formatNumber(energy), formatNumber(capacity)).withStyle(ChatFormatting.GRAY));
        upgrades(stack, upgrades, budget, tooltip);
    }
    public static void upgrades(ItemStack stack, List<ToolUpgrade> upgrades, int budget, Consumer<Component> tooltip) {
        if (upgrades.isEmpty()) return;
        if (!controlDown.getAsBoolean()) {
            tooltip.accept(Component.translatable("upgrade.de.holdCtrlForUpgrades.info", "", "").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        tooltip.accept(Component.translatable("upgrade.de.upgrades.info").withStyle(ChatFormatting.GOLD));
        for (ToolUpgrade upgrade : upgrades) {
            int level = UpgradableItem.level(stack, upgrade);
            tooltip.accept(Component.literal(" ").append(Component.translatable("upgrade.de." + upgrade.langKey() + ".name")).append(": ")
                    .append(Component.translatable("upgrade.level." + Math.clamp(level, 0, 4)).withStyle(level > 0 ? ChatFormatting.AQUA : ChatFormatting.DARK_GRAY))
                    .withStyle(ChatFormatting.GRAY));
        }
        if (budget >= 0) tooltip.accept(Component.translatable("upgrade.draconicnext.capacity", UpgradableItem.pointsUsed(stack), budget)
                .withStyle(ChatFormatting.DARK_PURPLE));
    }

    /** Compact energy numbers: {@code 950}, {@code 12.5K}, {@code 40M}, {@code 1.1G}... */
    public static String formatNumber(long value) {
        if (value < 1000L) return String.valueOf(value);
        String[] units = {"K", "M", "G", "T", "P", "E"};
        double scaled = value;
        int unit = -1;
        while (scaled >= 1000 && unit < units.length - 1) { scaled /= 1000; unit++; }
        String text = scaled >= 100 ? String.format(java.util.Locale.ROOT, "%.0f", scaled) : String.format(java.util.Locale.ROOT, "%.3g", scaled);
        if (text.contains(".")) text = text.replaceAll("0+$", "").replaceAll("\\.$", "");
        return text + units[unit];
    }
}
