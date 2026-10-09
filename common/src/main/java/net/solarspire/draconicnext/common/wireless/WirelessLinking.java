package net.solarspire.draconicnext.common.wireless;

import net.solarspire.draconicnext.api.crystal.WirelessCrystalController;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.CrystalBlockEntity;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Binder support for linking a selected wireless crystal to an arbitrary energy device. */
public final class WirelessLinking {
    private WirelessLinking() {}

    /**
     * Called when the binder is used on a block entity that is not a crystal. Passes unless the binder holds a
     * wireless crystal in this dimension. The clicked face is the side the crystal will access.
     */
    public static InteractionResult useOnDevice(UseOnContext context) {
        Level level = context.getLevel();
        var player = context.getPlayer();
        GlobalPos selected = context.getItemInHand().get(DraconicNext.content().binderTarget.get());
        BlockEntity device = level.getBlockEntity(context.getClickedPos());
        if (player == null || selected == null || device == null || CrystalNode.of(device) != null) return InteractionResult.PASS;
        if (!selected.dimension().equals(level.dimension()) || !level.hasChunkAt(selected.pos())) return InteractionResult.PASS;
        if (!(level.getBlockEntity(selected.pos()) instanceof WirelessCrystalBlockEntity crystal)) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!level.mayInteract(player, selected.pos()) || !level.mayInteract(player, context.getClickedPos())) return InteractionResult.FAIL;
        WirelessCrystalController.ReceiverLink result = crystal.controller().toggleReceiver(
                CrystalBlockEntity.grid(context.getClickedPos()), context.getClickedFace().get3DDataValue());
        if (result == WirelessCrystalController.ReceiverLink.LINKED || result == WirelessCrystalController.ReceiverLink.UNLINKED) crystal.linksChanged();
        String key = switch (result) {
            case LINKED -> "eNet.de.devicesLinked.info";
            case UNLINKED -> "eNet.de.linkBroken.info";
            case LIMIT_REACHED -> "eNet.de.maxReceivers.info";
            case OUT_OF_RANGE -> "eNet.de.thisRangeLimit.info";
            case INVALID -> "eNet.de.deviceInvalid.info";
        };
        if (player instanceof ServerPlayer serverPlayer) serverPlayer.sendSystemMessage(Component.translatable(key), true);
        return result == WirelessCrystalController.ReceiverLink.LINKED || result == WirelessCrystalController.ReceiverLink.UNLINKED
                ? InteractionResult.SUCCESS : InteractionResult.FAIL;
    }
}
