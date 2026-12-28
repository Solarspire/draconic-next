package net.solarspire.draconicnext.common.armor;

import net.solarspire.draconicnext.api.armor.ArmorRules;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.tools.ArrowShockwave;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Wyvern/Draconic bow projectile (docs/next/gear.md section 4), behaving like the original bow's arrow: damage scales with
 * the speed at impact; explosive arrows blow up where the arrow was at the start of the impact tick; energy arrows ignore
 * the target's hurt cooldown, so rapid auto fire lands every bolt; shock waves measure distance to the closest part of
 * multipart mobs.
 */
public class CustomArrow extends AbstractArrow {
    public static final ResourceKey<DamageType> ENERGY_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, DraconicNext.id("custom_arrow_energy"));
    public static final ResourceKey<DamageType> SHOCK_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, DraconicNext.id("custom_arrow_shock"));
    private static final EntityDataAccessor<Boolean> ENERGY = SynchedEntityData.defineId(CustomArrow.class, EntityDataSerializers.BOOLEAN);
    private float arrowDamage, explosionPower, shockPower;

    public CustomArrow(EntityType<? extends CustomArrow> type, Level level) { super(type, level); }
    public CustomArrow(ServerLevel level, LivingEntity owner, ItemStack bow, BowShot shot) {
        super(ArmorContent.get().arrow.get(), owner, level, new ItemStack(Items.ARROW), bow);
        arrowDamage = shot.damage();
        explosionPower = shot.explosion();
        shockPower = shot.shock();
        entityData.set(ENERGY, shot.energyArrow());
    }
    public boolean energyBolt() { return entityData.get(ENERGY); }
    /** Ticks an energy bolt stays in a block before it fizzles out (it shrinks away over the last {@link #FIZZLE_SHRINK}). */
    public static final int FIZZLE_TICKS = 30, FIZZLE_SHRINK = 12;
    /** Ticks spent stuck in a block (0 in flight). */
    public int groundTicks() { return isInGround() ? inGroundTime : 0; }

    /** Energy bolts are pure energy: stuck in a block they fizzle out with a few sparks instead of piling up. */
    @Override public void tick() {
        super.tick();
        if (isRemoved() || !energyBolt() || !isInGround() || inGroundTime < FIZZLE_TICKS || !(level() instanceof ServerLevel level)) return;
        level.sendParticles(net.solarspire.draconicnext.common.particle.CustomParticleOptions.plasma(
                net.solarspire.draconicnext.common.particle.CustomParticleOptions.Plasma.EMBER, 0.9F, 0.3F, 0.6F), true, false,
                getX(), getY(), getZ(), 5, 0.08, 0.08, 0.08, 0.03);
        discard();
    }
    private static ArmorRules rules() { return DraconicNext.core().armorRules(); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ENERGY, false);
    }
    @Override protected ItemStack getDefaultPickupItem() { return new ItemStack(Items.ARROW); }

    @Override protected void onHit(HitResult hit) {
        if (level() instanceof ServerLevel level) {
            if (explosionPower > 0) {
                level.explode(this, null, null, xo, yo, zo, explosionPower, false,
                        ArmorSettings.get().bowBlockDamage() ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE);
                discard();
            }
            if (shockPower > 0) {
                // Centred on a struck block's middle or a struck entity's feet.
                Vec3 at = hit instanceof EntityHitResult entityHit ? entityHit.getEntity().position()
                        : hit instanceof BlockHitResult blockHit ? Vec3.atCenterOf(blockHit.getBlockPos()) : hit.getLocation();
                shockWave(level, at);
                discard();
            }
        }
        if (!isRemoved()) super.onHit(hit);
    }

    private void shockWave(ServerLevel level, Vec3 center) {
        double radius = rules().shockRadius(shockPower);
        ArrowShockwave.spawn(level, center, radius);
        DamageSource source = damage(level, SHOCK_DAMAGE);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius + 4))) {
            double distance = shockDistance(target, center);
            float damage = rules().shockDamage(shockPower, distance);
            if (damage <= 0) continue;
            target.hurtServer(level, source, damage);
        }
    }

    /** Distance to the nearest part of a multipart mob, otherwise to the entity's own box. */
    private static double shockDistance(Entity target, Vec3 origin) {
        double best = Math.sqrt(target.getBoundingBox().distanceToSqr(origin));
        if (target instanceof EnderDragon dragon) {
            for (Entity part : dragon.getSubEntities()) best = Math.min(best, Math.sqrt(part.getBoundingBox().distanceToSqr(origin)));
        }
        return best;
    }

    private DamageSource damage(ServerLevel level, ResourceKey<DamageType> type) {
        Entity owner = getOwner();
        return new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(type), this, owner != null ? owner : this);
    }

    /**
     * The vanilla sweep only registers boxes the arrow's path enters from outside, so an arrow loosed from inside a hitbox
     * (point blank into the guardian or any big mob) flew straight through. Fall back to the nearest hittable entity whose
     * box already contains the arrow.
     */
    @Override protected java.util.Collection<EntityHitResult> findHitEntities(Vec3 from, Vec3 to) {
        java.util.Collection<EntityHitResult> swept = super.findHitEntities(from, to);
        if (!swept.isEmpty()) return swept;
        Entity nearest = null;
        double best = Double.MAX_VALUE;
        for (Entity entity : level().getEntities(this, getBoundingBox().expandTowards(getDeltaMovement()).inflate(1.0D), this::canHitEntity)) {
            AABB box = entity.getBoundingBox().inflate(0.3D);
            if (!box.contains(from)) continue;
            double distance = entity.distanceToSqr(from);
            if (distance < best) { best = distance; nearest = entity; }
        }
        return nearest == null ? swept : java.util.List.of(new EntityHitResult(nearest, from));
    }

    @Override protected void onHitEntity(EntityHitResult hit) {
        if (!(level() instanceof ServerLevel level)) return;
        Entity target = hit.getEntity();
        boolean energy = energyBolt();
        float damage = rules().arrowDamage(getDeltaMovement().length(), arrowDamage, energy);
        Entity owner = getOwner();
        DamageSource source = energy ? damage(level, ENERGY_DAMAGE) : damageSources().arrow(this, owner != null ? owner : this);
        if (owner instanceof LivingEntity living) living.setLastHurtMob(target);
        if (energy) {
            if (target instanceof LivingEntity living) living.damageCooldownTime = 0;
            if (target instanceof EnderDragonPart part) part.parentMob.damageCooldownTime = 0;
        }
        if (target.hurtServer(level, source, damage)) {
            if (!energy && target instanceof LivingEntity living) living.setArrowCount(living.getArrowCount() + 1);
            playSound(SoundEvents.ARROW_HIT, 1F, 1.2F / (random.nextFloat() * 0.2F + 0.9F));
            discard();
        } else if (energy) {
            discard();
        } else {
            // A refused hit bounces the arrow back, like a vanilla arrow.
            setDeltaMovement(getDeltaMovement().scale(-0.1));
            setYRot(getYRot() + 180);
            yRotO += 180;
        }
    }

    @Override protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putFloat("de_damage", arrowDamage);
        output.putFloat("de_explosion", explosionPower);
        output.putFloat("de_shock", shockPower);
        output.putBoolean("de_energy", energyBolt());
    }
    @Override protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        arrowDamage = sane(input.getFloatOr("de_damage", 0));
        explosionPower = sane(input.getFloatOr("de_explosion", 0));
        shockPower = sane(input.getFloatOr("de_shock", 0));
        entityData.set(ENERGY, input.getBooleanOr("de_energy", false));
    }
    private static float sane(float value) { return Float.isFinite(value) ? Math.max(0, value) : 0; }
}
