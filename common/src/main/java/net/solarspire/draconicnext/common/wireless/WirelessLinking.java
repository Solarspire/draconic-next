package net.solarspire.draconicnext.common.wireless;

import net.solarspire.draconicnext.api.crystal.WirelessCrystalController;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.CrystalBlockEntity;
import net.solarspire.draconicnext.api.crystal.GridPosition;
import net.solarspire.draconicnext.api.crystal.WirelessReceiver;
import net.minecraft.core.BlockPos;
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

    /** Called before the clicked block reacts. Blocks without energy keep their normal use, such as opening a chest. */
    public static InteractionResult useFirst(UseOnContext context) { return use(context, true); }

    /**
     * Called when the binder is used on a block that is not a crystal. Passes unless the binder holds a wireless
     * crystal in this dimension. The crystal uses the clicked face if it exposes energy, otherwise the machine's
     * nearest energy port. Using it on any part of a linked machine unlinks it.
     */
    public static InteractionResult useOnDevice(UseOnContext context) { return use(context, false); }

    private static InteractionResult use(UseOnContext context, boolean first) {
        Level level = context.getLevel();
        var player = context.getPlayer();
        GlobalPos selected = context.getItemInHand().get(DraconicNext.content().binderTarget.get());
        BlockPos clicked = context.getClickedPos();
        BlockEntity device = level.getBlockEntity(clicked);
        if (player == null || selected == null || CrystalNode.of(device) != null) return InteractionResult.PASS;
        boolean machine = device != null || EnergyDevices.structural(level, clicked);
        if (!selected.dimension().equals(level.dimension()) || !level.hasChunkAt(selected.pos()) && (level.isClientSide() || !machine)) return InteractionResult.PASS;
        BlockEntity origin = CrystalNode.selected(level, selected.pos(), clicked);
        if (origin == null && !level.hasChunkAt(selected.pos()) && !(EnergyDevices.ports(level, clicked, context.getClickedFace(), false).isEmpty()
                && EnergyDevices.ports(level, clicked, context.getClickedFace(), true).isEmpty())) {
            if (player instanceof ServerPlayer serverPlayer) serverPlayer.sendSystemMessage(Component.translatable("eNet.de.thisRangeLimit.info"), true);
            return InteractionResult.FAIL;
        }
        if (!(origin instanceof WirelessCrystalBlockEntity crystal)) return InteractionResult.PASS;
        // The client cannot see other mods' energy; the server decides whether the block keeps its normal use.
        if (level.isClientSide()) return machine ? InteractionResult.SUCCESS : InteractionResult.PASS;
        WirelessCrystalController controller = crystal.controller();
        GridPosition linked = linkedReceiver(level, controller, clicked);
        var ports = linked != null ? java.util.List.<EnergyDevices.Port>of()
                : EnergyDevices.ports(level, clicked, context.getClickedFace(), controller.inputMode());
        if (linked == null && ports.isEmpty() && (first || !machine)) return InteractionResult.PASS;
        if (!level.mayInteract(player, selected.pos()) || !level.mayInteract(player, clicked)) return InteractionResult.FAIL;
        WirelessCrystalController.ReceiverLink result = WirelessCrystalController.ReceiverLink.INVALID;
        if (linked != null) {
            result = controller.toggleReceiver(linked, context.getClickedFace().get3DDataValue());
        } else for (EnergyDevices.Port port : ports) {
            // A large machine can have some of its ports out of reach.
            result = controller.toggleReceiver(CrystalBlockEntity.grid(port.pos()), port.side().get3DDataValue());
            if (result != WirelessCrystalController.ReceiverLink.OUT_OF_RANGE) break;
        }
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

    /** The receiver that already serves the machine at a position, whichever of its blocks was clicked. */
    private static GridPosition linkedReceiver(Level level, WirelessCrystalController controller, BlockPos clicked) {
        BlockPos root = EnergyDevices.root(level, clicked);
        for (WirelessReceiver receiver : controller.receivers()) {
            BlockPos pos = CrystalBlockEntity.blockPos(receiver.position());
            if (pos.equals(clicked) || root != null && level.hasChunkAt(pos) && root.equals(EnergyDevices.root(level, pos))) return receiver.position();
        }
        return null;
    }
}
