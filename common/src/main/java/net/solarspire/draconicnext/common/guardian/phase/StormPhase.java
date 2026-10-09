package net.solarspire.draconicnext.common.guardian.phase;

import net.solarspire.draconicnext.api.guardian.GuardianPhase;
import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.solarspire.draconicnext.common.guardian.GuardianProjectile;
import net.solarspire.draconicnext.common.guardian.GuardianSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Storm: volleys of six-bolt fans, each preceded by a (shortening) recharge from the Chaos Crystal. */
public class StormPhase extends ChargeUpPhase {
    private static final int FAN = 6;
    private static final double FAN_SPREAD = Math.toRadians(15D);
    private @Nullable Player target;
    private int volley;
    private int volleys;
    private int shot;

    public StormPhase(DraconicGuardian guardian) {
        super(guardian, DraconicGuardian.rules().stormRecharge(0));
        trapPlayers = denyFlight = true;
    }

    @Override public GuardianPhase type() { return GuardianPhase.STORM; }

    @Override
    public void init() {
        super.init();
        target = null;
        volley = shot = 0;
        volleys = guardian.level().isClientSide() ? 1 : DraconicGuardian.rules().stormVolleys(guardian.controller().fightSize());
    }

    @Override
    public void serverTick(ServerLevel level) {
        super.serverTick(level);
        if (!isCharged()) return;
        if (target == null || !isValidTarget(target)) {
            target = pickVisible(level);
            if (target == null) {
                finish(volley > 0);
                return;
            }
        }
        guardian.turnToward(target.position(), 12F);
        Vec3 mouth = guardian.mouth();
        Vec3 aim = lead(target, mouth, GuardianProjectile.SPEED).subtract(mouth);
        // Fan from one side to the other, one bolt per tick.
        double offset = -FAN_SPREAD / 2D + FAN_SPREAD * shot / (FAN - 1);
        double cos = Math.cos(offset), sin = Math.sin(offset);
        Vec3 dir = new Vec3(aim.x * cos - aim.z * sin, aim.y + random.nextGaussian() * 0.6D, aim.x * sin + aim.z * cos);
        GuardianProjectile.fire(level, guardian, mouth, dir, null, DraconicGuardian.BOLT_RADIUS, DraconicGuardian.BOLT_POWER);
        if (shot == 0) {
            GuardianSounds.play(level, guardian.getX(), guardian.getY(), guardian.getZ(), SoundEvents.ENDER_DRAGON_SHOOT, SoundSource.HOSTILE, 7F,
                    0.8F + random.nextFloat() * 0.2F, 160);
        }
        if (++shot < FAN) return;
        shot = 0;
        target = null;
        if (++volley >= volleys) finish(true);
        else recharge(DraconicGuardian.rules().stormRecharge(volley));
    }

    /** Prefers players the guardian can see. */
    private @Nullable Player pickVisible(ServerLevel level) {
        List<Player> options = guardian.targetOptions();
        if (options.isEmpty()) return null;
        List<Player> visible = new ArrayList<>();
        Vec3 eye = guardian.headPosition();
        for (Player player : options) {
            var hit = level.clip(new ClipContext(eye, player.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, guardian));
            if (hit.getType() == HitResult.Type.MISS) visible.add(player);
        }
        List<Player> pool = visible.isEmpty() ? options : visible;
        return pool.get(random.nextInt(pool.size()));
    }
}
