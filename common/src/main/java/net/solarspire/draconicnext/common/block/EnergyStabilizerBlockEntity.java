package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.api.energy.EnergyCoreController;
import net.solarspire.draconicnext.api.energy.EnergyCoreController.StabilizerKind;
import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import java.util.ArrayList;
import java.util.List;

/**
 * Energy core stabilizer (docs/next/energy-core.md section 4). A single block on its own; nine of them in a flat 3x3
 * form a large stabilizer by themselves, whatever cores are around: the centre becomes the ring's controller (it keeps
 * the ring axis and is drawn as the large ring), the other eight hide and point at it. Breaking any of the nine
 * dissolves the ring. Cores claim single blocks or ring centres through the rules of their tier; a claimed stabilizer
 * serves only that core while it is not idle.
 */
public final class EnergyStabilizerBlockEntity extends BlockEntity {
    /** The core this stabilizer serves (ring centres and single blocks only). */
    private BlockPos core;
    /** Ring members: the centre of their large stabilizer. */
    private BlockPos centre;
    /** Ring centres: the axis the formed ring lies across. */
    private Direction.Axis ring;
    private boolean dissolving;
    public EnergyStabilizerBlockEntity(BlockPos pos, BlockState state) { super(DraconicNext.content().stabilizerEntity.get(), pos, state); }

    // region State

    /** Axis of the formed large stabilizer this block is the centre of, or null. */
    public Direction.Axis ringAxis() { return ring; }
    /** True for the eight hidden blocks around a formed ring's centre. */
    public boolean member() { return centre != null; }
    /** The centre of the large stabilizer this block belongs to (itself for centres and single blocks). */
    public BlockPos controllerPos() { return centre != null ? centre : worldPosition; }
    /** World positions of the 3x3 ring around this block across {@code axis} (excluding this block). */
    public List<BlockPos> ring(Direction.Axis axis) { return ringAround(worldPosition, axis); }
    static List<BlockPos> ringAround(BlockPos centre, Direction.Axis axis) {
        var positions = new ArrayList<BlockPos>(8);
        for (var offset : EnergyCoreController.ring(CrystalBlockEntity.grid(centre), EnergyCoreBlockEntity.axis(axis))) positions.add(CrystalBlockEntity.blockPos(offset));
        return positions;
    }
    /** True when free for {@code target}: unclaimed, claimed by it, or claimed by a core that is no longer active. */
    public boolean available(BlockPos target) {
        if (core == null || core.equals(target)) return true;
        if (level == null || !level.hasChunkAt(core)) return false;
        if (level.getBlockEntity(core) instanceof EnergyCoreBlockEntity owner && owner.controller().phase() != EnergyCoreController.Phase.IDLE) return false;
        core = null; setChanged(); return true;
    }
    /** What a core at {@code target} sees here. */
    public StabilizerKind kindFor(BlockPos target) {
        if (centre != null) return StabilizerKind.MEMBER;
        if (!available(target)) return StabilizerKind.NONE;
        return ring == null ? StabilizerKind.SINGLE : StabilizerKind.large(EnergyCoreBlockEntity.axis(ring));
    }
    public boolean claimedBy(BlockPos target) { return target.equals(core); }
    public BlockPos claimant() { return core; }
    /** Claims this stabilizer (a single block or a ring centre) for a core. */
    public void claim(BlockPos target) { core = target.immutable(); sync(); }
    public void release(BlockPos target) {
        if (!target.equals(core)) return;
        core = null;
        // Rings formed by an older core (claims on every block, no ring data) come back visible.
        if (ring == null && centre == null) setFormed(false);
        sync();
    }

    // endregion
    // region Large stabilizer forming

    /** Search range for cores, along the axes: the farthest any tier places its stabilizers. */
    private static int reach = -1;
    public static int coreReach() {
        if (reach < 0) reach = DraconicNext.core().createEnergyCore(EnergyCoreController.MAX_TIER, false).stabilizerRule().maxDistance();
        return reach;
    }
    /** A plain stabilizer block that may join a ring: loaded, not part of a ring and not serving an active core. */
    private static boolean free(Level level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof EnergyStabilizerBlockEntity stabilizer && stabilizer.ring == null
                && stabilizer.centre == null && !stabilizer.getBlockState().getValue(EnergyStructureBlock.FORMED) && stabilizer.available(null);
    }
    /**
     * Forms a large stabilizer that {@code origin} completes: every plain stabilizer within one block of it is tried as
     * a ring centre, across the axis toward the nearest core first, then X, Y, Z. Returns the new centre or null.
     */
    public static BlockPos tryForm(Level level, BlockPos origin) {
        if (level.isClientSide() || !free(level, origin)) return null;
        for (BlockPos candidate : BlockPos.withinBoxByManhattanDistance(origin, 1, 1, 1)) {
            BlockPos pos = candidate.immutable();
            var axes = EnergyCoreController.completeRings(CrystalBlockEntity.grid(pos), offset -> free(level, CrystalBlockEntity.blockPos(offset)));
            if (axes.isEmpty()) continue;
            var axis = EnergyCoreBlockEntity.axis(axes.getFirst());
            if (axes.size() > 1) {
                var toward = nearestCore(level, pos, null);
                if (toward != null && axes.contains(EnergyCoreBlockEntity.axis(toward.getValue()))) axis = toward.getValue();
            }
            ((EnergyStabilizerBlockEntity) level.getBlockEntity(pos)).form(axis);
            return pos;
        }
        return null;
    }
    private void form(Direction.Axis axis) {
        ring = axis;
        setFormed(true);
        sync();
        for (BlockPos pos : ring(axis)) {
            var member = (EnergyStabilizerBlockEntity) level.getBlockEntity(pos);
            member.centre = worldPosition;
            member.core = null;
            member.setFormed(true);
            member.sync();
        }
    }
    /**
     * Dissolves this ring (called on its centre): every block becomes a plain visible stabilizer again, except
     * {@code excluded} (the block being removed), and a core it served goes offline.
     */
    public void dissolve(BlockPos excluded) {
        if (level == null || level.isClientSide() || ring == null || dissolving) return;
        dissolving = true;
        try {
            Direction.Axis axis = ring;
            ring = null;
            if (core != null) {
                BlockPos owner = core;
                core = null;
                if (level.hasChunkAt(owner) && level.getBlockEntity(owner) instanceof EnergyCoreBlockEntity coreEntity) coreEntity.deactivate(excluded);
            }
            for (BlockPos pos : ring(axis)) {
                if (pos.equals(excluded) || !level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof EnergyStabilizerBlockEntity member)
                        || !worldPosition.equals(member.centre)) continue;
                member.centre = null;
                member.setFormed(false);
                member.sync();
            }
            if (!worldPosition.equals(excluded)) { setFormed(false); sync(); }
        } finally { dissolving = false; }
    }
    /**
     * Repairs a ring member whose centre is gone or no longer a ring containing it (for example after the centre was
     * replaced without side effects): it and its fellow orphans in the same ring become visible again.
     */
    public void checkOrphan() {
        if (level == null || level.isClientSide()) return;
        if (centre == null) {
            // Hidden without ring data: left over from an older format.
            if (ring == null && getBlockState().getValue(EnergyStructureBlock.FORMED) && available(null)) { setFormed(false); sync(); }
            return;
        }
        if (!level.hasChunkAt(centre)) return;
        if (level.getBlockEntity(centre) instanceof EnergyStabilizerBlockEntity controller && controller.ring != null
                && controller.ring(controller.ring).contains(worldPosition)) return;
        BlockPos lost = centre;
        for (BlockPos pos : BlockPos.betweenClosed(lost.offset(-1, -1, -1), lost.offset(1, 1, 1))) {
            if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof EnergyStabilizerBlockEntity member && lost.equals(member.centre)) {
                member.centre = null;
                member.setFormed(false);
                member.sync();
            }
        }
    }

    // endregion
    // region Core lookup

    /**
     * The core this stabilizer serves, or else the nearest core along its axes within {@link #coreReach()} (only along
     * the ring axis for a large stabilizer); null when there is none. Call on the centre of a ring.
     */
    public EnergyCoreBlockEntity findCore() {
        if (level == null) return null;
        if (core != null && level.hasChunkAt(core) && level.getBlockEntity(core) instanceof EnergyCoreBlockEntity owner) return owner;
        var nearest = nearestCore(level, worldPosition, ring);
        return nearest == null ? null : (EnergyCoreBlockEntity) level.getBlockEntity(nearest.getKey());
    }
    /** Nearest core block along the axes through {@code from} (only {@code axis} when given), with the axis toward it. */
    private static java.util.Map.Entry<BlockPos, Direction.Axis> nearestCore(Level level, BlockPos from, Direction.Axis axis) {
        int reach = coreReach();
        for (int distance = 1; distance <= reach; distance++) {
            for (Direction direction : Direction.values()) {
                if (axis != null && direction.getAxis() != axis) continue;
                BlockPos pos = from.relative(direction, distance);
                if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof EnergyCoreBlockEntity) return java.util.Map.entry(pos, direction.getAxis());
            }
        }
        return null;
    }

    // endregion
    // region Persistence

    private void setFormed(boolean formed) {
        BlockState state = getBlockState();
        if (level == null || level.isClientSide() || !state.hasProperty(EnergyStructureBlock.FORMED) || state.getValue(EnergyStructureBlock.FORMED) == formed) return;
        // Same block, so the block entity survives; no neighbour updates, so no forming cascades while the ring changes.
        level.setBlock(worldPosition, state.setValue(EnergyStructureBlock.FORMED, formed), Block.UPDATE_CLIENTS);
    }
    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }
    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level != null && !level.isClientSide()) {
            if (centre != null) {
                if (level.hasChunkAt(centre) && level.getBlockEntity(centre) instanceof EnergyStabilizerBlockEntity controller) controller.dissolve(pos);
            } else if (ring != null) dissolve(pos);
            else if (core != null && level.hasChunkAt(core) && level.getBlockEntity(core) instanceof EnergyCoreBlockEntity owner) owner.deactivate(pos);
        }
        super.preRemoveSideEffects(pos, state);
    }
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (core != null) output.store("core", BlockPos.CODEC, core);
        if (centre != null) output.store("centre", BlockPos.CODEC, centre);
        if (ring != null) output.putInt("ring", ring.ordinal());
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        core = input.read("core", BlockPos.CODEC).orElse(null);
        centre = input.read("centre", BlockPos.CODEC).orElse(null);
        int axis = input.getIntOr("ring", -1);
        ring = axis >= 0 && axis < 3 && centre == null ? Direction.Axis.values()[axis] : null;
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    // endregion
}
