package net.solarspire.draconicnext.common.block;

/**
 * Energy core colours, shared by the core's renderer, beams and sparks (and safe on a dedicated server). Mirrors
 * {@code chargeColour} in {@code energy_core.fsh}; keep the two in step.
 */
public final class EnergyCoreColour {
    private EnergyCoreColour() {}

    /** Violet when empty, rose at half, amber when full, tier 8 lifting toward white-gold above 55 %. Packed RGB. */
    public static int charge(float fill, int tier) {
        float f = Math.clamp(fill, 0, 1);
        float r, g, b;
        if (f < 0.5F) {
            float t = f * 2;
            r = lerp(0.45F, 0.95F, t); g = lerp(0.17F, 0.24F, t); b = lerp(1.0F, 0.62F, t);
        } else {
            float t = f * 2 - 1;
            r = lerp(0.95F, 1.0F, t); g = lerp(0.24F, 0.62F, t); b = lerp(0.62F, 0.16F, t);
        }
        return topBurn(r, g, b, f, tier, 0.7F);
    }

    /**
     * The core's colour at {@code fill}: the charge colour, or with a custom colour (0xRRGGBB, picked in the core screen)
     * a ramp of it, from a deep shade when empty to a bright, slightly whitened tone when full; tier 8 still burns toward
     * white-gold at the top.
     */
    public static int at(float fill, int tier, int custom) {
        if (custom < 0) return charge(fill, tier);
        float f = Math.clamp(fill, 0, 1);
        float cr = (custom >> 16 & 0xFF) / 255F, cg = (custom >> 8 & 0xFF) / 255F, cb = (custom & 0xFF) / 255F;
        return topBurn(lerp(cr * 0.55F, lerp(cr, 1, 0.2F), f), lerp(cg * 0.55F, lerp(cg, 1, 0.2F), f), lerp(cb * 0.55F, lerp(cb, 1, 0.2F), f), f, tier, 0.5F);
    }

    private static int topBurn(float r, float g, float b, float fill, int tier, float strength) {
        if (tier == 8) {
            float t = Math.clamp((fill - 0.55F) / 0.45F, 0, 1);
            t = t * t * (3 - 2 * t) * strength;
            r = lerp(r, 1.0F, t); g = lerp(g, 0.92F, t); b = lerp(b, 0.66F, t);
        }
        return Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255);
    }
    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
}
