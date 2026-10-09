package net.solarspire.draconicnext.common.transport;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Place-item key. The server repeats the player's block ray trace, adds the held stack
 * to a placed item display it hits, or creates one against the clicked face when the space is free and buildable.
 */
public record PlaceItemPayload() implements CustomPacketPayload {
    public static final PlaceItemPayload INSTANCE = new PlaceItemPayload();
    public static final Type<PlaceItemPayload> TYPE = new Type<>(DraconicNext.id("place_item"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PlaceItemPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);
    @Override public Type<PlaceItemPayload> type() { return TYPE; }

    public static void handle(PlaceItemPayload payload, ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || !player.mayBuild()) return;
        if (!(player.pick(player.blockInteractionRange(), 1, false) instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        InteractionHand hand = player.getMainHandItem().isEmpty() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack stack = player.getItemInHand(hand);
        if (stack.isEmpty()) return;
        var level = player.level();
        BlockPos clicked = hit.getBlockPos(), beside = clicked.relative(hit.getDirection());
        for (BlockPos target : new BlockPos[]{clicked, beside}) {
            if (level.getBlockEntity(target) instanceof PlacedItemBlockEntity placed && level.mayInteract(player, target)) {
                if (placed.insert(stack)) player.setItemInHand(hand, stack.isEmpty() ? ItemStack.EMPTY : stack);
                return;
            }
        }
        if (!level.getBlockState(beside).isAir() || !level.mayInteract(player, beside) || !player.mayUseItemAt(beside, hit.getDirection(), stack)
                || !level.getWorldBorder().isWithinBounds(beside) || level.isOutsideBuildHeight(beside)) return;
        var state = TransportContent.get().placedItem.get().defaultBlockState().setValue(PlacedItemBlock.FACING, hit.getDirection().getOpposite());
        if (!level.setBlock(beside, state, Block.UPDATE_ALL)) return;
        if (level.getBlockEntity(beside) instanceof PlacedItemBlockEntity placed) {
            placed.insert(stack);
            player.setItemInHand(hand, stack.isEmpty() ? ItemStack.EMPTY : stack);
        }
    }
}
