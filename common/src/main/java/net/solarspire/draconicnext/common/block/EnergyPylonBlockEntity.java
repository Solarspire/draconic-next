package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.api.crystal.CrystalController;
import net.solarspire.draconicnext.api.energy.*;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions.Kind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Comparator;

/**
 * Energy pylon (docs/next/energy-core.md section 5): a glass lens above or below, Euclidean reach to an online core,
 * input or output on every face but the lens face, limited by the core's bandwidth.
 */
public final class EnergyPylonBlockEntity extends BlockEntity implements EnergyOwner {
    /** Largest reach of any core tier, used to bound the core search. */
    private static final int SEARCH_RADIUS = 24, AUTO_SELECT_INTERVAL = 40;
    private BlockPos core;
    private int lastSignal = -1;
    private long moved;
    private final EnergyStore port = new EnergyStore() {
        private boolean output() { return getBlockState().getValue(EnergyStructureBlock.OUTPUT); }
        @Override public long amount() { var target = connectedCore(); return target == null ? 0 : target.energy().amount(); }
        @Override public EnergyLimits limits() {
            var target = connectedCore();
            if (target == null) return new EnergyLimits(0, 0, 0);
            var limits = target.energy().limits();
            return new EnergyLimits(limits.capacity(), output() ? 0 : limits.receive(), output() ? limits.extract() : 0);
        }
        @Override public long insert(long amount, boolean simulate) {
            if (amount < 0) throw new IllegalArgumentException("Negative energy request");
            var target = connectedCore(); long inserted = target == null || output() ? 0 : target.energy().insert(amount, simulate);
            if (!simulate) moved += inserted;
            return inserted;
        }
        @Override public long extract(long amount, boolean simulate) {
            if (amount < 0) throw new IllegalArgumentException("Negative energy request");
            var target = connectedCore(); long extracted = target == null || !output() ? 0 : target.energy().extract(amount, simulate);
            if (!simulate) moved += extracted;
            return extracted;
        }
        @Override public EnergyState snapshot() {
            var target = connectedCore(); return target == null ? new EnergyState(0, new EnergyLimits(0)) : target.energy().snapshot();
        }
        @Override public void restore(EnergyState state) { var target = connectedCore(); if (target != null) target.energy().restore(state); }
        /** The core store's rollback point, which includes its bandwidth budget. */
        @Override public Runnable rollbackPoint() {
            var target = connectedCore();
            return target == null ? () -> {} : target.energy().rollbackPoint();
        }
        @Override public void configure(EnergyLimits limits) { throw new UnsupportedOperationException("Pylon capacity follows its connected core"); }
    };
    public EnergyPylonBlockEntity(BlockPos pos, BlockState state) { super(DraconicNext.content().pylonEntity.get(), pos, state); }
    @Override public EnergyStore energy() { return port; }
    @Override public void setChanged() {
        super.setChanged();
        if (level != null && core != null && level.hasChunkAt(core) && level.getBlockEntity(core) instanceof EnergyCoreBlockEntity target) target.setChanged();
    }
    /** Glass, or the lens a pylon has already turned its glass into. */
    public static boolean isLens(BlockState state) {
        return state.is(Blocks.GLASS) || state.is(DraconicNext.content().blocks.get("energy_pylon_lens").get());
    }
    /** +1 with a lens above, -1 with one below, 0 without a single lens. */
    public int lens() {
        if (level == null) return 0;
        boolean above = isLens(level.getBlockState(worldPosition.above())), below = isLens(level.getBlockState(worldPosition.below()));
        return above == below ? 0 : above ? 1 : -1;
    }
    /** Turns the pylon's glass into its lens, which only the sphere shows, and faces the active side toward it. */
    private void formLens(Level level) {
        int lens = lens();
        var side = EnergyStructureBlock.LensSide.of(lens);
        BlockState state = getBlockState();
        if (state.getValue(EnergyStructureBlock.LENS) != side) level.setBlock(worldPosition, state.setValue(EnergyStructureBlock.LENS, side), 3);
        if (lens == 0) return;
        BlockPos at = worldPosition.above(lens);
        if (level.getBlockState(at).is(Blocks.GLASS)) {
            level.setBlock(at, DraconicNext.content().blocks.get("energy_pylon_lens").get().defaultBlockState(), 3);
        }
    }
    private boolean reaches(EnergyCoreBlockEntity target) {
        int reach = target.controller().pylonReach();
        return worldPosition.distSqr(target.getBlockPos()) <= (double) reach * reach;
    }
    public EnergyCoreBlockEntity connectedCore() {
        if (level == null || core == null || lens() == 0 || !level.hasChunkAt(core)) return null;
        return level.getBlockEntity(core) instanceof EnergyCoreBlockEntity target && target.usable() && reaches(target) ? target : null;
    }
    /**
     * Selects the next online core in reach, nearest first, and traces the link from the sphere to it; with none in
     * reach the pylon disconnects.
     */
    public boolean selectNextCore() {
        if (lens() == 0 || !(level instanceof ServerLevel serverLevel)) { core = null; setChanged(); return false; }
        var found = new ArrayList<BlockPos>();
        for (int x = (worldPosition.getX() - SEARCH_RADIUS) >> 4; x <= (worldPosition.getX() + SEARCH_RADIUS) >> 4; x++) {
            for (int z = (worldPosition.getZ() - SEARCH_RADIUS) >> 4; z <= (worldPosition.getZ() + SEARCH_RADIUS) >> 4; z++) {
                var chunk = serverLevel.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (var entity : chunk.getBlockEntities().values()) {
                    if (entity instanceof EnergyCoreBlockEntity target && target.usable() && reaches(target)) found.add(target.getBlockPos());
                }
            }
        }
        found.sort(Comparator.<BlockPos>comparingDouble(pos -> pos.distSqr(worldPosition)).thenComparingLong(BlockPos::asLong));
        if (found.isEmpty()) { core = null; setChanged(); return false; }
        core = found.get((found.indexOf(core) + 1) % found.size());
        setChanged();
        markLink(serverLevel, core);
        return true;
    }
    private Vec3 lensCentre() { return Vec3.atCenterOf(worldPosition).add(0, lens(), 0); }
    /** A short-lived dotted line from the lens to the selected core. */
    private void markLink(ServerLevel level, BlockPos target) {
        Vec3 from = lensCentre(), to = Vec3.atCenterOf(target), step = to.subtract(from);
        int points = Math.max(8, (int) (step.length() * 3));
        for (int i = 0; i <= points; i++) {
            Vec3 at = from.add(step.scale(i / (double) points));
            level.sendParticles(CustomParticleOptions.effect(Kind.LINE_INDICATOR, 0xFF30C0FF, 1, 40, 0, 0, 0, 0, 0), true, true,
                    at.x, at.y, at.z, 0, 0, 0, 0, 1);
        }
    }
    public static void tick(Level level, BlockPos pos, BlockState state, EnergyPylonBlockEntity pylon) {
        pylon.formLens(level);
        var target = pylon.connectedCore();
        if (target == null && level.getGameTime() % AUTO_SELECT_INTERVAL == Math.floorMod(pos.asLong(), AUTO_SELECT_INTERVAL)) {
            pylon.selectNextCore();
            target = pylon.connectedCore();
        }
        int lens = pylon.lens();
        if (target != null && state.getValue(EnergyStructureBlock.OUTPUT)) for (Direction direction : Direction.values()) {
            if (direction.getStepY() == lens) continue;
            DraconicNext.platform().pushEnergy(level, pos.relative(direction), direction.getOpposite(), pylon.port, Long.MAX_VALUE);
        }
        if (level instanceof ServerLevel serverLevel && target != null) pylon.streamParticles(serverLevel, target);
        pylon.moved = 0;
        int signal = target == null ? 0 : target.controller().signal();
        if (signal != pylon.lastSignal) {
            pylon.lastSignal = signal;
            level.updateNeighbourForOutputSignal(pos, state.getBlock());
        }
    }
    /** Motes travel between lens and core in the direction of transfer, more of them the busier the pylon is. */
    private void streamParticles(ServerLevel level, EnergyCoreBlockEntity target) {
        if (moved <= 0 || level.getGameTime() % 2 != 0) return;
        int intensity = CrystalController.flowLevel(moved, Math.max(1, target.controller().bandwidth()));
        var random = level.getRandom();
        int count = intensity / 5 + (random.nextInt(5) < intensity % 5 ? 1 : 0);
        boolean output = getBlockState().getValue(EnergyStructureBlock.OUTPUT);
        Vec3 lens = lensCentre(), centre = Vec3.atCenterOf(target.getBlockPos());
        double spread = target.controller().shellRadius() + 0.5;
        for (int i = 0; i < count; i++) {
            Vec3 near = centre.add((random.nextDouble() - .5) * spread, (random.nextDouble() - .5) * spread, (random.nextDouble() - .5) * spread);
            Vec3 spawn = output ? near : lens, dest = output ? lens : near;
            // Violet into the core, orange out of it: both stand out against a blue sky, unlike the old cyan.
            level.sendParticles(CustomParticleOptions.effect(Kind.ENERGY, output ? 0xFFFF8A24 : 0xFFB45CFF, 2.0F, dest, 0), true, true,
                    spawn.x, spawn.y, spawn.z, 0, 0, 0, 0, 0);
        }
    }
    @Override protected void saveAdditional(ValueOutput output) { super.saveAdditional(output); if (core != null) output.store("core", BlockPos.CODEC, core); }
    @Override protected void loadAdditional(ValueInput input) { super.loadAdditional(input); core = input.read("core", BlockPos.CODEC).orElse(null); }
}
