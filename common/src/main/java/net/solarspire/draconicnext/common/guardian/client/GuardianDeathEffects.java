package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

import static net.solarspire.draconicnext.api.guardian.GuardianTimeline.*;

/**
 * Camera shake and soundtrack muffle for the guardian's death (docs/next/guardian.md section 1.8), as in the original
 * mod: a light tremor through the spiral that steps up when the death beam takes hold and again at the suspension,
 * builds hard through the buildup, all but stops for the collapse and then kicks on the shockwave, dying away within a
 * second. The music is all but cut for the collapse and comes back muted, fading out with the aftermath. The shake is
 * view only, applied per frame through {@code GuardianCameraShakeMixin} (vanilla's camera has no roll, so the original's
 * roll is left out); if that hook is absent it falls back to nudging the player's view by the per-tick change of the
 * same bounded oscillation, so it never drifts.
 */
public final class GuardianDeathEffects {
    private static final double RANGE = 1024D;
    /** Shake fades to nothing at this distance from the guardian. */
    private static final double FALLOFF = 256D;
    /** The shockwave's kick dies away over this many ticks. */
    private static final int KICK_TICKS = 18;
    private static float lastYaw, lastPitch;
    /** Client tick at which the camera hook last ran; the fallback only runs while the hook is absent. */
    private static int lastHookTick = Integer.MIN_VALUE;
    /** The dying guardian found by the last client tick (searched once per tick, read every frame). */
    private static @Nullable DraconicGuardian dying;

    private GuardianDeathEffects() {}

    /** Camera hook: yaw and pitch offsets for this frame, or null when no guardian is dying nearby. */
    public static float @Nullable [] cameraShake(float partialTicks) {
        lastHookTick = GuardianClient.clientTicks();
        Minecraft mc = Minecraft.getInstance();
        Entity viewer = mc.getCameraEntity();
        DraconicGuardian guardian = dying;
        if (viewer == null || mc.level == null || guardian == null || guardian.isRemoved() || guardian.level() != viewer.level()) return null;
        return offsets(guardian, guardian.getDeathTicks() + partialTicks, viewer);
    }

    private static float[] offsets(DraconicGuardian guardian, float ticks, Entity viewer) {
        float intensity = intensity(ticks) * (float) Math.max(0D, 1D - Math.sqrt(viewer.distanceToSqr(guardian)) / FALLOFF);
        float seed = guardian.getId() * 0.37F;
        float yaw = (float) Math.sin(ticks * 1.73F + seed) * intensity;
        float pitch = (float) Math.cos(ticks * 1.31F + seed * 2F) * intensity * 0.8F;
        return new float[]{yaw, pitch};
    }

    /** Degrees of shake at a death tick. */
    static float intensity(float ticks) {
        return switch (stageAt(ticks)) {
            case SPIRAL -> 0.08F;
            case REACTION, SUSPENSION -> 0.14F;
            case DISINTEGRATION -> 0.22F;
            case BUILDUP -> 0.22F + 0.75F * progress(ticks, DISINTEGRATION_END, BUILDUP_END);
            case COLLAPSE -> 0.025F;
            case AFTERMATH -> 1.35F * (1F - progress(ticks, SHOCKWAVE_TICK, SHOCKWAVE_TICK + KICK_TICKS));
        };
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (mc.level == null || player == null) dying = null;
        if (mc.level == null || player == null || mc.isPaused()) {
            reset(player);
            GuardianMusic.setExternalVolume(1F);
            return;
        }
        DraconicGuardian guardian = dying = findDyingGuardian(player);
        if (guardian == null) {
            reset(player);
            GuardianMusic.setExternalVolume(1F);
            return;
        }
        int ticks = guardian.getDeathTicks();
        switch (stageAt(ticks)) {
            case COLLAPSE -> GuardianMusic.setExternalVolume(0.025F);
            case AFTERMATH -> GuardianMusic.setExternalVolume(0.65F * (1F - progress(ticks, SHOCKWAVE_TICK, END_TICK)));
            default -> GuardianMusic.setExternalVolume(1F);
        }

        // Fallback only: the camera hook applies the shake per frame without touching the player's rotation.
        if (GuardianClient.clientTicks() - lastHookTick < 40) {
            reset(player);
            return;
        }
        float[] shake = offsets(guardian, ticks, player);
        player.setYRot(player.getYRot() + shake[0] - lastYaw);
        player.setXRot(Math.max(-90F, Math.min(90F, player.getXRot() + shake[1] - lastPitch)));
        lastYaw = shake[0];
        lastPitch = shake[1];
    }

    private static void reset(@Nullable LocalPlayer player) {
        if (player != null && (lastYaw != 0 || lastPitch != 0)) {
            player.setYRot(player.getYRot() - lastYaw);
            player.setXRot(Math.max(-90F, Math.min(90F, player.getXRot() - lastPitch)));
        }
        lastYaw = lastPitch = 0;
    }

    /** The nearest guardian with death ticks within range. */
    private static @Nullable DraconicGuardian findDyingGuardian(Entity viewer) {
        DraconicGuardian nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
            if (!(entity instanceof DraconicGuardian guardian) || guardian.getDeathTicks() <= 0) continue;
            double distance = viewer.distanceToSqr(guardian);
            if (distance < nearestDistance && distance <= RANGE * RANGE) {
                nearest = guardian;
                nearestDistance = distance;
            }
        }
        return nearest;
    }
}
