package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.common.particle.CustomParticleOptions;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions.Plasma;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.PowerParticleOption;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Chaos bolt. Detonates on impact, on reaching its aim point or once it starts to pass it. The splash follows
 * {@code GuardianRules.boltDamage}; bolts fracture guardian crystals near the detonation and only break blocks high
 * above the arena (towers and sky bridges, never the island).
 */
public class GuardianProjectile extends AbstractHurtingProjectile {
    /** Cruising speed in blocks per tick: launched at it, then held there by the push (1.12.2 bolts topped out near 2). */
    public static final double SPEED = 2.6D;
    /** Per-tick push along the flight path; with the 0.95 drag it holds {@link #SPEED}. */
    private static final double PUSH = SPEED * 0.05D / 0.95D;
    private static final int LIFETIME = 120;
    private static final double CRYSTAL_REACH = 7D;
    /** Impact plasma tints (multiplying the shader particles' heat palette): violet, crimson and hot pink sparks. */
    private static final int VIOLET = 0xFFC27BFF, CRIMSON = 0xFFFF5E8A, SPARK = 0xFFFF9CEB;
    private @Nullable Vec3 aimPoint;
    private double radius = DraconicGuardian.BOLT_RADIUS;
    private double power = DraconicGuardian.BOLT_POWER;
    private double closest = Double.MAX_VALUE;

    public GuardianProjectile(EntityType<? extends GuardianProjectile> type, Level level) {
        super(type, level);
    }

    /** Spawns a bolt at {@code start} heading along {@code direction}; {@code aimPoint} (optional) is where it bursts. */
    public static void fire(ServerLevel level, LivingEntity shooter, Vec3 start, Vec3 direction, @Nullable Vec3 aimPoint, double radius, double power) {
        if (direction.lengthSqr() < 1.0E-8) return;
        GuardianProjectile bolt = GuardianContent.get().projectile.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        if (bolt == null) return;
        bolt.setOwner(shooter);
        bolt.snapTo(start.x, start.y, start.z, shooter.getYRot(), shooter.getXRot());
        bolt.setDeltaMovement(direction.normalize().scale(SPEED));
        bolt.accelerationPower = PUSH;
        bolt.aimPoint = aimPoint;
        bolt.radius = radius;
        bolt.power = power;
        level.addFreshEntity(bolt);
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (result.getType() == HitResult.Type.ENTITY && ownedBy(((EntityHitResult) result).getEntity())) return;
        if (level() instanceof ServerLevel level) detonate(level);
    }

    @Override
    protected boolean canHitEntity(Entity entity) {
        return super.canHitEntity(entity) && !(entity instanceof DraconicGuardian) && !(entity instanceof GuardianProjectile) && !(entity instanceof GuardianWither);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || isRemoved()) return;
        if (aimPoint != null) {
            double distance = distanceToSqr(aimPoint);
            if (distance <= 1.5D * 1.5D) detonate(level);
            else if (distance < closest) closest = distance;
            else if (tickCount > 4) detonate(level);
        }
        if (!isRemoved() && tickCount > LIFETIME) discard();
    }

    private void detonate(ServerLevel level) {
        if (isRemoved()) return;
        Entity shooter = getOwner();
        Vec3 pos = position();
        DamageSource source = GuardianDamage.projectile(this, shooter == null ? this : shooter);
        var rules = DraconicGuardian.rules();
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(radius))) {
            if (entity == shooter || entity instanceof DraconicGuardian || entity instanceof GuardianWither) continue;
            float damage = rules.boltDamage(entity.distanceTo(this), radius, power, ServerExplosion.getSeenPercent(pos, entity));
            if (damage > 0) entity.hurtServer(level, source, damage);
        }
        // Its own fire cracks the crystal wards open: the players' way in. Crystals take the burst's full splash.
        float burst = rules.boltDamage(0, radius, power, 1);
        for (GuardianCrystal crystal : level.getEntitiesOfClass(GuardianCrystal.class, getBoundingBox().inflate(CRYSTAL_REACH))) {
            crystal.hurtServer(level, source, burst);
        }
        level.sendParticles(ParticleTypes.EXPLOSION, true, true, pos.x, pos.y, pos.z, 3, 0.8, 0.8, 0.8, 0);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, true, true, pos.x, pos.y, pos.z, 16, 0.6, 0.6, 0.6, 0.3);
        plasmaBurst(level, pos);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 3F, 1.1F + random.nextFloat() * 0.3F);
        if (shooter instanceof DraconicGuardian guardian && guardian.arenaOrigin() != null
                && Mth.floor(getY()) > guardian.arenaOrigin().getY() + rules.boltGriefHeight()) {
            level.explode(guardian, getX(), getY(), getZ(), 3F, false, Level.ExplosionInteraction.MOB);
        }
        discard();
    }

    /**
     * Shader plasma thrown out of the blast on top of the vanilla puffs: violet and crimson embers that curl away and a
     * spray of hot pink sparks (docs/next/guardian.md section 1.4). Clients on minimal particles skip them.
     */
    private static void plasmaBurst(ServerLevel level, Vec3 pos) {
        level.sendParticles(CustomParticleOptions.plasma(Plasma.EMBER, 0.55F, 0F, 2.0F, VIOLET), true, false, pos.x, pos.y, pos.z, 14, 0.5, 0.5, 0.5, 0.16);
        level.sendParticles(CustomParticleOptions.plasma(Plasma.EMBER, 0.8F, 0F, 1.6F, CRIMSON), true, false, pos.x, pos.y, pos.z, 10, 0.5, 0.5, 0.5, 0.2);
        level.sendParticles(CustomParticleOptions.plasma(Plasma.SPARK, 0.65F, 0F, 1.5F, SPARK), true, false, pos.x, pos.y, pos.z, 24, 0.3, 0.3, 0.3, 0.32);
    }

    @Override public boolean isPickable() { return false; }
    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount) { return false; }
    @Override protected @Nullable ParticleOptions getTrailParticle() { return PowerParticleOption.create(ParticleTypes.DRAGON_BREATH, 0.6F); }
    @Override protected boolean shouldBurn() { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 16384.0D; }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putDouble("radius", radius);
        output.putDouble("power", power);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        radius = input.getDoubleOr("radius", DraconicGuardian.BOLT_RADIUS);
        power = input.getDoubleOr("power", DraconicGuardian.BOLT_POWER);
    }
}
