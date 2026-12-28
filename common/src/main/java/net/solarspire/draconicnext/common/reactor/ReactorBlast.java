package net.solarspire.draconicnext.common.reactor;

import net.solarspire.draconicnext.api.reactor.ExplosionPlan;
import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * World adapter of the reactor detonation (docs/next/explosion.md): the audible fuse, time-sliced terrain survey, the
 * expanding shock front that writes {@link ExplosionPlan} effects to the world, and entity impacts as the front arrives.
 */
final class ReactorBlast {
    /** Per-tick time budgets for planning (during the fuse) and application (after detonation). */
    private static final long PLAN_NANOS = 4_000_000L, APPLY_NANOS = 15_000_000L;
    private static final int SLICE = 4096;
    private static final int CLEAR_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS
            | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;
    /** Placed lava and debris must not schedule fluid or falling-block ticks. */
    private static final int PLACE_FLAGS = CLEAR_FLAGS | Block.UPDATE_SKIP_ON_PLACE;

    private final ServerLevel level;
    private final BlockPos origin;
    private final ExplosionPlan plan;
    private final WorldProbe probe;
    private final DamageSource source;
    private final double speed;
    private final List<Target> targets = new ArrayList<>();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private int nextTarget, age;

    private record Target(Entity entity, double distance) {}

    // region Fuse
    /** Starts surveying the terrain for a reactor that has gone critical. */
    static ExplosionPlan prepare(ServerLevel level, BlockPos origin, int radius) {
        return DraconicNext.core().planReactorExplosion(
                new ExplosionPlan.Spec(origin.getX(), origin.getY(), origin.getZ(), Math.max(0, radius), level.getSeed() ^ origin.asLong() * 31L),
                new WorldProbe(level));
    }
    /** Fuse length from going critical to detonation: 45 to 75 seconds. */
    static int fuseTicks(RandomSource random) { return 900 + random.nextInt(601); }
    /** Advances the terrain survey for a few milliseconds. */
    static void plan(ExplosionPlan plan) {
        long deadline = System.nanoTime() + PLAN_NANOS;
        while (!plan.planned() && System.nanoTime() < deadline) plan.plan(SLICE);
    }
    /**
     * Audible build-up: an accelerating heartbeat. The venting smoke, embers and (in the last twenty seconds) sparks are
     * client shader particles driven by the synced countdown ({@code ReactorParticleEffects}).
     */
    static void buildUp(ServerLevel level, BlockPos pos, int ticksLeft) {
        if (ticksLeft < 0) return;
        float urgency = 1F - Math.min(1F, ticksLeft / 1500F);
        int interval = Math.clamp(ticksLeft / 30, 4, 40);
        double x = pos.getX() + 0.5, y = pos.getY() + 0.5, z = pos.getZ() + 0.5;
        if (ticksLeft % interval == 0) {
            level.playSound(null, x, y, z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 4F + 20F * urgency, 0.5F + 0.4F * urgency);
        }
    }
    // endregion

    // region Detonation
    ReactorBlast(ServerLevel level, BlockPos origin, ExplosionPlan plan) {
        this.level = level;
        this.origin = origin.immutable();
        this.plan = plan;
        this.probe = new WorldProbe(level);
        this.source = new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE)
                .getOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE, DraconicNext.id("reactor_explosion"))));
        int radius = plan.radius();
        speed = Math.max(2.5, radius / 40D);
        Vec3 centre = Vec3.atCenterOf(origin);
        if (radius > 0) {
            for (Entity entity : level.getEntities((Entity) null, new AABB(centre, centre).inflate(radius), entity -> !entity.isSpectator())) {
                double distance = entity.getBoundingBox().getCenter().distanceTo(centre);
                if (distance <= radius) targets.add(new Target(entity, distance));
            }
            targets.sort(Comparator.comparingDouble(Target::distance));
        }
        level.playSound(null, centre.x, centre.y, centre.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, Math.max(16F, radius / 4F), 0.45F);
        // The crater area becomes a plasma scar biome for a while (docs/next/explosion.md, section 8); saved with the dimension.
        net.solarspire.draconicnext.common.world.scar.BlastScars.blast(level, this.origin, radius);
    }

    /** Advances the shock front by one tick. Returns true once terrain and entities are fully processed. */
    boolean tick() {
        age++;
        double front = speed * age;
        while (nextTarget < targets.size() && targets.get(nextTarget).distance() <= front) strike(targets.get(nextTarget++).entity());
        long deadline = System.nanoTime() + APPLY_NANOS;
        while (!plan.applied() && System.nanoTime() < deadline) {
            if (plan.apply(front, SLICE, this::write) < SLICE) break; // Waiting for the front.
        }
        return plan.applied() && nextTarget >= targets.size();
    }

    private void strike(Entity entity) {
        if (!entity.isAlive() || entity.isRemoved() || entity.level() != level) return;
        Vec3 centre = entity.getBoundingBox().getCenter();
        var impact = plan.impact(centre.x, centre.y, centre.z);
        if (impact.exposure() <= 0) return;
        if (impact.burnTicks() > 0) entity.igniteForSeconds(impact.burnTicks() / 20F);
        entity.hurtServer(level, source, impact.damage());
        Vec3 away = centre.subtract(Vec3.atCenterOf(origin));
        away = away.lengthSqr() < 1.0E-6 ? new Vec3(0, 1, 0) : away.normalize();
        entity.addDeltaMovement(away.scale(impact.push()).add(0, impact.push() * 0.35, 0));
        entity.syncVelocity = true;
    }

    private void write(int x, int y, int z, ExplosionPlan.Effect effect) {
        if (x == origin.getX() && y == origin.getY() && z == origin.getZ()) return; // The core leaves after its effect plays.
        BlockState current = probe.state(x, y, z);
        if (current == null) return; // Never write unloaded terrain.
        cursor.set(x, y, z);
        switch (effect) {
            case CLEAR -> { if (!current.isAir()) level.setBlock(cursor, Blocks.AIR.defaultBlockState(), CLEAR_FLAGS); }
            case MOLTEN -> { if (solidCube(current)) level.setBlock(cursor, Blocks.LAVA.defaultBlockState(), PLACE_FLAGS); }
            case MAGMA -> { if (solidCube(current)) level.setBlock(cursor, Blocks.MAGMA_BLOCK.defaultBlockState(), PLACE_FLAGS); }
            case VITRIFY -> {
                if (solidCube(current)) level.setBlock(cursor, (variant(x, y, z) < 0.12 ? Blocks.CRYING_OBSIDIAN : Blocks.OBSIDIAN).defaultBlockState(), PLACE_FLAGS);
            }
            case SCORCH -> scorch(current, x, y, z);
            case EJECTA -> { if (current.isAir()) level.setBlock(cursor, ejecta(x, y, z).defaultBlockState(), PLACE_FLAGS); }
            case SETTLE -> {
                var fluid = current.getFluidState();
                if (!fluid.isEmpty()) level.scheduleTick(cursor, fluid.getType(), fluid.getType().getTickDelay(level));
                else if (current.getBlock() instanceof FallingBlock) level.scheduleTick(cursor, current.getBlock(), 2);
            }
        }
    }
    private boolean solidCube(BlockState state) {
        return !state.isAir() && !state.hasBlockEntity() && state.getFluidState().isEmpty() && state.isCollisionShapeFullBlock(level, cursor);
    }
    private void scorch(BlockState state, int x, int y, int z) {
        if (state.isAir() || state.hasBlockEntity()) return;
        if (state.ignitedByLava()) level.setBlock(cursor, Blocks.AIR.defaultBlockState(), CLEAR_FLAGS); // Burnt away.
        else if (state.is(BlockTags.DIRT)) level.setBlock(cursor, Blocks.COARSE_DIRT.defaultBlockState(), PLACE_FLAGS);
        else if (solidCube(state)) {
            double roll = variant(x, y, z);
            Block block = roll < 0.55 ? Blocks.BLACKSTONE : roll < 0.85 ? Blocks.BASALT : Blocks.SMOOTH_BASALT;
            level.setBlock(cursor, block.defaultBlockState(), PLACE_FLAGS);
        }
    }
    private static Block ejecta(int x, int y, int z) {
        double roll = variant(x, y, z);
        return roll < 0.35 ? Blocks.COBBLED_DEEPSLATE : roll < 0.6 ? Blocks.GRAVEL : roll < 0.8 ? Blocks.BLACKSTONE : Blocks.TUFF;
    }
    private static double variant(int x, int y, int z) { return (Mth.getSeed(x, y, z) >>> 11) * 0x1.0p-53; }
    // endregion

    /**
     * Read-only world view for the planner. Never loads chunks: unloaded positions are air. The current chunk is cached
     * within one game tick only.
     */
    static final class WorldProbe implements ExplosionPlan.BlockProbe {
        private final ServerLevel level;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private LevelChunk chunk;
        private long chunkKey = Long.MIN_VALUE, chunkTime = Long.MIN_VALUE;
        WorldProbe(ServerLevel level) { this.level = level; }

        /** Current state, or null when outside the world or not loaded. */
        BlockState state(int x, int y, int z) {
            if (y < level.getMinY() || y > level.getMaxY()) return null;
            long key = ChunkPos.pack(x >> 4, z >> 4), time = level.getGameTime();
            if (key != chunkKey || time != chunkTime) {
                chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                chunkKey = key;
                chunkTime = time;
            }
            return chunk == null ? null : chunk.getBlockState(pos.set(x, y, z));
        }
        @Override public ExplosionPlan.Kind kind(int x, int y, int z) {
            BlockState state = state(x, y, z);
            if (state == null || state.isAir()) return ExplosionPlan.Kind.AIR;
            if (state.getDestroySpeed(level, pos) < 0 || state.is(BlockTags.WITHER_IMMUNE)) return ExplosionPlan.Kind.IMMUNE;
            if (state.getBlock() instanceof LiquidBlock) return ExplosionPlan.Kind.LIQUID;
            if (state.getBlock() instanceof FallingBlock || !state.getFluidState().isEmpty()) return ExplosionPlan.Kind.LOOSE;
            return ExplosionPlan.Kind.SOLID;
        }
        @Override public double resistance(int x, int y, int z) {
            BlockState state = state(x, y, z);
            return state == null ? 0 : state.getBlock().getExplosionResistance();
        }
        @Override public int minY() { return level.getMinY(); }
        @Override public int maxY() { return level.getMaxY(); }
    }
}
