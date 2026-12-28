package net.solarspire.draconicnext.common.guardian.phase;

import net.solarspire.draconicnext.api.guardian.GuardianPhase;
import net.solarspire.draconicnext.api.guardian.GuardianRules;
import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.solarspire.draconicnext.common.guardian.GuardianClientHooks;
import net.solarspire.draconicnext.common.guardian.GuardianCrystal;
import net.solarspire.draconicnext.common.guardian.GuardianDamage;
import net.solarspire.draconicnext.common.guardian.GuardianSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import java.util.List;

/**
 * The siphon laser, paced like the 1.12.2 laser: a 3 s charge, then a beam that lights at once, reaches full heat in 3 s
 * and burns every tick. Its focus snaps onto the target and keeps up with a flying player, so cover is the answer: blocks
 * stop it (and are blasted away). It fractures crystals it sweeps and lances a player it holds in clear view for too long.
 * The beam is synchronised as entity data and drawn by clients as glow particles.
 */
public class SiphonLaserPhase extends ChargeUpPhase {
    public static final int CHARGE = 60;
    private static final int LANCE_FLASH = 6;
    private static final int BLAST_INTERVAL = 4;
    private static final float BLAST_POWER = 4F;
    /** Where the focus starts relative to the target: a brief moment to react, not a slow sweep. */
    private static final double FOCUS_OFFSET = 4D;
    private @Nullable Player target;
    private @Nullable Vec3 focus;
    private int beamTicks;
    private int duration;
    private int lock;
    private int flash;
    private boolean soundStarted;

    public SiphonLaserPhase(DraconicGuardian guardian) { super(guardian, CHARGE); }

    @Override public GuardianPhase type() { return GuardianPhase.SIPHON_LASER; }

    private static GuardianRules rules() { return DraconicGuardian.rules(); }

    @Override
    public void init() {
        super.init();
        target = null;
        focus = null;
        beamTicks = lock = flash = 0;
        soundStarted = false;
        duration = guardian.level().isClientSide() ? Integer.MAX_VALUE : guardian.controller().rollLaserDuration();
    }

    @Override
    public void end() {
        super.end();
        if (!guardian.level().isClientSide()) guardian.setBeam(null, null, 0);
    }

    @Override
    public void serverTick(ServerLevel level) {
        super.serverTick(level);
        if (!isCharged()) return;
        if (!selectTarget()) {
            finish(beamTicks > 0);
            return;
        }
        Vec3 aim = target.getBoundingBox().getCenter();
        if (focus == null) {
            // Starts just off to one side so the first instant is dodgeable.
            Vec3 side = new Vec3(random.nextGaussian(), 0, random.nextGaussian());
            focus = aim.add(side.lengthSqr() < 1.0E-4 ? new Vec3(FOCUS_OFFSET, 0, 0) : side.normalize().scale(FOCUS_OFFSET));
        }
        Vec3 chase = aim.subtract(focus);
        double step = rules().laserTrackSpeed(beamTicks);
        focus = chase.length() <= step ? aim : focus.add(chase.normalize().scale(step));
        guardian.turnToward(focus, 20F);

        Vec3 head = guardian.headPosition();
        Vec3 direction = focus.subtract(head);
        if (direction.lengthSqr() < 1.0E-4) direction = guardian.forward();
        Vec3 reach = head.add(direction.normalize().scale(direction.length() + 4D));
        BlockHitResult hit = level.clip(new ClipContext(head, reach, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, guardian));
        boolean blocked = hit.getType() == HitResult.Type.BLOCK;
        Vec3 end = blocked ? hit.getLocation() : reach;
        // Cover: the beam stops short of the focus (rather than in the ground behind the target).
        double toFocus = Math.max(0D, direction.length() - 1D);
        boolean covered = blocked && end.distanceToSqr(head) < toFocus * toFocus;

        float heat = rules().laserHeat(beamTicks);
        guardian.setBeam(head, end, flash > 0 ? 2F : 0.5F + 0.5F * heat);
        if (flash > 0) flash--;

        burn(level, head, end, heat);
        if (covered && beamTicks % BLAST_INTERVAL == 0) {
            boolean griefing = level.getGameRules().get(GameRules.MOB_GRIEFING);
            level.explode(guardian, end.x, end.y, end.z, BLAST_POWER, false, griefing ? Level.ExplosionInteraction.MOB : Level.ExplosionInteraction.NONE);
        }
        updateLance(level, aim, covered);
        if (++beamTicks >= duration) finish(true);
    }

    private boolean selectTarget() {
        if (target != null && isValidTarget(target)) return true;
        List<Player> options = guardian.targetOptions();
        if (options.isEmpty()) return false;
        target = options.get(random.nextInt(options.size()));
        focus = null;
        lock = 0;
        return true;
    }

    /** Everything the beam passes through takes heat damage; crystals it sweeps are fractured. */
    private void burn(ServerLevel level, Vec3 head, Vec3 end, float heat) {
        AABB span = new AABB(head, end).inflate(1.5D);
        DamageSource source = GuardianDamage.laser(guardian);
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, span)) {
            if (entity == guardian || entity instanceof Player player && (player.isCreative() || player.isSpectator())) continue;
            if (entity.getBoundingBox().inflate(0.6D).clip(head, end).isEmpty()) continue;
            entity.setInvulnerableTime(0);
            entity.hurtServer(level, source, rules().laserDamage(heat));
        }
        for (GuardianCrystal crystal : level.getEntitiesOfClass(GuardianCrystal.class, span)) {
            if (crystal.getBoundingBox().inflate(1D).clip(head, end).isPresent()) crystal.hurtServer(level, source, rules().laserDamage(heat));
        }
    }

    /** Holding one player in clear view too long ends in a lance: a heavy share of their maximum health in one hit. */
    private void updateLance(ServerLevel level, Vec3 aim, boolean covered) {
        if (!covered && focus.distanceToSqr(aim) <= 1.5D * 1.5D) lock++;
        else lock = Math.max(0, lock - 2);
        if (lock < rules().laserLanceTicks()) return;
        lock = -rules().laserLanceTicks();
        flash = LANCE_FLASH;
        target.setInvulnerableTime(0);
        target.hurtServer(level, GuardianDamage.laser(guardian), target.getMaxHealth() * rules().laserLanceFraction());
        GuardianSounds.play(level, target.getX(), target.getY(), target.getZ(), "guardian_discharge", 6F, 1.3F, 128);
        DraconicGuardian.impactEffect(level, target.position().add(0, 1, 0), 6);
    }

    @Override
    public void clientTick() {
        super.clientTick();
        float power = guardian.beamPower();
        if (power > 0) {
            Vec3 origin = guardian.position();
            var start = guardian.beamStart();
            var end = guardian.beamEnd();
            GuardianClientHooks.get().spawnBeamParticles(origin.add(start.x(), start.y(), start.z()), origin.add(end.x(), end.y(), end.z()), power);
        }
        if (isCharged() && !soundStarted) {
            soundStarted = true;
            GuardianClientHooks.get().playBeamSound(guardian, () -> 0.6D + Math.min(1D, guardian.beamPower()), this::isEnded);
        }
    }
}
