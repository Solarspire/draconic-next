package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.api.guardian.GuardianTimeline;
import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.logging.LogUtils;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * The risen chaos crystal bursting apart at the end of a Devourer hand-off (docs/next/guardian.md section 1.8), as in
 * the original mod. The entity is the anchor and the clock: {@code ChaosCrystalShatterRenderer} draws the white flash,
 * the tumbling fragments and the expanding shell from its age, so every client sees the same burst without per-shard
 * networking. The server plays the burst, shoves players caught by the shell's front (knockback only) and sends the
 * taunt title.
 */
public class ChaosCrystalShatter extends Entity {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Ticks before the burst. The burst coincides with the guardian's end, so there is no visible wind-up. */
    public static final int CRACK_TICKS = 0;
    /** Total lifetime: long enough for the shell to run out to {@link #SHOCKWAVE_MAX_RADIUS}. */
    public static final int LIFETIME = 140;
    /** Blocks per tick the shell's front travels. */
    public static final double SHOCKWAVE_SPEED = 2.4D;
    public static final double SHOCKWAVE_MAX_RADIUS = 110D;
    /** Half-width of the band round the front that shoves players. */
    private static final double FRONT_THICKNESS = 4D;
    private static final double TITLE_RANGE = 256D;
    /** Debris variants for {@code GuardianClientHooks.spawnCrystalDebris}. */
    public static final int DEBRIS_DUST = 0, DEBRIS_GLINT = 1, DEBRIS_ENERGY = 2;

    private boolean hasBurst;
    private boolean clientBurst;
    private int killCount;

    public ChaosCrystalShatter(EntityType<? extends ChaosCrystalShatter> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public void setKillCount(int killCount) { this.killCount = killCount; }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    /** Radius of the shell's front: zero until the burst, then travelling out at a constant speed to its reach. */
    public double shockwaveRadius(float partialTicks) {
        float age = tickCount + partialTicks - CRACK_TICKS;
        if (age <= 0) return 0D;
        return Math.min(age * SHOCKWAVE_SPEED, SHOCKWAVE_MAX_RADIUS);
    }

    @Override
    public void tick() {
        super.tick();
        setDeltaMovement(Vec3.ZERO);
        if (!(level() instanceof ServerLevel level)) {
            clientTick();
            return;
        }
        if (!hasBurst && tickCount > CRACK_TICKS) {
            hasBurst = true;
            burst(level);
        }
        if (hasBurst) shove(level);
        if (tickCount >= LIFETIME) discard();
    }

    private void burst(ServerLevel level) {
        GuardianContent content = GuardianContent.get();
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, net.solarspire.draconicnext.common.world.ChaosIslandImplosion.FAR_VOLUME, 0.5F);
        level.playSound(null, getX(), getY(), getZ(), content.sound("guardian_explosion"), SoundSource.HOSTILE, net.solarspire.draconicnext.common.world.ChaosIslandImplosion.FAR_VOLUME, 0.7F);
        level.playSound(null, getX(), getY(), getZ(), content.sound("guardian_boom"), SoundSource.HOSTILE, net.solarspire.draconicnext.common.world.ChaosIslandImplosion.FAR_VOLUME, 0.6F);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, true, true, getX(), getY(), getZ(), 6, 2D, 1.5D, 2D, 0D);

        // It gets less patient every time it is put down: the first hand-offs get the escalating taunt.
        boolean early = GuardianTimeline.earlyHandOff(killCount);
        String titleKey = early ? "msg.de.guardianShatter.title" : "msg.de.guardianShatter.repeat.title";
        String subtitleKey = early ? "msg.de.guardianShatter.taunt" : "msg.de.guardianShatter.repeat.subtitle";
        AABB box = getBoundingBox().inflate(TITLE_RANGE);
        int sent = 0;
        for (ServerPlayer player : level.players()) {
            if (!box.intersects(player.getBoundingBox())) continue;
            DraconicNext.platform().sendToPlayer(player, new GuardianTitlePayload(titleKey, subtitleKey, killCount, 12, 110, 35));
            sent++;
        }
        LOGGER.info("Chaos crystal shatter, kill {}, taunting {} player(s)", killCount, sent);
    }

    /** Players inside the band round the front are shoved outward and up, weaker as the shell spreads. */
    private void shove(ServerLevel level) {
        double radius = shockwaveRadius(0F);
        if (radius >= SHOCKWAVE_MAX_RADIUS) return;
        double inner = radius - FRONT_THICKNESS, outer = radius + FRONT_THICKNESS;
        AABB box = new AABB(getX() - outer, getY() - 48, getZ() - outer, getX() + outer, getY() + 48, getZ() + outer);
        for (Player player : level.getEntitiesOfClass(Player.class, box)) {
            if (player.isCreative() || player.isSpectator()) continue;
            double dx = player.getX() - getX(), dz = player.getZ() - getZ();
            double distance = Math.sqrt(dx * dx + dz * dz);
            if (distance < inner || distance > outer || distance < 0.01D) continue;
            double power = 1.6D * (1D - Math.abs(distance - radius) / FRONT_THICKNESS) * (1D - radius / SHOCKWAVE_MAX_RADIUS);
            player.push(dx / distance * power, power * 0.6D, dz / distance * power);
            player.syncVelocity = true;
            player.resetFallDistance();
        }
    }

    private void clientTick() {
        GuardianClientHooks hooks = GuardianClientHooks.get();
        if (tickCount <= CRACK_TICKS) return;
        if (!clientBurst) {
            clientBurst = true;
            for (int i = 0; i < 220; i++) debris(hooks, DEBRIS_DUST, 0.35D + random.nextDouble() * 1.25D, 1.5D);
            for (int i = 0; i < 140; i++) debris(hooks, DEBRIS_GLINT, 0.8D + random.nextDouble() * 2.2D, 1.0D);
            for (int i = 0; i < 90; i++) debris(hooks, DEBRIS_ENERGY, 0.25D + random.nextDouble() * 0.9D, 2.0D);
        } else if (tickCount - CRACK_TICKS < 25) {
            // Chaos energy keeps venting out of the wound for a moment after the blast.
            for (int i = 0; i < 6; i++) debris(hooks, DEBRIS_ENERGY, 0.18D + random.nextDouble() * 0.35D, 2.5D);
        }
        double radius = shockwaveRadius(0F);
        if (radius <= 0D || radius >= SHOCKWAVE_MAX_RADIUS) return;
        // Dust kicked up along the front.
        int count = (int) Math.min(60, 12 + radius);
        for (int i = 0; i < count; i++) {
            double angle = random.nextDouble() * Math.PI * 2D;
            double r = radius + (random.nextDouble() - 0.5D) * 3D;
            level().addParticle(random.nextBoolean() ? ParticleTypes.LARGE_SMOKE : ParticleTypes.CLOUD, true, true, getX() + Math.cos(angle) * r,
                    getY() - 12D + random.nextDouble() * 6D, getZ() + Math.sin(angle) * r, Math.cos(angle) * 0.4D, 0.25D, Math.sin(angle) * 0.4D);
        }
    }

    /** One debris particle thrown in a uniformly random direction off a sphere. */
    private void debris(GuardianClientHooks hooks, int variant, double speed, double spread) {
        double theta = random.nextDouble() * Math.PI * 2D;
        double phi = Math.acos(1D - 2D * random.nextDouble());
        Vec3 dir = new Vec3(Math.sin(phi) * Math.cos(theta), Math.cos(phi), Math.sin(phi) * Math.sin(theta));
        hooks.spawnCrystalDebris(position().add(dir.scale(spread)), dir.scale(speed), variant);
    }

    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float damage) { return false; }
    @Override public boolean isPickable() { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 512D * 512D; }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        tickCount = input.getIntOr("age", 0);
        killCount = input.getIntOr("kill_count", 0);
        hasBurst = input.getBooleanOr("burst", false);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        output.putInt("age", tickCount);
        output.putInt("kill_count", killCount);
        output.putBoolean("burst", hasBurst);
    }
}
