package net.solarspire.draconicnext.common.client.ui;

import net.minecraft.util.Util;

/**
 * A displayed value that glides toward its target. Each frame closes the gap exponentially with the given half-life
 * (wall clock, so it is independent of frame rate). The first sample and very small gaps snap.
 */
public final class Eased {
    private final float halfLifeMs;
    private float value;
    private long lastNanos;
    private boolean primed;

    public Eased(float halfLifeMs) { this.halfLifeMs = halfLifeMs; }
    /** Bars: quick enough to follow a sync, slow enough to read as motion. */
    public static Eased bar() { return new Eased(60F); }

    /** Advances toward {@code target} and returns the value to draw. */
    public float follow(float target) {
        long now = Util.getNanos();
        if (!primed || !Float.isFinite(value)) {
            primed = true;
            value = target;
        } else {
            float elapsedMs = (now - lastNanos) / 1_000_000F;
            float keep = (float) Math.pow(0.5, Math.max(0, elapsedMs) / halfLifeMs);
            value = target + (value - target) * keep;
            if (Math.abs(value - target) < 1e-4F) value = target;
        }
        lastNanos = now;
        return value;
    }
    public float follow(double target) { return follow((float) target); }
    public void snap(float target) { value = target; primed = true; lastNanos = Util.getNanos(); }
    public float value() { return value; }
}
