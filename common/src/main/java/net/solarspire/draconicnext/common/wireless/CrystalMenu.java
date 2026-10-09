package net.solarspire.draconicnext.common.wireless;

import net.solarspire.draconicnext.api.crystal.GridPosition;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.CrystalBlockEntity;
import net.solarspire.draconicnext.common.block.CrystalRelayBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

/**
 * Crystal screen menu: no slots; the server streams the crystal's links, wireless receivers and their
 * average transfer rates ({@code detectAndSendContainerChanges}) as a {@link CrystalFlowPayload} whenever they change.
 * Button ids: {@link #CLEAR_LINKS}, {@link #CLEAR_RECEIVERS}, {@link #UNLINK} + link index, {@link #UNLINK_RECEIVER} +
 * receiver index; each is validated against range, permissions and the current link lists.
 */
public final class CrystalMenu extends AbstractContainerMenu {
    public static final int CLEAR_LINKS = 0, CLEAR_RECEIVERS = 1, UNLINK = 1000, UNLINK_RECEIVER = 2000;
    private final BlockPos pos;
    private final Player player;
    private CrystalFlowPayload last;
    private int sinceSent;
    /** Client view, filled from {@link CrystalFlowPayload}. */
    private CrystalFlowPayload view = CrystalFlowPayload.EMPTY;

    public CrystalMenu(int id, Inventory inventory) { this(id, inventory, null); }
    private CrystalMenu(int id, Inventory inventory, BlockPos pos) {
        super(WirelessContent.get().menu.get(), id);
        this.pos = pos;
        this.player = inventory.player;
    }

    public static void open(ServerPlayer player, BlockPos pos, Component title) {
        player.openMenu(new MenuProvider() {
            @Override public Component getDisplayName() { return title; }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player opener) { return new CrystalMenu(id, inventory, pos.immutable()); }
        });
    }
    /** Title key, e.g. {@code energy_crystal.relay.basic}. */
    public static Component title(String type, int tier) {
        return Component.translatable("block.draconicnext.energy_crystal." + type + "." + WirelessContent.TIERS[tier]);
    }

    public CrystalFlowPayload view() { return view; }
    public void accept(CrystalFlowPayload payload) { view = payload; }

    // region server

    private BlockEntity crystal() {
        return pos == null || !player.level().hasChunkAt(pos) ? null : player.level().getBlockEntity(pos);
    }
    private CrystalNode node() { return CrystalNode.of(crystal()); }
    @Override public boolean stillValid(Player player) {
        return node() != null && player.distanceToSqr(Vec3.atCenterOf(pos)) <= 64;
    }
    private CrystalFlowPayload snapshot() {
        BlockEntity crystal = crystal();
        CrystalNode node = CrystalNode.of(crystal);
        if (node == null) return CrystalFlowPayload.EMPTY;
        List<BlockPos> links = new ArrayList<>();
        List<Long> linkFlows = new ArrayList<>();
        for (GridPosition link : node.controller().links()) {
            links.add(CrystalBlockEntity.blockPos(link));
            linkFlows.add(crystal instanceof CrystalBlockEntity relay ? relay.linkTransfer(link)
                    : crystal instanceof WirelessCrystalBlockEntity wireless ? wireless.linkTransfer(link) : 0L);
        }
        List<BlockPos> receivers = new ArrayList<>();
        List<Integer> sides = new ArrayList<>();
        List<Long> receiverFlows = new ArrayList<>();
        boolean wireless = crystal instanceof WirelessCrystalBlockEntity, input = false;
        if (crystal instanceof WirelessCrystalBlockEntity entity) {
            var controller = entity.controller();
            input = controller.inputMode();
            for (var receiver : controller.receivers()) {
                receivers.add(CrystalBlockEntity.blockPos(receiver.position()));
                sides.add(receiver.side());
                receiverFlows.add(controller.averageTransfer(receiver.position()));
            }
        }
        return new CrystalFlowPayload(containerId, pos, wireless, input, links, linkFlows, receivers, sides, receiverFlows);
    }
    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (!(player instanceof ServerPlayer serverPlayer) || pos == null) return;
        CrystalFlowPayload current = snapshot();
        // Changes go out at once; an unchanged view is refreshed every 2 seconds.
        if (!current.equals(last) || ++sinceSent >= 40) {
            last = current;
            sinceSent = 0;
            DraconicNext.platform().sendToPlayer(serverPlayer, current);
        }
    }
    @Override public void sendAllDataToRemote() {
        super.sendAllDataToRemote();
        last = null;
        broadcastChanges();
    }
    /** Unlink one or clear all: links are broken on both crystals. */
    @Override public boolean clickMenuButton(Player player, int button) {
        BlockEntity crystal = crystal();
        CrystalNode node = CrystalNode.of(crystal);
        if (node == null || !(player instanceof ServerPlayer) || !stillValid(player) || !player.mayBuild()
                || !player.level().mayInteract(player, pos)) return false;
        var controller = node.controller();
        if (button == CLEAR_LINKS) {
            for (GridPosition link : List.copyOf(controller.links())) unlink(node, link);
        } else if (button >= UNLINK && button < UNLINK + controller.links().size()) {
            unlink(node, controller.links().get(button - UNLINK));
        } else if (crystal instanceof WirelessCrystalBlockEntity wireless && button == CLEAR_RECEIVERS) {
            wireless.controller().clearReceivers();
        } else if (crystal instanceof WirelessCrystalBlockEntity wireless && button >= UNLINK_RECEIVER
                && button < UNLINK_RECEIVER + wireless.controller().receivers().size()) {
            wireless.controller().removeReceiver(wireless.controller().receivers().get(button - UNLINK_RECEIVER).position());
        } else return false;
        node.linksChanged();
        return true;
    }
    private void unlink(CrystalNode node, GridPosition target) {
        node.controller().removeLink(target);
        BlockPos targetPos = CrystalBlockEntity.blockPos(target);
        if (!player.level().hasChunkAt(targetPos)) return;
        CrystalNode other = CrystalNode.of(player.level().getBlockEntity(targetPos));
        if (other != null && other.controller().removeLink(node.controller().position())) other.linksChanged();
    }

    // endregion

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

    /** Crystal type names used by the title key. */
    public static String type(BlockEntity crystal) {
        if (crystal instanceof WirelessCrystalBlockEntity) return "wireless";
        return crystal != null && crystal.getBlockState().getBlock() instanceof CrystalRelayBlock relay && relay.direct() ? "crystal_io" : "relay";
    }
}
