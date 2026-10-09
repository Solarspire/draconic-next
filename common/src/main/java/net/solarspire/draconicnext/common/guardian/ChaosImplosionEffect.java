package net.solarspire.draconicnext.common.guardian;

import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * The island implosion's wind-up, carried to clients (docs/next/guardian.md section 1.9) with the original mod's
 * timing. The world family's {@code ChaosIslandImplosion} owns the collapse and starts it at {@link #BOOM_TICK}; this
 * unsaved entity only plays the effect: shock spheres thrown outward in the first second, energy tracers streaming into
 * the crystal and a growing screen shake, spheres closing back in, then the final boom (drawn by
 * {@code ChaosImplosionRenderer}).
 */
public final class ChaosImplosionEffect extends Entity {
    /** The boom; must match the wind-up of {@code world/ChaosIslandImplosion}. */
    public static final int BOOM_TICK = 700;
    /** How long the boom's nested spheres keep growing and fading. */
    public static final int BOOM_LIFE = 1000;
    /** Outward spheres are thrown from five-tick origins over this window. */
    public static final int EXPAND_UNTIL = 30;
    /** Contracting spheres are thrown over this window, after which the tracers start. */
    public static final int CONTRACT_FROM = 100, CONTRACT_UNTIL = 130;
    /** Tracers stream in over this window. */
    public static final int TRACERS_FROM = CONTRACT_FROM, TRACERS_UNTIL = 600;
    /** The shake runs over this window, every other tick, reaching full strength after {@link #SHAKE_RAMP} ticks. */
    public static final int SHAKE_FROM = CONTRACT_UNTIL, SHAKE_UNTIL = TRACERS_UNTIL, SHAKE_RAMP = 100;
    private static final double SHAKE_RANGE = 200D;

    public ChaosImplosionEffect(EntityType<? extends ChaosImplosionEffect> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            int age = tickCount;
            if (age > SHAKE_FROM && age < SHAKE_UNTIL && age % 2 == 0) shake(age);
            if (age >= TRACERS_FROM && age < TRACERS_UNTIL) GuardianClientHooks.get().spawnImplosionTracers(this);
        } else if (tickCount > BOOM_TICK + BOOM_LIFE) {
            discard();
        }
    }

    /** Jolts the local player (within a 200 block box) a little sideways and twists the view, growing to full over five seconds. */
    private void shake(int age) {
        Player player = GuardianClientHooks.get().localPlayer();
        if (player == null) return;
        if (Math.abs(player.getX() - getX()) > SHAKE_RANGE || Math.abs(player.getY() - getY()) > SHAKE_RANGE || Math.abs(player.getZ() - getZ()) > SHAKE_RANGE) return;
        double intensity = Math.min(1D, (age - SHAKE_FROM) / (double) SHAKE_RAMP);
        double x = (random.nextDouble() - 0.5D) * 2D * intensity;
        double z = (random.nextDouble() - 0.5D) * 2D * intensity;
        player.move(MoverType.SELF, new Vec3(x * 0.2D, 0, z * 0.2D));
        player.setYRot(player.getYRot() - (float) (x * 2D));
        player.setXRot(Math.max(-90F, Math.min(90F, player.getXRot() - (float) (z * 2D))));
    }

    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float damage) { return false; }
    @Override public boolean isPickable() { return false; }
    @Override public boolean shouldBeSaved() { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return true; }
    @Override protected void readAdditionalSaveData(ValueInput input) {}
    @Override protected void addAdditionalSaveData(ValueOutput output) {}
}
