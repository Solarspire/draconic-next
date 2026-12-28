package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.api.guardian.CrystalHit;
import net.solarspire.draconicnext.api.guardian.GuardianSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * A guardian crystal (docs/next/guardian.md section 1.2). Its ward shrugs off most player damage until the guardian's
 * own fire fractures it; once the ward is gone the next hit destroys the crystal. Living crystals lock part of the
 * guardian's aegis and feed its regeneration.
 */
public class GuardianCrystal extends net.minecraft.world.entity.Entity {
    private static final EntityDataAccessor<Optional<BlockPos>> DATA_BEAM_TARGET = SynchedEntityData.defineId(GuardianCrystal.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);
    private static final EntityDataAccessor<Float> DATA_WARD = SynchedEntityData.defineId(GuardianCrystal.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_WARD_MAX = SynchedEntityData.defineId(GuardianCrystal.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_BEAM_POWER = SynchedEntityData.defineId(GuardianCrystal.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_FRACTURE = SynchedEntityData.defineId(GuardianCrystal.class, EntityDataSerializers.INT);
    private static final int STRIKE_SOUND_COOLDOWN = 5;

    private @Nullable UUID managerId;
    public int time;
    private int soundCoolDown;
    private int quietTicks = 100;

    public GuardianCrystal(EntityType<? extends GuardianCrystal> type, Level level) {
        super(type, level);
        this.blocksBuilding = true;
        this.time = this.random.nextInt(100000);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        float ward = settings().crystalWard();
        builder.define(DATA_BEAM_TARGET, Optional.empty());
        builder.define(DATA_WARD, ward);
        builder.define(DATA_WARD_MAX, ward);
        builder.define(DATA_FRACTURE, 0);
        builder.define(DATA_BEAM_POWER, 1F);
    }

    private static GuardianSettings settings() { return GuardianConfig.current().settings(); }

    public @Nullable UUID managerId() { return managerId; }
    public void setManagerId(@Nullable UUID managerId) { this.managerId = managerId; }
    public int fractureTicks() { return entityData.get(DATA_FRACTURE); }
    public boolean fractured() { return fractureTicks() > 0; }
    public float ward() { return entityData.get(DATA_WARD); }
    public float wardMax() { return entityData.get(DATA_WARD_MAX); }
    public float beamPower() { return entityData.get(DATA_BEAM_POWER); }
    public void setBeamPower(float power) { entityData.set(DATA_BEAM_POWER, power); }
    public @Nullable BlockPos beamTarget() { return entityData.get(DATA_BEAM_TARGET).orElse(null); }

    private void setWard(float ward) { entityData.set(DATA_WARD, Math.max(0F, ward)); }

    public void setBeamTarget(@Nullable BlockPos target) {
        if (!Optional.ofNullable(target).equals(entityData.get(DATA_BEAM_TARGET))) entityData.set(DATA_BEAM_TARGET, Optional.ofNullable(target));
    }

    /** Fraction of the ward remaining, for rendering. */
    public float wardFraction() {
        float max = wardMax();
        return max <= 0 ? 0F : Math.clamp(ward() / max, 0F, 1F);
    }

    @Override
    public void tick() {
        super.tick();
        if (soundCoolDown > 0) soundCoolDown--;
        time++;
        if (!(level() instanceof ServerLevel level)) return;
        GuardianFightManager manager = manager();
        if (manager == null) return;
        if (manager.isSpawning()) return;
        // The one-time release at the end of the summoning misses crystals that had not loaded yet after a restart.
        if (isPermanentlyInvulnerable()) setPermanentlyInvulnerable(false);
        quietTicks++;

        // The ward grows with the fight; it keeps its fraction when the fight size changes.
        DraconicGuardian guardian = manager.guardian();
        float max = DraconicGuardian.rules().crystalWardMax(settings(), guardian == null ? 1F : guardian.controller().scale());
        if (Math.abs(max - wardMax()) > 0.5F) {
            float fraction = wardFraction();
            entityData.set(DATA_WARD_MAX, max);
            setWard(fraction * max);
        }

        int fracture = fractureTicks();
        if (fracture > 0) {
            entityData.set(DATA_FRACTURE, fracture - 1);
            if (time % 2 == 0) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 1, getZ(), 4, 0.8, 0.8, 0.8, 0.2);
            // The fractured ward flickers a beam at the Chaos Crystal.
            setBeamTarget(random.nextInt(4) == 0 ? manager.origin() : null);
            setBeamPower(0.3F + random.nextFloat() * 0.4F);
            if (random.nextInt(12) == 0) GuardianSounds.play(level, getX(), getY(), getZ(), "guardian_crystal_unstable", 5F, 0.9F + random.nextFloat() * 0.2F, 128);
            if (fracture == 1) GuardianSounds.play(level, getX(), getY(), getZ(), "guardian_crystal_restore", 7F, 0.6F + random.nextFloat() * 0.2F, 128);
            return;
        }

        float ward = ward();
        float regenerated = DraconicGuardian.rules().regenerateCrystalWard(ward, wardMax(), quietTicks, false);
        if (regenerated > ward) {
            setWard(regenerated);
            // Recharging: a pulsing beam from the Chaos Crystal.
            setBeamTarget(manager.origin());
            setBeamPower(0.5F + 0.5F * Mth.sin(time * 0.25F));
        } else {
            setBeamTarget(null);
            setBeamPower(1F);
        }
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        output.putFloat("ward", ward());
        output.putFloat("ward_max", wardMax());
        output.putInt("fracture", fractureTicks());
        output.storeNullable("manager_id", UUIDUtil.CODEC, managerId);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        float max = input.getFloatOr("ward_max", settings().crystalWard());
        if (!Float.isFinite(max) || max < 1F) max = settings().crystalWard();
        float ward = input.getFloatOr("ward", max);
        entityData.set(DATA_WARD_MAX, max);
        setWard(Float.isFinite(ward) ? Math.min(ward, max) : max);
        entityData.set(DATA_FRACTURE, Math.max(0, input.getIntOr("fracture", 0)));
        managerId = input.read("manager_id", UUIDUtil.CODEC).orElse(null);
    }

    @Override public boolean isPickable() { return true; }
    @Override public boolean isPushable() { return false; }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (isInvulnerableToBase(source) || isRemoved() || isInvulnerable()) return false;
        GuardianFightManager manager = manager();
        boolean ownFire = manager != null && manager.crystalHitSource(source) == CrystalHit.Source.GUARDIAN;
        float ward = ward();
        if (ward <= 0F) {
            // The guardian's own fire cracks crystals open but never finishes them off: that is the players' job.
            if (ownFire) {
                fracture();
                return false;
            }
            destroy(level, source, amount);
            return true;
        }
        float dealt = amount;
        if (manager != null) {
            CrystalHit hit = DraconicGuardian.rules().crystalHit(settings(), manager.crystalHitSource(source), fractured());
            if (hit.fracture()) fracture();
            dealt *= hit.modifier();
        }
        quietTicks = 0;
        if (soundCoolDown <= 0) {
            soundCoolDown = STRIKE_SOUND_COOLDOWN;
            GuardianSounds.play(level, getX(), getY(), getZ(), "guardian_shield_strike", 6F, 0.6F + wardFraction() * 0.6F, 128);
        }
        setWard(ward - dealt);
        if (ward() <= 0F) {
            // The core is exposed: the next hit shatters it.
            level.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 1, getZ(), 24, 0.3, 0.3, 0.3, 0.25);
            GuardianSounds.play(level, getX(), getY(), getZ(), "guardian_crystal_destabilize", 8F, 1.4F, 128);
        }
        return true;
    }

    private void destroy(ServerLevel level, DamageSource source, float amount) {
        remove(RemovalReason.KILLED);
        if (!source.is(DamageTypeTags.IS_EXPLOSION)) level.explode(this, getX(), getY(), getZ(), 6.0F, false, Level.ExplosionInteraction.NONE);
        GuardianFightManager manager = manager();
        if (manager != null) manager.onCrystalDestroyed(this, source);
    }

    /** Opens the ward to full player damage for the fracture window. */
    public void fracture() {
        if (fractureTicks() == 0 && level() instanceof ServerLevel level) {
            GuardianSounds.play(level, getX(), getY(), getZ(), "guardian_crystal_destabilize", 8F, 0.5F + random.nextFloat() * 0.2F, 128);
        }
        entityData.set(DATA_FRACTURE, settings().fractureWindow());
    }

    /** Destroys the crystal without an explosion (commands), still notifying the fight. */
    public void killCrystal() {
        GuardianFightManager manager = manager();
        discard();
        if (manager != null && level() instanceof ServerLevel level) manager.onCrystalDestroyed(this, level.damageSources().generic());
    }

    public @Nullable GuardianFightManager manager() {
        if (managerId != null && level() instanceof ServerLevel level) return GuardianFights.manager(level, managerId);
        return null;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return super.shouldRenderAtSqrDistance(distance) || beamTarget() != null;
    }
}
