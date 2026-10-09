package net.solarspire.draconicnext.common.transport;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import java.util.function.Consumer;

/** Used on the End exit-portal bedrock while the dragon lives, it starts the egg ritual (docs/next/transport.md section 4). */
public final class EnderEnergyManipulatorItem extends Item {
    public EnderEnergyManipulatorItem(Properties properties) { super(properties); }

    @Override public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        var player = context.getPlayer();
        var placement = EnderEnergyManipulatorEntity.placement(level, context.getClickedPos());
        if (placement != EnderEnergyManipulatorEntity.Placement.OK) {
            if (player != null) player.sendSystemMessage(Component.translatable(switch (placement) {
                case RUNNING -> "info.de.ender_energy_manipulator.running.msg";
                case NO_DRAGON -> "info.de.ender_energy_manipulator.dead.msg";
                default -> "info.de.ender_energy_manipulator.location.msg";
            }).withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL;
        }
        var entity = TransportContent.get().manipulatorEntity.get().create(level, EntitySpawnReason.TRIGGERED);
        if (entity == null) return InteractionResult.FAIL;
        var pos = context.getClickedPos();
        entity.setPos(pos.getX() + .5, pos.getY() + 1.2, pos.getZ() + .5);
        level.addFreshEntity(entity);
        ItemStack stack = context.getItemInHand();
        if (player != null) stack.consume(1, player); else stack.shrink(1);
        return InteractionResult.SUCCESS;
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("info.de.ender_energy_manipulator.info.txt"));
        tooltip.accept(Component.translatable("info.de.ender_energy_manipulator.info2.txt"));
    }
}
