package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.api.guardian.GuardianTimeline;
import net.solarspire.draconicnext.common.world.ChaosIslandImplosion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Chaos crystal state: whether its guardian was defeated and where it was placed (moved crystals are deleted rather
 * than exploited). Also keeps the island's guardian fight ticking while the crystal chunk is loaded.
 */
public final class ChaosCrystalBlockEntity extends BlockEntity {
    private static final long UNSET = Long.MIN_VALUE;
    private boolean defeated;
    private long lockPos = UNSET;
    private String lockDimension = "";
    private int tick;
    private int soundTimer;
    private boolean suppressDetonation;
    /** Client only: the arena guardian's Devourer transform ticks, refreshed once a tick for the renderer. */
    private int devourerTransformTicks;

    public ChaosCrystalBlockEntity(BlockPos pos, BlockState state) {
        super(GuardianContent.get().chaosCrystalEntity.get(), pos, state);
    }

    public boolean isDefeated() { return defeated; }

    public void setDefeated() {
        defeated = true;
        sync();
    }

    /** Records the current position so moving the crystal (block movers, structure tools) deletes it. */
    public void lockPosition() {
        if (level == null) return;
        lockPos = worldPosition.asLong();
        lockDimension = level.dimension().identifier().toString();
        setChanged();
    }

    private boolean hasBeenMoved() {
        return level != null && lockPos != UNSET && (lockPos != worldPosition.asLong() || !lockDimension.equals(level.dimension().identifier().toString()));
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ChaosCrystalBlockEntity crystal) {
        if (!(level instanceof ServerLevel server)) return;
        crystal.tick++;
        // World generation cannot reach the block entity; lock on the first tick.
        if (crystal.lockPos == UNSET) crystal.lockPosition();
        if (crystal.tick > 1 && crystal.hasBeenMoved()) {
            crystal.suppressDetonation = true;
            level.removeBlock(pos, false);
            return;
        }
        // Keeps fights ticking even without a loader level-tick hook (double ticks are ignored).
        GuardianFights.tick(server);
        if (crystal.defeated && server.getRandom().nextInt(400) == 0) {
            int x = pos.getX() + server.getRandom().nextInt(15) - 7;
            int z = pos.getZ() + server.getRandom().nextInt(15) - 7;
            LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(server, EntitySpawnReason.EVENT);
            if (bolt != null) {
                bolt.snapTo(x, server.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
                server.addFreshEntity(bolt);
            }
        }
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, ChaosCrystalBlockEntity crystal) {
        crystal.tick++;
        if (crystal.soundTimer-- <= 0) {
            crystal.soundTimer = 3600 + level.getRandom().nextInt(1200);
            level.playLocalSound(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, GuardianContent.get().sound("chaos_chamber_ambient"),
                    SoundSource.AMBIENT, 1.5F, level.getRandom().nextFloat() * 0.4F + 0.8F, false);
        }
        crystal.updateDevourerTransform(level, pos);
    }

    /**
     * Tracks the Devourer transform once per tick and throws off the debris the crystal sheds while it grinds up through
     * the arena on its climb.
     */
    private void updateDevourerTransform(Level level, BlockPos pos) {
        int previousTicks = devourerTransformTicks;
        devourerTransformTicks = 0;
        for (DraconicGuardian guardian : level.getEntitiesOfClass(DraconicGuardian.class, new AABB(pos).inflate(128D))) {
            if (pos.equals(guardian.arenaOrigin()) && guardian.getDevourerTransformTicks() > 0) {
                devourerTransformTicks = guardian.getDevourerTransformTicks();
                break;
            }
        }
        if (devourerTransformTicks <= 0) return;
        float transform = devourerTransform(0F);
        double rise = ChaosCrystalRise.riseAt(transform);
        double crystalY = pos.getY() + 0.5D + rise;
        float crack = ChaosCrystalRise.crackAt(transform);
        boolean climbing = rise > ChaosCrystalRise.riseAt(progressFor(previousTicks, 0F)) + 0.01D;
        var random = level.getRandom();
        // Rock and crystal ground off the leading face while it bores upwards.
        if (climbing) for (int i = 0; i < 5; i++) spawnDebris(random, crystalY, ChaosCrystalShatter.DEBRIS_DUST, 0.35D, 2.2D);
        // Energy venting through the cracks, more of it the further apart the crystal has come.
        for (int i = 0; i < 1 + (int) (crack * 6F); i++) {
            spawnDebris(random, crystalY, ChaosCrystalShatter.DEBRIS_ENERGY, 0.14D, 1.8D);
            if (random.nextInt(3) == 0) spawnDebris(random, crystalY, ChaosCrystalShatter.DEBRIS_GLINT, 0.45D, 1.6D);
        }
    }

    private void spawnDebris(net.minecraft.util.RandomSource random, double crystalY, int variant, double speed, double spread) {
        double theta = random.nextDouble() * Math.PI * 2D;
        double phi = Math.acos(1D - 2D * random.nextDouble());
        double dx = Math.sin(phi) * Math.cos(theta), dy = Math.cos(phi), dz = Math.sin(phi) * Math.sin(theta);
        Vec3 spawn = new Vec3(worldPosition.getX() + 0.5D + dx * spread, crystalY + dy * spread, worldPosition.getZ() + 0.5D + dz * spread);
        // Debris is flung outwards and tends to lag below the climbing crystal.
        GuardianClientHooks.get().spawnCrystalDebris(spawn, new Vec3(dx * speed, dy * speed - 0.12D, dz * speed), variant);
    }

    /** Client: Devourer transform progress (0..1) of this crystal's guardian, interpolated for rendering. */
    public float devourerTransform(float partialTicks) { return progressFor(devourerTransformTicks, partialTicks); }

    private static float progressFor(int ticks, float partialTicks) {
        return ticks <= 0 ? 0F : Math.min((ticks + partialTicks) / GuardianTimeline.DEVOURER_TRANSFORM_DURATION, 1F);
    }

    /** Removes the crystal for the Devourer hand-off without starting the island implosion. */
    public void shatterForDevourer() {
        if (level instanceof ServerLevel) {
            suppressDetonation = true;
            level.removeBlock(worldPosition, false);
        }
    }

    /** Client animation time. */
    public int age() { return tick; }

    /** Breaking a defeated crystal implodes the island (unless disabled or the crystal was moved). */
    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level instanceof ServerLevel server && !suppressDetonation && !hasBeenMoved()) {
            ChaosIslandImplosion.start(server, pos);
        }
    }

    private void sync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putBoolean("guardian_defeated", defeated);
        output.putLong("pos_lock", lockPos);
        output.putString("dim_lock", lockDimension);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        defeated = input.getBooleanOr("guardian_defeated", false);
        lockPos = input.getLongOr("pos_lock", UNSET);
        lockDimension = input.getStringOr("dim_lock", "");
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
