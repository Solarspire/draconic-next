package net.solarspire.draconicnext.common.machines;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;
import java.util.function.Consumer;

/** Tooltip: stored mob, tier and what the tier means. */
public final class StabilizedSpawnerItem extends BlockItem {
    public StabilizedSpawnerItem(Block block, Properties properties) { super(block, properties); }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, tooltip, flag);
        var content = MachinesContent.get();
        var soul = stack.get(content.mobSoul.get());
        if (soul != null) {
            Component mob = BuiltInRegistries.ENTITY_TYPE.getOptional(soul).map(type -> type.getDescription()).orElse(Component.literal(soul.toString()));
            tooltip.accept(Component.translatable("msg.spawnerInfo1.txt").append(": ").append(mob).withStyle(ChatFormatting.GRAY));
        }
        int tier = stack.getOrDefault(content.spawnerTier.get(), 0);
        var rules = MachinesContent.rules().spawnerTier(tier);
        tooltip.accept(Component.translatable("msg.spawnerInfo4.txt").append(": ")
                .append(Component.translatable("gui.draconicnext.spawner_tier." + tier)).withStyle(ChatFormatting.GRAY));
        tooltip.accept((rules.requiresPlayer() ? Component.translatable("info.draconicnext.spawner.player", rules.playerRange())
                : Component.translatable("info.draconicnext.spawner.no_player")).withStyle(ChatFormatting.DARK_GRAY));
        tooltip.accept(Component.translatable("msg.spawnerInfo3.txt").append(": ").append(Component.translatable(rules.ignoreSpawnRules() ? "gui.yes" : "gui.no")).withStyle(ChatFormatting.DARK_GRAY));
        tooltip.accept(Component.translatable("info.draconicnext.spawner.batch", rules.batch(), Math.round(MachinesContent.config().spawnerIntervals()
                .get(Math.clamp(tier, 0, 3)) / 2D) / 10D).withStyle(ChatFormatting.DARK_GRAY));
    }
}
