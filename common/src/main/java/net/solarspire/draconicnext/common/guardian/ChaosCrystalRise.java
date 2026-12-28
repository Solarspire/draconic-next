package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.api.guardian.GuardianTimeline;
import net.minecraft.util.Mth;

/**
 * The chaos crystal's climb during the Devourer hand-off (docs/next/guardian.md section 1.8), shared by the renderer
 * that draws it and the dying phase that bores the arena open ahead of it, so the hole and the crystal never drift
 * apart. Progress is the rise transform over {@link GuardianTimeline#DEVOURER_TRANSFORM_DURATION} (0..1). The crystal
 * first fights its socket, then tears loose and climbs, picking up speed, to the guardian's death point.
 */
public final class ChaosCrystalRise {
    /** Share of the transform the crystal spends anchored, straining to break free. */
    public static final float LIFTOFF = 0.18F;
    /** Past this point the crystal is not drawn: it is gone by the time the guardian collapses. */
    public static final float RENDER_CUTOFF = 0.97F;
    /** Fade immediately before {@link #RENDER_CUTOFF}, so the crystal does not pop out of existence. */
    public static final float FADE_OUT = 0.04F;
    /** Climb from the plinth: the Devourer death point plus the few blocks up to the guardian's body. */
    public static final double RISE_HEIGHT = GuardianTimeline.DEVOURER_ANCHOR_HEIGHT + 5D;
    /** Radius of the shaft the crystal punches through the island on its way out. */
    public static final int BORE_RADIUS = 3;
    /** How deep the crystal sinks into its socket while winding up to tear loose. */
    private static final double WIND_UP_DIP = 0.35D;
    /** Exponent of the climb: slightly better than linear, so it visibly accelerates without hanging at the start. */
    private static final double CLIMB_CURVE = 1.6D;

    private ChaosCrystalRise() {}

    /** 0 while the crystal still fights its socket, 1 when it is drawn for the last time. */
    public static float ascentAt(float transform) {
        return Math.clamp((transform - LIFTOFF) / (RENDER_CUTOFF - LIFTOFF), 0F, 1F);
    }

    /** Height above the plinth. Before liftoff it dips into the socket and back, a wind-up before it tears loose. */
    public static double riseAt(float transform) {
        if (transform <= 0F) return 0D;
        float ascent = ascentAt(transform);
        if (ascent > 0F) return Math.pow(ascent, CLIMB_CURVE) * RISE_HEIGHT;
        return -WIND_UP_DIP * Mth.sin(Math.clamp(transform / LIFTOFF, 0F, 1F) * Mth.PI);
    }

    /** 1 at the start of the transform, 0 once the crystal breaks free: drives the tremor. */
    public static float strainAt(float transform) {
        return transform <= 0F ? 0F : 1F - Math.clamp(transform / LIFTOFF, 0F, 1F);
    }

    /** How far the crystal has come apart: 0 intact, 1 barely holding together. */
    public static float crackAt(float transform) {
        float ascent = ascentAt(transform);
        return ascent * ascent;
    }
}
