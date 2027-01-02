package net.solarspire.draconicnext.common.reactor.client;

import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.GuiMesh;
import net.solarspire.draconicnext.common.client.shader.ShaderSettings;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/**
 * Reactor detonation flash over the whole HUD. It swells for {@link #RISE_TICKS} ticks (smoothstep) through the
 * {@code explosion_overlay} lens flare shader centred on the reactor, holds for {@link #HOLD_TICKS}, then decays as a
 * white wash that loses {@link #DECAY} of its strength every tick. Peak strength falls off with distance from the
 * reactor, never below {@link #MIN_PEAK}. Without shaders the whole flash is the white wash. With Hide Lightning Flashes
 * or the client switch {@code reactorFlashes} off ({@link ReactorCollapse#gentle}) it rises over a second to at most
 * {@link #GENTLE_PEAK}.
 */
public final class ReactorFlash {
    static final int RISE_TICKS = 12, HOLD_TICKS = 6;
    static final int GENTLE_RISE_TICKS = 20;
    static final double DECAY = 0.045, MIN_PEAK = 0.4, FALLOFF_BLOCKS = 700, GENTLE_PEAK = 0.3;
    private static @Nullable BlockPos position;
    private static int age, rise = RISE_TICKS;
    private static double peak, strength, previous;

    private ReactorFlash() {}

    static void trigger(BlockPos pos) {
        position = pos;
        age = 0;
        strength = previous = 0;
        var player = Minecraft.getInstance().player;
        double distance = player == null ? 0 : Math.sqrt(player.distanceToSqr(Vec3.atCenterOf(pos)));
        peak = Math.max(MIN_PEAK, 1 - distance / FALLOFF_BLOCKS);
        boolean gentle = ReactorCollapse.gentle();
        rise = gentle ? GENTLE_RISE_TICKS : RISE_TICKS;
        if (gentle) peak = Math.min(peak, GENTLE_PEAK);
    }

    /** Once per client tick. */
    static void tick() {
        if (position == null || Minecraft.getInstance().isPaused()) return;
        if (Minecraft.getInstance().level == null) {
            position = null;
            return;
        }
        age++;
        previous = strength;
        if (age <= rise) {
            double t = age / (double) rise;
            strength = peak * t * t * (3 - 2 * t);
        } else if (age > rise + HOLD_TICKS) {
            strength *= 1 - DECAY;
            if (strength < 0.01) position = null;
        }
    }

    private static boolean decaying() { return age > rise + HOLD_TICKS; }

    /** Drawn after the rest of the HUD. */
    public static void render(GuiGraphicsExtractor graphics) {
        BlockPos pos = position;
        if (pos == null) return;
        float partialTick = DEShaders.partialTick();
        float current = (float) Mth.lerp(partialTick, previous, strength);
        int width = graphics.guiWidth(), height = graphics.guiHeight();
        if (!ShaderSettings.useScreenShaders() || decaying()) {
            int a = (int) (Math.clamp(current, 0, 1) * 255F);
            if (a > 0) graphics.fill(0, 0, width, height, a << 24 | 0xFFFFFF);
            return;
        }
        // Screen position of the reactor (0-1, origin bottom left), or -1 when it is behind the camera.
        Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
        Vec3 relative = Vec3.atCenterOf(pos).subtract(camera.position());
        Vector4f clip = camera.getViewRotationProjectionMatrix(new Matrix4f())
                .transform(new Vector4f((float) relative.x, (float) relative.y, (float) relative.z, 1F));
        boolean behind = clip.w <= 0;
        float screenX = behind ? -1 : (clip.x / clip.w + 1F) / 2F, screenY = behind ? -1 : (clip.y / clip.w + 1F) / 2F;
        // Texture coordinates carry the screen fraction with the origin at the bottom left.
        GuiMesh.builder().params(screenX, screenY, Math.min(1F, current))
                .vertex(0, 0, 0, 1, -1).vertex(0, height, 0, 0, -1).vertex(width, height, 1, 0, -1).vertex(width, 0, 1, 1, -1)
                .submit(graphics, DEShaders.EXPLOSION_OVERLAY_GUI, TextureSetup.noTexture());
    }
}
