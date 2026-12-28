package net.solarspire.draconicnext.common.guardian.phase;

import net.solarspire.draconicnext.api.guardian.GuardianPhase;
import net.solarspire.draconicnext.api.guardian.ShieldHit;
import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.solarspire.draconicnext.common.guardian.GuardianDamage;
import net.solarspire.draconicnext.common.guardian.GuardianSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Climbs above and behind a player, then dives at them at the 1.12.2 charge speed and pulls up. */
public class DivePhase extends GuardianPhaseInstance {
    private enum Stage { LINE_UP, DIVE, PULL_UP }

    public static final float DIVE_DAMAGE = 150F;
    private static final int MAX_TICKS = 130;
    private static final int LINE_UP_TICKS = 45;
    private static final int PULL_UP_TICKS = 20;
    private static final double STRIKE_RANGE = 4.5D;
    private static final double OVERSHOOT = 20D;
    private static final float ABORT_FRACTION = 0.06F;

    private Stage stage = Stage.LINE_UP;
    private @Nullable Player target;
    private @Nullable Vec3 targetLocation;
    private int ticks, stageTicks;
    private double closest;
    private float damageTaken;
    private boolean struck;

    public DivePhase(DraconicGuardian guardian) { super(guardian); }

    @Override public GuardianPhase type() { return GuardianPhase.DIVE; }

    @Override
    public void init() {
        stage = Stage.LINE_UP;
        target = null;
        targetLocation = null;
        ticks = stageTicks = 0;
        closest = Double.MAX_VALUE;
        damageTaken = 0;
        struck = false;
    }

    @Override public void setTarget(@Nullable Player player) { target = player; }

    @Override
    public void serverTick(ServerLevel level) {
        ticks++;
        stageTicks++;
        if (stage != Stage.PULL_UP && (target == null || !isValidTarget(target))) {
            finish(false);
            return;
        }
        if (ticks > MAX_TICKS) {
            finish(struck);
            return;
        }
        switch (stage) {
            case LINE_UP -> {
                Vec3 away = new Vec3(guardian.getX() - target.getX(), 0, guardian.getZ() - target.getZ());
                away = away.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : away.normalize();
                targetLocation = target.position().add(away.scale(22D)).add(0, 22D, 0);
                if (guardian.position().distanceToSqr(targetLocation) < 12 * 12 || stageTicks >= LINE_UP_TICKS) {
                    stage = Stage.DIVE;
                    stageTicks = 0;
                    level.playSound(null, guardian.getX(), guardian.getY(), guardian.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 6F, 1.1F);
                }
            }
            case DIVE -> {
                targetLocation = target.position().add(0, 1, 0);
                double distance = guardian.headPosition().distanceTo(target.getBoundingBox().getCenter());
                if (distance <= STRIKE_RANGE) {
                    strike(level, target);
                    return;
                }
                closest = Math.min(closest, distance);
                if (stageTicks > 10 && distance - closest > OVERSHOOT) finish(false);
            }
            case PULL_UP -> {
                targetLocation = guardian.position().add(guardian.forward().scale(30D)).add(0, 24D, 0);
                if (stageTicks >= PULL_UP_TICKS) finish(true);
            }
        }
    }

    private void strike(ServerLevel level, Player player) {
        player.hurtServer(level, GuardianDamage.guardian(guardian), DIVE_DAMAGE);
        Vec3 along = guardian.getDeltaMovement().lengthSqr() < 1.0E-4 ? guardian.forward() : guardian.getDeltaMovement().normalize();
        player.push(along.x * 1.2D, 1.6D, along.z * 1.2D);
        player.syncVelocity = true;
        DraconicGuardian.impactEffect(level, player.position(), 12);
        GuardianSounds.play(level, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_DRAGON_HURT, SoundSource.HOSTILE, 6F, 0.6F, 96);
        GuardianSounds.play(level, player.getX(), player.getY(), player.getZ(), "guardian_boom", 4F, 1.4F, 96);
        struck = true;
        stage = Stage.PULL_UP;
        stageTicks = 0;
    }

    @Override
    public void onDamaged(DamageSource source, ShieldHit hit) {
        if (stage != Stage.LINE_UP || !hit.accepted()) return;
        damageTaken += hit.outcome() == ShieldHit.Outcome.HEALTH ? hit.healthDamage() : guardian.getShieldPower() - hit.shield();
        float pool = hit.outcome() == ShieldHit.Outcome.HEALTH ? guardian.getMaxHealth() : guardian.maxShield();
        if (damageTaken > pool * ABORT_FRACTION) finish(false);
    }

    @Override public @Nullable Vec3 targetLocation() { return targetLocation; }
    @Override public double cruiseSpeed() { return stage == Stage.DIVE ? 3.5D : stage == Stage.PULL_UP ? 2.4D : 2.2D; }
    @Override public double acceleration() { return stage == Stage.DIVE ? 0.3D : 0.2D; }
    @Override public float turnRate() { return stage == Stage.DIVE ? 12F : 7F; }
    @Override public double climbRate() { return stage == Stage.LINE_UP ? 1.8D : 3.2D; }
}
