package net.solarspire.draconicnext.common.guardian.phase;

import net.solarspire.draconicnext.api.guardian.GuardianPhase;
import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.solarspire.draconicnext.common.guardian.GuardianLeash;
import net.solarspire.draconicnext.common.guardian.GuardianProjectile;
import net.solarspire.draconicnext.common.guardian.GuardianSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A fast, low run straight over the players crowding it, spraying bolts below and to the sides. Flies at the 1.12.2
 * cover-fire speed but fires a bolt every third tick instead of every tick. The run ends past the player (or, with no
 * player, across the arena), always inside the leash.
 */
public class StrafePhase extends GuardianPhaseInstance {
    private static final int MAX_TICKS = 80;
    private static final int FIRE_INTERVAL = 3;
    /** How far past the player the run carries on. */
    private static final double PAST = 36D;
    private @Nullable Vec3 exit;
    private int ticks;

    public StrafePhase(DraconicGuardian guardian) { super(guardian); }

    @Override public GuardianPhase type() { return GuardianPhase.STRAFE; }

    @Override
    public void init() {
        exit = null;
        ticks = 0;
    }

    @Override
    public void serverTick(ServerLevel level) {
        if (exit == null) {
            // The run ends where the leash lets it, so reaching the end is always possible.
            exit = planChord();
            if (guardian.arenaOrigin() != null) exit = GuardianLeash.goal(exit, guardian.arenaOrigin());
        }
        ticks++;
        if (ticks % FIRE_INTERVAL == 0) {
            Vec3 mouth = guardian.mouth();
            Vec3 aim = guardian.position().add((random.nextDouble() - 0.5D) * 36D, -14D - random.nextDouble() * 16D, (random.nextDouble() - 0.5D) * 36D);
            GuardianProjectile.fire(level, guardian, mouth, aim.subtract(mouth), aim, DraconicGuardian.BOLT_RADIUS, DraconicGuardian.BOLT_POWER);
            if (ticks % (FIRE_INTERVAL * 3) == 0) {
                GuardianSounds.play(level, guardian.getX(), guardian.getY(), guardian.getZ(), SoundEvents.ENDER_DRAGON_SHOOT, SoundSource.HOSTILE, 5F,
                        0.85F + random.nextFloat() * 0.3F, 128);
            }
        }
        if (guardian.position().distanceToSqr(exit) < 12 * 12) finish(true);
        else if (ticks >= MAX_TICKS) finish(true);
    }

    /** Over the nearest player and on past them, or through the arena centre to the far side, at a lowish altitude. */
    private Vec3 planChord() {
        BlockPos origin = guardian.arenaOrFallback();
        Player nearest = null;
        double best = Double.MAX_VALUE;
        for (Player player : guardian.targetOptions()) {
            double distance = player.distanceToSqr(guardian);
            if (distance < best) {
                best = distance;
                nearest = player;
            }
        }
        if (nearest != null) {
            Vec3 across = new Vec3(nearest.getX() - guardian.getX(), 0, nearest.getZ() - guardian.getZ());
            across = across.lengthSqr() < 1.0E-4 ? guardian.forward() : across.normalize();
            double x = nearest.getX() + across.x * PAST, z = nearest.getZ() + across.z * PAST;
            return new Vec3(x, Math.max(nearest.getY() + 14D, guardian.groundAt(x, z) + 10D), z);
        }
        double cx = origin.getX() + 0.5, cz = origin.getZ() + 0.5;
        double angle = Math.atan2(guardian.getZ() - cz, guardian.getX() - cx) + Math.PI + (random.nextDouble() - 0.5D) * 0.6D;
        double x = cx + Math.cos(angle) * 70D, z = cz + Math.sin(angle) * 70D;
        return new Vec3(x, Math.max(origin.getY() + 22D, guardian.groundAt(x, z) + 10D), z);
    }

    @Override public @Nullable Vec3 targetLocation() { return exit; }
    @Override public double cruiseSpeed() { return 3.2D; }
    @Override public double acceleration() { return 0.25D; }
    @Override public float turnRate() { return 5F; }
    @Override public double climbRate() { return 1.0D; }
}
