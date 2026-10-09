package net.solarspire.draconicnext.common.tools;

import net.solarspire.draconicnext.common.particle.CustomParticleOptions;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions.Plasma;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * Visual of a Draconic Bow shock wave. The server spawns this unsaved entity at the impact point with the wave's
 * radius and plays the blast sound; clients throw shader sparks and embers across the radius on the first tick and grow the sphere over
 * about six ticks until it passes its full size. Drawn by {@code ArrowShockwaveRenderer}; damage is applied by the arrow.
 */
public final class ArrowShockwave extends Entity {
    private static final EntityDataAccessor<Float> MAX_SIZE = SynchedEntityData.defineId(ArrowShockwave.class, EntityDataSerializers.FLOAT);
    /** Client-side sphere size, grown by a sixth of the full size per tick. */
    private float size;

    public ArrowShockwave(EntityType<? extends ArrowShockwave> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** The sphere's outer shell is drawn at twice {@link #maxSize}, so the full size is half the wave radius. */
    public static void spawn(ServerLevel level, Vec3 at, double radius) {
        ArrowShockwave wave = new ArrowShockwave(ToolsContent.get().arrowShockwave.get(), level);
        wave.setPos(at.x, at.y, at.z);
        wave.entityData.set(MAX_SIZE, (float) Math.max(0.5, radius / 2));
        level.addFreshEntity(wave);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 4F + (float) radius / 3F, 1.2F - level.getRandom().nextFloat() * 0.3F);
    }

    public float maxSize() { return entityData.get(MAX_SIZE); }
    public float size() { return size; }
    public boolean expired() { return size > maxSize() * 1.15F; }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { builder.define(MAX_SIZE, 0F); }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            if (size == 0) sparks();
            size += Math.max(0.2F, maxSize() / 6F);
        } else if (tickCount > 12) {
            discard();
        }
    }

    /**
     * Sparks thrown outward across the wave radius and a few embers, in the wave's violet and crimson (shader particles,
     * docs/next/visuals.md section 10). These used to be 40 + 8 per block of radius vanilla poofs, which under continuous
     * fire filled the air with flat grey-white squares.
     */
    private void sparks() {
        float radius = maxSize() * 2;
        int count = Math.min(64, 16 + (int) (radius * 4));
        for (int i = 0; i < count; i++) {
            double angle = random.nextFloat() * Math.PI * 2, distance = Math.sqrt(random.nextFloat()) * radius;
            double ox = Math.cos(angle) * distance, oz = Math.sin(angle) * distance, oy = random.nextGaussian() * 0.6;
            boolean ember = i % 4 == 0;
            double push = ember ? 0.05 : 0.09;
            level().addParticle(ember ? (i % 8 == 0 ? CRIMSON_EMBER : VIOLET_EMBER) : SPARK, getX() + ox * 0.5, getY() + oy, getZ() + oz * 0.5,
                    ox * push, 0.06 + oy * 0.04, oz * push);
        }
    }

    private static final CustomParticleOptions SPARK = CustomParticleOptions.plasma(Plasma.SPARK, 0.6F, 0F, 1.4F, 0xFFFFA6F0);
    private static final CustomParticleOptions VIOLET_EMBER = CustomParticleOptions.plasma(Plasma.EMBER, 0.5F, 0F, 1.6F, 0xFFC27BFF);
    private static final CustomParticleOptions CRIMSON_EMBER = CustomParticleOptions.plasma(Plasma.EMBER, 0.85F, 0F, 1.4F, 0xFFFF5E8A);

    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float damage) { return false; }
    @Override public boolean isPickable() { return false; }
    @Override public boolean shouldBeSaved() { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return true; }
    @Override protected void readAdditionalSaveData(ValueInput input) {}
    @Override protected void addAdditionalSaveData(ValueOutput output) {}
}
