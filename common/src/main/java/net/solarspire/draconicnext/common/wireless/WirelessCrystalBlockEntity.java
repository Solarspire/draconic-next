package net.solarspire.draconicnext.common.wireless;

import net.solarspire.draconicnext.api.crystal.*;
import net.solarspire.draconicnext.api.energy.EnergyLimits;
import net.solarspire.draconicnext.api.energy.EnergyState;
import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.CrystalBlockEntity;
import net.solarspire.draconicnext.common.block.EnergyOwner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Wireless energy crystal (docs/next/energy-network.md section 4): a network node that serves its linked devices
 * through the loader's native energy API in a rotating order with fair shares. It exposes no energy handler to
 * adjacent blocks.
 */
public final class WirelessCrystalBlockEntity extends BlockEntity implements EnergyOwner, CrystalNode {
    private static final int LEVEL_CHECK = 4, CHARGE_SYNC = 20;
    private final WirelessCrystalController controller;
    private final CrystalLinkFlows crystalFlows = new CrystalLinkFlows();
    private int[] flows = new int[0];
    private int[] linkFlows = new int[0];
    private long lastSyncedAmount = -1, lastObservedAmount = -1, lastSyncTick = Long.MIN_VALUE;
    /** Client presentation state; unused on the server. */
    public final CrystalEffects effects;

    public WirelessCrystalBlockEntity(BlockPos position, BlockState state) {
        super(WirelessContent.get().entity.get(), position, state);
        int tier = ((WirelessCrystalBlock) state.getBlock()).tier();
        var settings = DraconicNext.config().energyNet();
        controller = DraconicNext.core().createWirelessCrystal(CrystalBlockEntity.grid(position), tier,
                settings.crystalCapacity(tier), settings.wirelessMaxTransfer(tier));
        effects = new CrystalEffects(position.asLong());
    }

    @Override public WirelessCrystalController controller() { return controller; }
    @Override public EnergyStore energy() { return controller.energy(); }
    @Override public boolean acceptsEnergy(Direction side) { return false; }
    @Override public void linksChanged() {
        setChanged();
        if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, WirelessCrystalBlockEntity owner) {
        WirelessCrystalController controller = owner.controller;
        boolean linksChanged = false;
        long tick = level.getGameTime();

        // Network balancing. Unloaded nodes are skipped, never loaded.
        Map<GridPosition, CrystalNode> loaded = new HashMap<>();
        for (GridPosition target : controller.links()) {
            BlockPos targetPos = CrystalBlockEntity.blockPos(target);
            if (!level.hasChunkAt(targetPos)) continue;
            CrystalNode node = CrystalNode.of(level.getBlockEntity(targetPos));
            if (node == null) { controller.removeLink(target); linksChanged = true; }
            else loaded.put(target, node);
        }
        controller.tick(target -> {
            CrystalNode node = loaded.get(target);
            return node == null ? null : node.controller();
        }, (target, moved) -> {
            owner.crystalFlows.record(target, moved);
            CrystalNode node = loaded.get(target);
            if (node != null) node.setChanged();
        });
        owner.crystalFlows.endTick(controller.links());

        // Device service: rotating order, each device offered a fair share of what is left.
        EnergyStore energy = controller.energy();
        boolean input = controller.inputMode();
        List<WirelessReceiver> due = controller.due(tick);
        for (int i = 0; i < due.size(); i++) {
            WirelessReceiver receiver = due.get(i);
            BlockPos target = CrystalBlockEntity.blockPos(receiver.position());
            if (!level.hasChunkAt(target)) {
                controller.reportUnloaded(receiver.position(), tick);
                continue;
            }
            BlockEntity device = level.getBlockEntity(target);
            boolean crystal = CrystalNode.of(device) != null;
            long pool = input ? energy.limits().capacity() - energy.amount() : energy.amount();
            long offer = controller.share(pool, due.size() - i);
            Direction side = Direction.from3DDataValue(receiver.side());
            long moved = crystal || offer <= 0 ? 0 : input ? DraconicNext.platform().pullEnergy(level, target, side, energy, offer)
                    : DraconicNext.platform().pushEnergy(level, target, side, energy, offer);
            boolean missing = moved == 0 && !crystal && !DraconicNext.platform().hasEnergy(level, target, side);
            if (missing && owner.reroute(level, receiver)) {
                linksChanged = true;
                continue;
            }
            if (missing && EnergyDevices.root(level, target) == null) {
                // Part of a machine whose main block is not loaded.
                controller.reportUnloaded(receiver.position(), tick);
                continue;
            }
            if (crystal || missing && device == null) {
                if (controller.reportInvalid(receiver.position(), tick)) {
                    controller.removeReceiver(receiver.position());
                    linksChanged = true;
                }
                continue;
            }
            controller.reportTransfer(receiver.position(), tick, moved);
        }

        if (linksChanged) owner.linksChanged();
        if (owner.lastObservedAmount != energy.amount()) {
            owner.lastObservedAmount = energy.amount();
            owner.setChanged();
        }
        boolean flowsChanged = false;
        if (tick % LEVEL_CHECK == 0) {
            int[] current = owner.currentFlows();
            int[] links = owner.crystalFlows.levels(controller.links(), controller.linkRate());
            if (!Arrays.equals(current, owner.flows) || !Arrays.equals(links, owner.linkFlows)) {
                owner.flows = current;
                owner.linkFlows = links;
                flowsChanged = true;
            }
        }
        if (flowsChanged || owner.lastSyncedAmount != energy.amount() && tick - owner.lastSyncTick >= CHARGE_SYNC) {
            owner.lastSyncedAmount = energy.amount();
            owner.lastSyncTick = tick;
            level.sendBlockUpdated(pos, state, state, 2);
        }
    }

    /** Moves a link whose face exposes no energy to a reachable port of the same machine. */
    private boolean reroute(Level level, WirelessReceiver receiver) {
        BlockPos current = CrystalBlockEntity.blockPos(receiver.position());
        for (EnergyDevices.Port port : EnergyDevices.ports(level, current, Direction.from3DDataValue(receiver.side()), controller.inputMode())) {
            GridPosition target = CrystalBlockEntity.grid(port.pos());
            boolean taken = controller.links().contains(target) || !target.equals(receiver.position())
                    && controller.receivers().stream().anyMatch(other -> other.position().equals(target));
            if (taken || !controller.position().within(target, controller.receiverReach())) continue;
            controller.removeReceiver(receiver.position());
            return controller.toggleReceiver(target, port.side().get3DDataValue()) == WirelessCrystalController.ReceiverLink.LINKED;
        }
        return false;
    }

    private int[] currentFlows() {
        List<WirelessReceiver> receivers = controller.receivers();
        int[] result = new int[receivers.size()];
        for (int i = 0; i < result.length; i++) result[i] = controller.flowLevel(receivers.get(i).position());
        return result;
    }

    /** Server only: average energy per tick sent to a linked crystal, shown by the crystal screen. */
    public long linkTransfer(GridPosition target) { return crystalFlows.average(target); }
    /** Synced flow levels 0..15 for crystal links, in {@code controller().links()} order. */
    public int[] linkFlows() { return linkFlows; }
    /** Synced flow levels 0..15 for linked devices, in {@code controller().receivers()} order. */
    public int[] receiverFlows() { return flows; }

    /** Client presentation tick: eases beam power and moves energy sparks. */
    public static void clientTick(Level level, BlockPos pos, BlockState state, WirelessCrystalBlockEntity owner) {
        owner.effects.tick(owner.linkFlows, owner.flows, level.getRandom());
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        WirelessState snapshot = controller.wirelessSnapshot();
        output.putInt("schema", snapshot.schema());
        output.putLong("energy", snapshot.crystal().energy().amount());
        List<GridPosition> links = snapshot.crystal().links();
        int[] positions = new int[links.size() * 3];
        for (int i = 0; i < links.size(); i++) {
            GridPosition p = links.get(i);
            positions[i * 3] = p.x(); positions[i * 3 + 1] = p.y(); positions[i * 3 + 2] = p.z();
        }
        output.putIntArray("links", positions);
        output.putBoolean("input_mode", snapshot.inputMode());
        ValueOutput.ValueOutputList receivers = output.childrenList("receivers");
        for (WirelessReceiver receiver : snapshot.receivers()) {
            ValueOutput entry = receivers.addChild();
            entry.putInt("x", receiver.position().x());
            entry.putInt("y", receiver.position().y());
            entry.putInt("z", receiver.position().z());
            entry.putString("side", Direction.from3DDataValue(receiver.side()).getSerializedName());
        }
        output.putIntArray("flows", flows);
        output.putIntArray("link_flows", linkFlows);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        // Any schema loads: unacceptable links and receivers are dropped, charge is clamped to the configured capacity.
        GridPosition self = controller.position();
        List<GridPosition> links = CrystalBlockEntity.decodeLinks(input.getIntArray("links").orElse(new int[0]), self, controller.maxLinks());
        List<WirelessReceiver> receivers = new ArrayList<>();
        List<GridPosition> seen = new ArrayList<>();
        for (ValueInput entry : input.childrenListOrEmpty("receivers")) {
            Direction side = Direction.byName(entry.getStringOr("side", ""));
            GridPosition target = new GridPosition(entry.getIntOr("x", 0), entry.getIntOr("y", 0), entry.getIntOr("z", 0));
            if (side == null || receivers.size() >= controller.maxReceivers() || target.equals(self) || !self.within(target, controller.receiverReach())
                    || links.contains(target) || seen.contains(target)) continue;
            seen.add(target);
            receivers.add(new WirelessReceiver(target, side.get3DDataValue()));
        }
        EnergyLimits limits = controller.energy().limits();
        long amount = Math.max(0, Math.min(input.getLongOr("energy", 0), limits.capacity()));
        try {
            controller.restoreWireless(new WirelessState(WirelessState.SCHEMA,
                    new CrystalState(CrystalState.SCHEMA, self, controller.tier(), new EnergyState(amount, limits), links),
                    receivers, input.getBooleanOr("input_mode", false)));
        } catch (IllegalArgumentException malformed) {
            com.mojang.logging.LogUtils.getLogger().warn("Discarding unreadable wireless crystal data at {}: {}", worldPosition, malformed.getMessage());
        }
        boolean current = input.getIntOr("schema", 1) >= WirelessState.SCHEMA;
        flows = current ? input.getIntArray("flows").orElse(new int[0]) : new int[0];
        linkFlows = current ? input.getIntArray("link_flows").orElse(new int[0]) : new int[0];
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
