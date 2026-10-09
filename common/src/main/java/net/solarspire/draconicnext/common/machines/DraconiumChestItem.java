package net.solarspire.draconicnext.common.machines;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;
import java.util.function.Consumer;

/** A filled chest cannot be nested inside other container items. */
public final class DraconiumChestItem extends BlockItem {
    public DraconiumChestItem(Block block, Properties properties) { super(block, properties); }
    @Override public boolean canFitInsideContainerItems() { return false; }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, tooltip, flag);
        var contents = stack.get(MachinesContent.get().chestContents.get());
        if (contents != null && !contents.isEmpty()) {
            long stacks = contents.items().stream().filter(item -> !item.isEmpty()).count();
            tooltip.accept(Component.translatable("info.draconicnext.chest_contents", stacks).withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }
}
