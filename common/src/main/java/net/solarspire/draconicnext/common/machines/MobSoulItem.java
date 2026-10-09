package net.solarspire.draconicnext.common.machines;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import java.util.function.Consumer;

/** A mob's soul: sets a stabilized spawner's mob, or sneak-use on a block to release the mob (single use). */
public final class MobSoulItem extends Item {
    public MobSoulItem(Properties properties) { super(properties); }

    /** Stored entity type; souls without data hold a pig. */
    public static EntityType<?> entityType(ItemStack stack) {
        var id = stack.get(MachinesContent.get().mobSoul.get());
        return id == null ? net.minecraft.world.entity.EntityTypes.PIG : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(net.minecraft.world.entity.EntityTypes.PIG);
    }
    @Override public Component getName(ItemStack stack) {
        return Component.translatable("item.draconicnext.mob_soul.named", entityType(stack).getDescription());
    }
    @Override public InteractionResult useOn(UseOnContext context) {
        var player = context.getPlayer();
        if (player == null || !player.isShiftKeyDown()) return InteractionResult.PASS;
        if (context.getLevel() instanceof ServerLevel level) {
            ItemStack stack = context.getItemInHand();
            BlockPos pos = context.getClickedPos().relative(context.getClickedFace());
            var entity = entityType(stack).create(level, EntitySpawnReason.SPAWN_ITEM_USE);
            if (entity == null) return InteractionResult.FAIL;
            entity.snapTo(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, player.getYRot(), 0);
            if (entity instanceof Mob mob) mob.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.SPAWN_ITEM_USE, null);
            if (level.addFreshEntity(entity) && !player.hasInfiniteMaterials()) stack.shrink(1);
        }
        return InteractionResult.SUCCESS;
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("info.mobSoul1.txt").withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("info.mobSoul2.txt").withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("info.mobSoul3.txt").withStyle(ChatFormatting.DARK_GRAY));
    }
}
