package net.solarspire.draconicnext.common.guardian.phase;

import net.solarspire.draconicnext.api.guardian.AttackDecision;
import net.solarspire.draconicnext.api.guardian.GuardianPhase;
import net.solarspire.draconicnext.api.guardian.GuardianRules;
import net.solarspire.draconicnext.api.guardian.PlanningContext;
import net.solarspire.draconicnext.api.guardian.ShieldHit;
import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.solarspire.draconicnext.common.guardian.GuardianFightManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import java.util.List;

/**
 * Between attacks: patrols the arena on a breathing ring (docs/next/guardian.md section 1.3) while the planner decides
 * when and how to attack. The ring's centre is drawn toward the nearest player, so the patrol keeps sweeping past them
 * instead of drifting off; it stays inside the leash ({@code GuardianLeash}) and at a steady altitude.
 */
public class CirclePhase extends GuardianPhaseInstance {
    /** How far ahead on the orbit the guardian aims, radians. */
    private static final double LEAD = 0.45D;
    private static final double NEAR_GUARDIAN = 36D, ARENA_FLOOR = 28D, FLOOR_HEIGHT = 10D;
    /** The ring's centre follows the nearest player: this share of their offset from the crystal, at most {@link #MAX_PULL}. */
    private static final double PULL = 0.5D, MAX_PULL = 28D, PULL_EASE = 0.02D;
    /** Players further than this from the crystal (horizontally) don't draw the ring. */
    private static final double ENGAGE_RANGE = 140D;
    /** Clearance over the ground under the patrol point. */
    private static final double CLEARANCE = 12D;
    /** Fewest ticks between direction reversals when hit. */
    private static final int REVERSE_COOLDOWN = 200;
    private @Nullable Vec3 targetLocation;
    private int direction = 1;
    private double wave;
    private double pullX, pullZ;
    private long lastReverse = Long.MIN_VALUE / 2;

    public CirclePhase(DraconicGuardian guardian) {
        super(guardian);
        wave = random.nextDouble() * Math.PI * 2D;
    }

    @Override public GuardianPhase type() { return GuardianPhase.CIRCLE; }

    @Override
    public void init() {
        targetLocation = null;
    }

    @Override
    public void serverTick(ServerLevel level) {
        AttackDecision decision = guardian.controller().plan(context());
        if (decision.attacks()) {
            guardian.startAttack(decision);
            if (guardian.phases().current() != this) return;
        }
        orbit();
    }

    private PlanningContext context() {
        GuardianFightManager fight = guardian.fight();
        BlockPos origin = guardian.arenaOrigin();
        List<Player> targets = guardian.targetOptions();
        int nearGuardian = 0, onFloor = 0;
        double nearest = -1;
        for (Player player : targets) {
            double distance = player.distanceTo(guardian);
            if (nearest < 0 || distance < nearest) nearest = distance;
            if (distance <= NEAR_GUARDIAN) nearGuardian++;
            if (origin != null) {
                double dx = player.getX() - (origin.getX() + 0.5), dz = player.getZ() - (origin.getZ() + 0.5);
                double dy = player.getY() - origin.getY();
                if (dx * dx + dz * dz <= ARENA_FLOOR * ARENA_FLOOR && dy > -6 && dy < FLOOR_HEIGHT) onFloor++;
            }
        }
        float healthFraction = guardian.getMaxHealth() <= 0 ? 0F : guardian.getHealth() / guardian.getMaxHealth();
        int total = fight != null && fight.crystalsCounted() ? fight.totalCrystals() : 0;
        return new PlanningContext(nearGuardian, onFloor, nearest, guardian.vendettaDistance(), fight != null && origin != null,
                guardian.shieldFraction(), healthFraction, guardian.aliveCrystals(), total);
    }

    /** Aims a little ahead of the guardian's current angle around the (player-drawn) ring centre. */
    private void orbit() {
        BlockPos origin = guardian.arenaOrFallback();
        double cx = origin.getX() + 0.5, cz = origin.getZ() + 0.5;
        Player nearest = nearestEngaged(cx, cz);
        double wantX = 0, wantZ = 0;
        if (nearest != null) {
            wantX = (nearest.getX() - cx) * PULL;
            wantZ = (nearest.getZ() - cz) * PULL;
            double length = Math.sqrt(wantX * wantX + wantZ * wantZ);
            if (length > MAX_PULL) {
                wantX *= MAX_PULL / length;
                wantZ *= MAX_PULL / length;
            }
        }
        pullX += (wantX - pullX) * PULL_EASE;
        pullZ += (wantZ - pullZ) * PULL_EASE;
        double ox = cx + pullX, oz = cz + pullZ;
        double angle = Math.atan2(guardian.getZ() - oz, guardian.getX() - ox) + LEAD * direction;
        boolean bare = guardian.fight() != null && guardian.fight().crystalsCounted() && guardian.aliveCrystals() == 0;
        GuardianRules.Point point = DraconicGuardian.rules().orbitPoint(angle, wave, bare);
        double x = ox + point.x(), z = oz + point.z();
        double y = Math.max(origin.getY() + point.y(), guardian.groundAt(x, z) + CLEARANCE);
        targetLocation = new Vec3(x, y, z);
    }

    /** The target player nearest to the guardian that is still over (or near) the arena. */
    private @Nullable Player nearestEngaged(double cx, double cz) {
        Player nearest = null;
        double best = Double.MAX_VALUE;
        for (Player player : guardian.targetOptions()) {
            double dx = player.getX() - cx, dz = player.getZ() - cz;
            if (dx * dx + dz * dz > ENGAGE_RANGE * ENGAGE_RANGE) continue;
            double distance = player.distanceToSqr(guardian);
            if (distance < best) {
                best = distance;
                nearest = player;
            }
        }
        return nearest;
    }

    @Override
    public void onDamaged(DamageSource source, ShieldHit hit) {
        long now = guardian.level().getGameTime();
        if (hit.accepted() && now - lastReverse >= REVERSE_COOLDOWN && random.nextFloat() < 0.125F) {
            direction = -direction;
            lastReverse = now;
        }
    }

    @Override public @Nullable Vec3 targetLocation() { return targetLocation; }
    // 1.12.2 patrol pace: about 1.7 blocks a tick between attacks; gentle climbs, no lurching up and down.
    @Override public double cruiseSpeed() { return 1.7D; }
    @Override public float turnRate() { return 4.5F; }
    @Override public double climbRate() { return 0.5D; }
}
