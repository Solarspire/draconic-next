package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.api.crystal.*;
import net.solarspire.draconicnext.api.energy.*;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.wireless.CrystalEffects;
import net.solarspire.draconicnext.common.wireless.CrystalLinkFlows;
import net.solarspire.draconicnext.common.wireless.CrystalNode;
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
 * Relay and direct (I/O) energy crystals (docs/next/energy-network.md). Relays expose their store on every face;
 * direct crystals only on the attached face, and also push into (output) or pull from (input) the attached block.
 */
public final class CrystalBlockEntity extends BlockEntity implements EnergyOwner, CrystalNode {
    /** Flow levels are re-checked every 4 ticks; a pure charge change re-syncs at most every 20 ticks. */
    static final int LEVEL_CHECK = 4, CHARGE_SYNC = 20;
    private static final int[] NO_FLOWS = new int[0];
    private final CrystalController controller;
    private final CrystalLinkFlows linkFlows = new CrystalLinkFlows();
    private int[] flows = new int[0];
    private long lastSyncedAmount = -1, lastObservedAmount = -1, lastSyncTick = Long.MIN_VALUE;
    private boolean flowsChanged;
    /** Client presentation state; unused on the server. */
    public final CrystalEffects effects;

    public CrystalBlockEntity(BlockPos position, BlockState state) {
        super(DraconicNext.content().relayEntity.get(), position, state);
        CrystalRelayBlock block = (CrystalRelayBlock) state.getBlock();
        controller = block.direct() ? DraconicNext.core().createDirectCrystal(grid(position), block.tier())
                : DraconicNext.core().createRelay(grid(position), block.tier());
        long rate = controller.linkRate();
        controller.energy().configure(new EnergyLimits(DraconicNext.config().energyNet().crystalCapacity(block.tier()), rate, rate));
        controller.setRole(role(state));
        effects = new CrystalEffects(position.asLong());
    }
    public CrystalController controller() { return controller; }
    @Override public EnergyStore energy() { return controller.energy(); }
    public boolean direct() { return ((CrystalRelayBlock) getBlockState().getBlock()).direct(); }
    /** Synced per-link flow levels 0..15 in {@link CrystalController#links()} order. */
    public int[] flows() { return flows; }
    /** Server only: average energy per tick sent to a linked crystal, shown by the crystal screen. */
    public long linkTransfer(GridPosition target) { return linkFlows.average(target); }
    /** Balancing role from the block: relays are neutral, direct crystals are sources (input) or sinks (output). */
    static CrystalController.Role role(BlockState state) {
        if (!(state.getBlock() instanceof CrystalRelayBlock block) || !block.direct()) return CrystalController.Role.RELAY;
        return state.getValue(CrystalRelayBlock.OUTPUT) ? CrystalController.Role.SINK : CrystalController.Role.SOURCE;
    }
    public EnergyStore externalEnergy(Direction side) {
        if (!((CrystalRelayBlock) getBlockState().getBlock()).direct()) return energy();
        if (side != getBlockState().getValue(CrystalRelayBlock.FACING)) return null;
        return new EnergyStore() {
            private boolean output() { return getBlockState().getValue(CrystalRelayBlock.OUTPUT); }
            @Override public long amount() { return energy().amount(); }
            @Override public EnergyLimits limits() {
                var limits = energy().limits();
                return new EnergyLimits(limits.capacity(), output() ? 0 : limits.receive(), output() ? limits.extract() : 0);
            }
            @Override public long insert(long amount, boolean simulate) {
                if (amount < 0) throw new IllegalArgumentException("Negative energy request");
                return output() ? 0 : energy().insert(amount, simulate);
            }
            @Override public long extract(long amount, boolean simulate) {
                if (amount < 0) throw new IllegalArgumentException("Negative energy request");
                return output() ? energy().extract(amount, simulate) : 0;
            }
            @Override public EnergyState snapshot() { return energy().snapshot(); }
            @Override public void restore(EnergyState state) { energy().restore(state); }
            @Override public Runnable rollbackPoint() { return energy().rollbackPoint(); }
            @Override public void configure(EnergyLimits limits) { throw new UnsupportedOperationException("Crystal port limits follow internal storage"); }
        };
    }
    public static GridPosition grid(BlockPos position) { return new GridPosition(position.getX(), position.getY(), position.getZ()); }
    public static BlockPos blockPos(GridPosition position) { return new BlockPos(position.x(), position.y(), position.z()); }

    public static void tick(Level level, BlockPos pos, BlockState state, CrystalBlockEntity owner) {
        CrystalController controller = owner.controller;
        controller.setRole(role(state));
        if (((CrystalRelayBlock) state.getBlock()).direct()) {
            Direction facing = state.getValue(CrystalRelayBlock.FACING);
            long rate = controller.linkRate();
            if (state.getValue(CrystalRelayBlock.OUTPUT)) {
                DraconicNext.platform().pushEnergy(level, pos.relative(facing), facing.getOpposite(), owner.energy(), rate);
            } else {
                DraconicNext.platform().pullEnergy(level, pos.relative(facing), facing.getOpposite(), owner.energy(), rate);
            }
        }
        boolean linksChanged = false;
        Map<GridPosition, CrystalNode> loaded = new HashMap<>();
        for (GridPosition target : controller.links()) {
            BlockPos targetPos = blockPos(target);
            if (!level.hasChunkAt(targetPos)) continue;
            CrystalNode node = CrystalNode.of(level.getBlockEntity(targetPos));
            if (node != null) loaded.put(target, node);
            else { controller.removeLink(target); linksChanged = true; }
        }
        controller.tick(target -> {
            CrystalNode node = loaded.get(target);
            return node == null ? null : node.controller();
        }, (target, moved) -> {
            owner.linkFlows.record(target, moved);
            CrystalNode node = loaded.get(target);
            if (node != null) node.setChanged();
        });
        owner.linkFlows.endTick(controller.links());
        if (linksChanged) owner.linksChanged();
        if (owner.lastObservedAmount != controller.energy().amount()) {
            owner.lastObservedAmount = controller.energy().amount();
            owner.setChanged();
        }
        owner.syncFlows(level, pos, state);
    }
    private void syncFlows(Level level, BlockPos pos, BlockState state) {
        long gameTick = level.getGameTime();
        if (gameTick % LEVEL_CHECK == 0) {
            int[] current = linkFlows.levels(controller.links(), controller.linkRate());
            if (!Arrays.equals(current, flows)) { flows = current; flowsChanged = true; }
        }
        long amount = controller.energy().amount();
        boolean chargeDue = lastSyncedAmount != amount && gameTick - lastSyncTick >= CHARGE_SYNC;
        if (flowsChanged || chargeDue) {
            flowsChanged = false;
            lastSyncedAmount = amount;
            lastSyncTick = gameTick;
            level.sendBlockUpdated(pos, state, state, 2);
        }
    }

    /** Client presentation tick: eases beam power toward the synced flow levels. */
    public static void clientTick(Level level, BlockPos pos, BlockState state, CrystalBlockEntity owner) {
        owner.effects.tick(owner.flows, NO_FLOWS, level.getRandom());
    }

    @Override public void linksChanged() {
        setChanged();
        flows = Arrays.copyOf(flows, controller.links().size());
        if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    static int[] encodeLinks(List<GridPosition> links) {
        int[] positions = new int[links.size() * 3];
        for (int i = 0; i < links.size(); i++) {
            GridPosition p = links.get(i);
            positions[i * 3] = p.x(); positions[i * 3 + 1] = p.y(); positions[i * 3 + 2] = p.z();
        }
        return positions;
    }
    /** Saved links that are still acceptable: within the absolute range, no self links or duplicates, up to {@code limit}. */
    public static List<GridPosition> decodeLinks(int[] positions, GridPosition self, int limit) {
        List<GridPosition> links = new ArrayList<>();
        for (int i = 0; i + 2 < positions.length && links.size() < limit; i += 3) {
            GridPosition link = new GridPosition(positions[i], positions[i + 1], positions[i + 2]);
            if (!link.equals(self) && self.within(link, CrystalController.MAX_LINK_RANGE) && !links.contains(link)) links.add(link);
        }
        return links;
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        CrystalState snapshot = controller.snapshot();
        output.putInt("schema", snapshot.schema());
        output.putLong("energy", snapshot.energy().amount());
        output.putIntArray("links", encodeLinks(snapshot.links()));
        output.putIntArray("flows", flows);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        // Any schema loads: charge is clamped to the configured capacity and unacceptable links are dropped.
        EnergyLimits limits = controller.energy().limits();
        List<GridPosition> links = decodeLinks(input.getIntArray("links").orElse(new int[0]), controller.position(), controller.maxLinks());
        long amount = Math.max(0, Math.min(input.getLongOr("energy", 0), limits.capacity()));
        try {
            controller.restore(new CrystalState(CrystalState.SCHEMA, controller.position(), controller.tier(), new EnergyState(amount, limits), links));
        } catch (IllegalArgumentException malformed) {
            com.mojang.logging.LogUtils.getLogger().warn("Discarding unreadable crystal data at {}: {}", worldPosition, malformed.getMessage());
        }
        flows = input.getIntArray("flows").orElse(new int[0]);
        if (input.getIntOr("schema", 1) < CrystalState.SCHEMA) flows = new int[0];
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
