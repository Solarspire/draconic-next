package net.solarspire.draconicnext.common.reactor.client;

import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import org.joml.Vector4f;

/**
 * Sky and fog colours under a reactor collapse (docs/next/explosion.md, "Stellar collapse"), applied to vanilla's own sky
 * pipeline by {@code ReactorSkyMixin} (the extracted {@link SkyRenderState}) and {@code ReactorFogMixin} (the fog colour,
 * which is also the clear colour behind the sky and the colour distant terrain fades into). Works without shaders: the sky
 * and fog lean toward the core's light, the glitch jolts shift their hue, stars and the sunrise glow fade, and the
 * detonation washes both white before the afterglow fades.
 */
public final class ReactorCollapseSky {
    private ReactorCollapseSky() {}

    /** {@code SkyRenderer.extractRenderState} tail. */
    public static void sky(SkyRenderState state, float partialTick) {
        var sky = ReactorCollapse.sky(partialTick);
        if (sky == null) return;
        int colour = state.skyColor;
        float[] rgb = shift(ARGB.redFloat(colour), ARGB.greenFloat(colour), ARGB.blueFloat(colour), sky, 1);
        state.skyColor = ARGB.colorFromFloat(ARGB.alphaFloat(colour), rgb[0], rgb[1], rgb[2]);
        state.starBrightness *= 1 - sky.starDim();
        int sunrise = state.sunriseAndSunsetColor;
        float keep = 1 - Math.max(sky.tint(), sky.flash());
        state.sunriseAndSunsetColor = ARGB.color(Math.round(ARGB.alpha(sunrise) * Mth.clamp(keep, 0, 1)), sunrise & 0xFFFFFF);
    }

    /** {@code FogRenderer.setupFog} return: the fog follows the sky a little more softly. */
    public static void fog(FogData fog, float partialTick) {
        var sky = ReactorCollapse.sky(partialTick);
        if (sky == null) return;
        Vector4f colour = fog.color;
        float[] rgb = shift(colour.x, colour.y, colour.z, sky, 0.8F);
        colour.set(rgb[0], rgb[1], rgb[2], colour.w);
    }

    /**
     * The collapse colour shift: lean toward the core light (glitch jolts swing the hue toward magenta or cyan and lift the
     * brightness), then toward the afterglow, then toward white with the flash.
     */
    static float[] shift(float r, float g, float b, ReactorCollapse.Sky sky, float scale) {
        float tint = sky.tint() * scale;
        float lr = sky.r(), lg = sky.g(), lb = sky.b();
        float jolt = sky.flicker() * scale;
        if (jolt > 0) {
            // Alternate jolts lean magenta and cyan.
            boolean magenta = ((int) (sky.flicker() * 997)) % 2 == 0;
            lr = Mth.lerp(jolt * 0.6F, lr, magenta ? 1.0F : 0.35F);
            lg = Mth.lerp(jolt * 0.6F, lg, magenta ? 0.3F : 1.0F);
            lb = Mth.lerp(jolt * 0.6F, lb, 1.0F);
            tint = Math.min(1, tint + jolt * 0.35F);
        }
        // The core's light brightens a dark sky more than it tints a bright one.
        float light = 0.55F + 0.45F * tint;
        r = Mth.lerp(tint, r, lr * light);
        g = Mth.lerp(tint, g, lg * light);
        b = Mth.lerp(tint, b, lb * light);
        float flash = sky.flash() * scale;
        r = Mth.lerp(flash, r, 1);
        g = Mth.lerp(flash, g, 1);
        b = Mth.lerp(flash, b, 1);
        return new float[]{Mth.clamp(r, 0, 1), Mth.clamp(g, 0, 1), Mth.clamp(b, 0, 1)};
    }
}
