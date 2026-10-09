package net.solarspire.draconicnext.api.guardian;

/**
 * The guardian's scripted death (docs/next/guardian.md section 1.8), timed like the original mod's death sequence. All
 * times are death ticks; each stage runs from the previous stage's end to its own end.
 */
public final class GuardianTimeline {
    public enum Stage { SPIRAL, REACTION, SUSPENSION, DISINTEGRATION, BUILDUP, COLLAPSE, AFTERMATH }

    /** Failing flight: the guardian spirals in toward the Chaos Crystal. */
    public static final int SPIRAL_END = 80;
    /** The crystal's death beam seizes it and reels it into a tight orbit; the island cracks open. */
    public static final int REACTION_END = 120;
    /** Dragged onto the death point and held there. The death beam and the cratering stop at this tick. */
    public static final int SUSPENSION_END = 160;
    /** The body comes apart: parts drop out of the model and fragments are shed while the core swells. */
    public static final int DISINTEGRATION_END = 220;
    /** The remains shake themselves apart; the scripted movement stops at this tick. */
    public static final int BUILDUP_END = 250;
    /** The body collapses into the core until the shockwave goes off at this tick. */
    public static final int SHOCKWAVE_TICK = 256;
    /** The fight ends: experience, the dragon heart, kill accounting and clean-up. */
    public static final int END_TICK = 296;

    /** Shockwave reach (knockback only). */
    public static final double SHOCKWAVE_RADIUS = 72D;
    /** Height of the guardian's core above its position. */
    public static final double CORE_HEIGHT = 3D;

    /** The bowl the crystal tears out of the island while it reels the guardian in. */
    public static final int CRATER_RADIUS = 26;
    /** Air cleared above the crater floor. */
    public static final int CRATER_HEIGHT = 18;
    /** Depth below the crystal at the centre of the bowl. */
    public static final int CRATER_DEPTH = 6;
    /** A crater blast (explosion and boom) goes off every this many ticks while the island cracks open. */
    public static final int CRATER_BLAST_INTERVAL = 8;

    /** Experience dropped in one go when the sequence completes. */
    public static final int DEATH_EXPERIENCE = 24000;

    /** Death point height above the arena origin (normal death). */
    public static final double DEATH_ANCHOR_HEIGHT = 25D;
    /** Death point height when the crystal rises to meet the guardian (Devourer hand-off). */
    public static final double DEVOURER_ANCHOR_HEIGHT = 65D;
    /** Length of the crystal's rise during the Devourer hand-off, in transform ticks. */
    public static final int DEVOURER_TRANSFORM_DURATION = 240;

    private GuardianTimeline() {}

    public static Stage stageAt(float ticks) {
        if (ticks < SPIRAL_END) return Stage.SPIRAL;
        if (ticks < REACTION_END) return Stage.REACTION;
        if (ticks < SUSPENSION_END) return Stage.SUSPENSION;
        if (ticks < DISINTEGRATION_END) return Stage.DISINTEGRATION;
        if (ticks < BUILDUP_END) return Stage.BUILDUP;
        if (ticks < SHOCKWAVE_TICK) return Stage.COLLAPSE;
        return Stage.AFTERMATH;
    }

    /** Whether the crystal's death beam connects it to the guardian at this tick. */
    public static boolean deathBeamAt(float ticks) {
        return ticks >= SPIRAL_END && ticks < SUSPENSION_END;
    }

    /** Whether the crystal is tearing the crater open at this (whole) tick. */
    public static boolean crateringAt(int ticks) {
        return ticks > SPIRAL_END && ticks <= SUSPENSION_END;
    }

    /** Crater radius already torn open by this tick: grows linearly from the reaction to the end of the suspension. */
    public static double craterReach(int ticks) {
        return CRATER_RADIUS * Math.max(0D, Math.min(1D, (ticks - SPIRAL_END) / (double) (SUSPENSION_END - SPIRAL_END)));
    }

    /** Depth carved below the crystal at a horizontal distance from it: a bowl, deepest at the centre. */
    public static int craterDepth(double distance) {
        return (int) (CRATER_DEPTH * (1D - distance / CRATER_RADIUS));
    }

    /** Experience to drop on this death tick: all of it at the end, nothing before. */
    public static int experienceAt(int ticks) {
        return ticks == END_TICK ? DEATH_EXPERIENCE : 0;
    }

    /**
     * Devourer transform ticks (0..{@link #DEVOURER_TRANSFORM_DURATION}) at a death tick: the rise starts with the
     * reaction and is spread over everything up to the end of the buildup, so it lands on the guardian as the body gives
     * out. Zero before the reaction, at least one from it on.
     */
    public static int devourerTransformAt(int ticks) {
        if (ticks < SPIRAL_END) return 0;
        float rise = progress(ticks, SPIRAL_END, BUILDUP_END);
        return Math.max(1, (int) (rise * DEVOURER_TRANSFORM_DURATION));
    }

    /** Whether the kill with this (1 based) number hands over to the Devourer of Gods: 3, 5, 7, 9 and every kill from 10. */
    public static boolean shouldSummonDevourer(int guardiansKilled) {
        return guardiansKilled >= 10 || (guardiansKilled >= 3 && guardiansKilled % 2 == 1);
    }

    /** The first three hand-offs get the escalating taunt. */
    public static boolean earlyHandOff(int guardiansKilled) {
        return guardiansKilled >= 3 && guardiansKilled <= 7;
    }

    public static float progress(float ticks, int start, int end) {
        float value = (ticks - start) / (float) (end - start);
        return value < 0 ? 0 : value > 1 ? 1 : value;
    }

    /** Smoothstep. */
    public static float smooth(float value) {
        return value * value * (3F - 2F * value);
    }

    /** Ease-out: fast start, gentle stop. */
    public static float easeOut(float value, float power) {
        return 1F - (float) Math.pow(1F - Math.max(0F, Math.min(1F, value)), power);
    }
}
