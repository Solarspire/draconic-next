package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.common.particle.CustomParticleOptions;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions.Plasma;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Chaos Tide (docs/next/guardian.md section 1.4): while a charged attack builds, players who were in the arena are
 * held there, rescued from the void and denied flight. Server side keeps authority over abilities and rescues; the
 * client side applies the pull and glide drag to the local player's motion.
 */
public final class ArenaField {
    public static final double RADIUS = 96D;
    public static final double ESCAPE = 140D;
    public static final double FLOOR_DROP = 16D;
    public static final double CEILING = 6D;
    public static final float TRAP_FROM = 0.4F;
    public static final float FLIGHT_DENIED_FROM = 0.5F;
    private static final int AIRBORNE_GRACE = 40;
    /** Tide-edge particles: dark smoke lit violet from inside, and violet embers (shader particles, docs/next/visuals.md section 10). */
    private static final CustomParticleOptions TIDE_SMOKE = CustomParticleOptions.plasma(Plasma.SMOKE, 0.55F, 0.45F, 3.5F, 0xFFB088FF);
    private static final CustomParticleOptions TIDE_EMBER = CustomParticleOptions.plasma(Plasma.EMBER, 0.6F, 0F, 1.6F, 0xFFC27BFF);

    private final Set<UUID> held = new HashSet<>();
    private final Map<UUID, Vec3> safe = new HashMap<>();
    private int airborne;

    public void clear() {
        held.clear();
        safe.clear();
        airborne = 0;
    }

    private static double horizontal(Vec3 pos, BlockPos origin) {
        double dx = pos.x - (origin.getX() + 0.5), dz = pos.z - (origin.getZ() + 0.5);
        return Math.sqrt(dx * dx + dz * dz);
    }

    public void serverTick(DraconicGuardian guardian, GuardianFightManager fight, BlockPos origin, float progress, boolean trap, boolean denyFlight) {
        if (trap && progress >= TRAP_FROM) {
            for (ServerPlayer player : fight.trackedPlayers()) {
                if (!guardian.isAgroTarget(player)) continue;
                UUID id = player.getUUID();
                double distance = horizontal(player.position(), origin);
                if (!held.contains(id)) {
                    if (distance > RADIUS) continue;
                    held.add(id);
                }
                if (distance > ESCAPE) {
                    held.remove(id);
                    continue;
                }
                if (player.onGround() && distance <= RADIUS) safe.put(id, player.position());
                if (player.getY() < origin.getY() - FLOOR_DROP) {
                    Vec3 back = safe.getOrDefault(id, Vec3.atCenterOf(origin).add(0, 4, 0));
                    player.teleportTo(back.x, back.y, back.z);
                    player.resetFallDistance();
                }
            }
        }
        if (denyFlight && progress >= FLIGHT_DENIED_FROM) {
            for (ServerPlayer player : fight.trackedPlayers()) {
                if (player.isCreative() || player.isSpectator()) continue;
                if (player.getY() > origin.getY() + CEILING && player.getAbilities().flying) {
                    player.getAbilities().flying = false;
                    player.onUpdateAbilities();
                }
            }
        }
    }

    /** Local player motion and the smoke churning at the tide's edge. */
    public void clientTick(DraconicGuardian guardian, Player player, BlockPos origin, float progress, boolean trap, boolean denyFlight, RandomSource random) {
        if (player.isCreative() || player.isSpectator()) return;
        var level = guardian.level();
        if (trap && progress >= TRAP_FROM) {
            double distance = horizontal(player.position(), origin);
            if (distance > RADIUS && distance < ESCAPE) {
                double strength = (distance - RADIUS) / 12D * progress * 0.25D;
                Vec3 in = new Vec3(origin.getX() + 0.5 - player.getX(), 0, origin.getZ() + 0.5 - player.getZ()).normalize().scale(strength);
                player.setDeltaMovement(player.getDeltaMovement().add(in));
            }
            // The tide's edge: soft violet-lit shader smoke drifting inward with the odd ember (was vanilla large smoke,
            // three a tick, which read as flat grey squares filling the air).
            for (int i = 0; i < 2; i++) {
                double angle = random.nextDouble() * Math.PI * 2D;
                double r = RADIUS + random.nextGaussian() * 3D;
                double x = origin.getX() + 0.5 + Math.cos(angle) * r, z = origin.getZ() + 0.5 + Math.sin(angle) * r;
                double y = origin.getY() - 6 + random.nextDouble() * 40D;
                boolean ember = i == 1 && random.nextInt(3) == 0;
                if (i == 1 && !ember) continue;
                double speed = (ember ? 0.12D : 0.08D) * progress;
                level.addParticle(ember ? TIDE_EMBER : TIDE_SMOKE, true, false, x, y, z, -Math.cos(angle) * speed, 0.01D, -Math.sin(angle) * speed);
            }
        }
        if (denyFlight && progress >= FLIGHT_DENIED_FROM) {
            boolean high = player.getY() > origin.getY() + CEILING;
            if (high && player.isFallFlying()) {
                Vec3 motion = player.getDeltaMovement();
                player.setDeltaMovement(motion.x * 0.85D, (motion.y > 0 ? motion.y * 0.85D : motion.y) - 0.04D, motion.z * 0.85D);
            }
            if (player.onGround() || !high) {
                airborne = 0;
            } else if (++airborne > AIRBORNE_GRACE) {
                double pull = Mth.clamp(airborne - AIRBORNE_GRACE, 0, 120) / 240D;
                player.setDeltaMovement(player.getDeltaMovement().add(0, -pull, 0));
            }
        } else {
            airborne = 0;
        }
    }
}
