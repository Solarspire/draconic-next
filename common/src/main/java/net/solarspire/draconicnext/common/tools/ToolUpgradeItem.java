package net.solarspire.draconicnext.common.tools;

import net.solarspire.draconicnext.api.tools.ToolUpgrade;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import java.util.function.Consumer;

/**
 * One upgrade key item per upgrade type. Keys sit in a fusion injector beside the recipe
 * ingredients and are returned rather than consumed (see {@link FusionTransform#keeps}).
 */
public final class ToolUpgradeItem extends Item {
    private final ToolUpgrade upgrade;
    public ToolUpgradeItem(Properties properties, ToolUpgrade upgrade) { super(properties); this.upgrade = upgrade; }
    public ToolUpgrade upgrade() { return upgrade; }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("info.draconicnext.upgrade_key", upgrade.maxLevel()).withStyle(ChatFormatting.GRAY));
    }
}
