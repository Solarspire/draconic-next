package net.solarspire.draconicnext.common.guardian.phase;

import net.solarspire.draconicnext.api.guardian.GuardianPhase;
import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.solarspire.draconicnext.common.guardian.GuardianDamage;
import net.solarspire.draconicnext.common.guardian.GuardianSounds;
import net.solarspire.draconicnext.common.guardian.GuardianWither;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Nova: low over the arena, the guardian releases three shock rings that race outward along the ground. Anything near
 * the ground as a ring passes is struck and thrown; jumping or flying over it avoids the hit.
 */
public class NovaPhase extends ChargeUpPhase {
    private static final int CHARGE = 60;
    private static final int[] RELEASES = {0, 20, 40};
    private static final double BAND = 1.75D;
    private static final double GROUND_CLEARANCE = 3D;
    private final Set<UUID>[] struck;

    @SuppressWarnings("unchecked")
    public NovaPhase(DraconicGuardian guardian) {
        super(guardian, CHARGE);
        struck = new Set[RELEASES.length];
        for (int i = 0; i < struck.length; i++) struck[i] = new HashSet<>();
    }

    @Override public GuardianPhase type() { return GuardianPhase.NOVA; }

    @Override
    public void init() {
        super.init();
        for (Set<UUID> set : struck) set.clear();
    }

    private double ringRadius(int ring, float chargedTicks) {
        return DraconicGuardian.rules().novaRingRadius(chargedTicks - RELEASES[ring]);
    }

    @Override
    public void serverTick(ServerLevel level) {
        super.serverTick(level);
        if (!isCharged()) return;
        for (int ring = 0; ring < RELEASES.length; ring++) {
            if (chargedTime == RELEASES[ring]) {
                GuardianSounds.play(level, guardian.getX(), guardian.getY(), guardian.getZ(), "guardian_discharge", 10F, 0.6F + ring * 0.15F, 192);
                GuardianSounds.play(level, guardian.getX(), guardian.getY(), guardian.getZ(), SoundEvents.WARDEN_SONIC_BOOM,
                        SoundSource.HOSTILE, 10F, 0.7F + ring * 0.1F, 192);
            }
            if (chargedTime < RELEASES[ring]) continue;
            double radius = ringRadius(ring, chargedTime);
            if (radius <= DraconicGuardian.rules().novaMaxRadius()) strike(level, ring, radius);
        }
        double lastRing = ringRadius(RELEASES.length - 1, chargedTime);
        if (lastRing > DraconicGuardian.rules().novaMaxRadius()) finish(true);
    }

    private void strike(ServerLevel level, int ring, double radius) {
        BlockPos origin = guardian.arenaOrFallback();
        double cx = origin.getX() + 0.5, cz = origin.getZ() + 0.5;
        double reach = radius + BAND;
        AABB area = new AABB(cx - reach, origin.getY() - 12, cz - reach, cx + reach, origin.getY() + 24, cz + reach);
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, area)) {
            if (entity == guardian || entity instanceof GuardianWither || struck[ring].contains(entity.getUUID())) continue;
            if (entity instanceof Player player && (player.isCreative() || player.isSpectator())) continue;
            double dx = entity.getX() - cx, dz = entity.getZ() - cz;
            double distance = Math.sqrt(dx * dx + dz * dz);
            if (Math.abs(distance - radius) > BAND || !nearGround(level, entity)) continue;
            struck[ring].add(entity.getUUID());
            entity.hurtServer(level, GuardianDamage.guardian(guardian), DraconicGuardian.rules().novaDamage());
            double nx = distance < 0.01 ? 1 : dx / distance, nz = distance < 0.01 ? 0 : dz / distance;
            entity.push(nx * 1.8D, 0.6D, nz * 1.8D);
            entity.syncVelocity = true;
        }
    }

    private static boolean nearGround(ServerLevel level, LivingEntity entity) {
        if (entity.onGround()) return true;
        BlockPos.MutableBlockPos pos = entity.blockPosition().mutable();
        for (int i = 0; i <= GROUND_CLEARANCE; i++) {
            if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) return true;
            pos.move(0, -1, 0);
        }
        return false;
    }

    @Override
    public void clientTick() {
        super.clientTick();
        if (!isCharged()) return;
        BlockPos origin = guardian.arenaOrFallback();
        double cx = origin.getX() + 0.5, cz = origin.getZ() + 0.5;
        for (int ring = 0; ring < RELEASES.length; ring++) {
            if (chargedTime < RELEASES[ring]) continue;
            double radius = ringRadius(ring, chargedTime);
            if (radius > DraconicGuardian.rules().novaMaxRadius()) continue;
            int points = (int) Math.min(96, 12 + radius * 1.2D);
            for (int i = 0; i < points; i++) {
                double angle = (i + random.nextDouble()) / points * Math.PI * 2D;
                double x = cx + Math.cos(angle) * radius, z = cz + Math.sin(angle) * radius;
                double y = guardian.groundAt(x, z) + 0.3D;
                guardian.level().addParticle(i % 16 == 0 ? ParticleTypes.SONIC_BOOM : ParticleTypes.END_ROD, true, true, x, y, z,
                        Math.cos(angle) * 0.08D, 0.02D, Math.sin(angle) * 0.08D);
            }
        }
    }
}
