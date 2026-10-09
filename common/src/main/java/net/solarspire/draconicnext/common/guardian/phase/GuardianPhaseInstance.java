package net.solarspire.draconicnext.common.guardian.phase;

import net.solarspire.draconicnext.api.guardian.GuardianPhase;
import net.solarspire.draconicnext.api.guardian.ShieldHit;
import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Per-guardian behaviour for one {@link GuardianPhase}. Instances are created lazily by the {@link GuardianPhaseManager}
 * and hold per-guardian state only. Flight parameters feed the guardian's glider while the phase is active.
 */
public abstract class GuardianPhaseInstance {
    protected final DraconicGuardian guardian;
    protected final RandomSource random = RandomSource.create();

    protected GuardianPhaseInstance(DraconicGuardian guardian) {
        this.guardian = guardian;
    }

    public abstract GuardianPhase type();

    public boolean hovering() { return type().hovering(); }

    public void init() {}

    /** Called when the guardian leaves this phase. */
    public void end() {}

    public void serverTick(ServerLevel level) {}

    public void clientTick() {}

    /** Server tick for every initialised phase, regardless of which one is active. */
    public void globalServerTick() {}

    /** Where the glider (or hover) steers; null holds course. */
    public @Nullable Vec3 targetLocation() { return null; }

    /** Desired speed in blocks per tick. */
    public double cruiseSpeed() { return 1.7D; }

    /** How quickly the velocity eases toward the desired velocity (fraction per tick). */
    public double acceleration() { return 0.15D; }

    /** Turn limit in degrees per tick (at standstill; less at speed). */
    public float turnRate() { return 4.5F; }

    /** Vertical speed limit in blocks per tick. */
    public double climbRate() { return 0.9D; }

    /** Within this distance of the target the glider slows down; 0 disables. */
    public double arrivalRadius() { return 0D; }

    /** The guardian was hit (after the aegis pipeline decided the outcome). */
    public void onDamaged(DamageSource source, ShieldHit hit) {}

    /** Phase specific client sync. */
    public void handleSync(int func, int value) {}

    public void setTarget(@Nullable Player player) {}

    public boolean invulnerable() { return false; }

    /** Ends an attack: tells the planner how it went and returns to circling. */
    protected void finish(boolean success) {
        if (guardian.level().isClientSide()) return;
        if (type().attack()) guardian.controller().attackFinished(type(), success);
        guardian.phases().set(GuardianPhase.CIRCLE);
    }

    public boolean isEnded() {
        return guardian.phases().current() != this || guardian.isRemoved() || guardian.getHealth() <= 0;
    }

    public boolean isValidTarget(@Nullable LivingEntity entity) {
        if (entity instanceof Player player) return guardian.isAgroTarget(player);
        return entity != null && entity.isAlive() && entity.level() == guardian.level() && entity.distanceToSqr(guardian) < 300 * 300;
    }

    /** Lead aim: where {@code target} will be when a bolt flying at {@code speed} blocks per tick arrives. */
    protected static Vec3 lead(LivingEntity target, Vec3 from, double speed) {
        Vec3 at = target.getBoundingBox().getCenter();
        double time = Math.min(40D, at.distanceTo(from) / Math.max(0.1D, speed));
        Vec3 motion = target.getDeltaMovement();
        return at.add(motion.x * time, Math.max(-0.5D, motion.y) * time * 0.5D, motion.z * time);
    }
}
