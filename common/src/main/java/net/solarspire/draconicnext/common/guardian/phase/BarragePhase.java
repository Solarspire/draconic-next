package net.solarspire.draconicnext.common.guardian.phase;

import net.solarspire.draconicnext.api.guardian.GuardianPhase;
import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.solarspire.draconicnext.common.guardian.GuardianProjectile;
import net.solarspire.draconicnext.common.guardian.GuardianSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Bears down on a player, like the 1.12.2 bombardment, firing quick salvos of three leading bolts whenever they are ahead
 * and in range. It flies at them (over their heads), fast while far and easing off as it closes; when it overflies them
 * it banks round and comes again rather than backing off. The salvos keep the total bolt count well below the 1.12.2
 * two-tick stream.
 */
public class BarragePhase extends GuardianPhaseInstance {
    private static final int SALVOS = 6;
    private static final int SALVO_INTERVAL = 8;
    private static final int MAX_TICKS = 160;
    private static final double MIN_RANGE = 20D, MAX_RANGE = 90D;
    /** How far over the player's head it aims. */
    private static final double OVERHEAD = 16D;
    /** It eases off toward this range and speeds up beyond it. */
    private static final double SWEET_SPOT = 45D;

    private @Nullable Player target;
    private @Nullable Vec3 targetLocation;
    private int ticks;
    private int salvos;
    private int salvoClock;

    public BarragePhase(DraconicGuardian guardian) { super(guardian); }

    @Override public GuardianPhase type() { return GuardianPhase.BARRAGE; }

    @Override
    public void init() {
        target = null;
        targetLocation = null;
        ticks = salvos = salvoClock = 0;
    }

    @Override public void setTarget(@Nullable Player player) { target = player; }

    @Override
    public void serverTick(ServerLevel level) {
        ticks++;
        if (target == null || !isValidTarget(target)) {
            finish(salvos > 0);
            return;
        }
        if (ticks > MAX_TICKS) {
            finish(salvos > 0);
            return;
        }
        double distance = target.distanceTo(guardian);
        // Straight at them, over their heads: never away from them.
        targetLocation = target.position().add(0, OVERHEAD, 0);

        Vec3 toTarget = target.position().subtract(guardian.position());
        double off = Math.abs(Mth.wrapDegrees(DraconicGuardian.yawToward(toTarget.x, toTarget.z) - guardian.getYRot()));
        boolean inArc = off < 60D && distance >= MIN_RANGE && distance <= MAX_RANGE;
        if (inArc || salvoClock % SALVO_INTERVAL != 0) salvoClock++;
        int phase = salvoClock % SALVO_INTERVAL;
        if (inArc && phase >= 1 && phase <= 3) fire(level, target, phase == 1);
        if (phase == 3 && inArc) {
            salvos++;
            if (salvos >= SALVOS) finish(true);
        }
    }

    private void fire(ServerLevel level, Player player, boolean sound) {
        Vec3 mouth = guardian.mouth();
        Vec3 aim = lead(player, mouth, GuardianProjectile.SPEED).add(random.nextGaussian() * 2D, random.nextGaussian() * 1D, random.nextGaussian() * 2D);
        GuardianProjectile.fire(level, guardian, mouth, aim.subtract(mouth), aim, DraconicGuardian.BOLT_RADIUS, DraconicGuardian.BOLT_POWER);
        if (sound) {
            GuardianSounds.play(level, guardian.getX(), guardian.getY(), guardian.getZ(), SoundEvents.ENDER_DRAGON_SHOOT, SoundSource.HOSTILE, 6F,
                    0.9F + random.nextFloat() * 0.2F, 128);
        }
    }

    @Override public @Nullable Vec3 targetLocation() { return targetLocation; }

    @Override
    public double cruiseSpeed() {
        if (target == null) return 1D;
        return Math.clamp((target.distanceTo(guardian) - SWEET_SPOT) / 10D, 1.0D, 3.0D);
    }

    @Override public double acceleration() { return 0.2D; }
    @Override public float turnRate() { return 7F; }
    @Override public double climbRate() { return 1.6D; }
}
