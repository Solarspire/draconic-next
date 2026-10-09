package net.solarspire.draconicnext.core.fusion;

import net.solarspire.draconicnext.api.fusion.FusionController;
import net.solarspire.draconicnext.api.fusion.FusionRules;

/** Reference fusion rules (docs/next/fusion.md sections 2, 4, 5 and 8). */
public final class FusionRulesEngine implements FusionRules {
    private static final int[] REACH = {6, 9, 12, 16};
    private static final int MIN_FORWARD = 2;
    /** {@code 4,000 * 6^tier} FE/t. */
    private static final long[] INTAKE = {4_000, 24_000, 144_000, 864_000};
    /** Fusing time at zero headroom, by recipe tier. */
    private static final int[] FUSING_BASE = {60, 90, 120, 160};
    private static final int FUSING_FLOOR = 40;

    @Override public int maxReach() { return REACH[TIERS - 1]; }
    @Override public int reach(int tier) { return REACH[checkTier(tier)]; }
    @Override public int coneHalfWidth(int forward) {
        if (forward < 0) throw new IllegalArgumentException("Forward distance must be non-negative");
        return 1 + forward / 4;
    }
    @Override public boolean inFocus(int tier, int forward, int lateralA, int lateralB) {
        if (forward < MIN_FORWARD || forward > reach(tier)) return false;
        int cone = coneHalfWidth(forward);
        return Math.abs((long) lateralA) <= cone && Math.abs((long) lateralB) <= cone;
    }
    @Override public long intakeRate(int tier) { return INTAKE[checkTier(tier)]; }
    @Override public long share(long energy, int injectors, int index) {
        if (energy < 0 || injectors < 1 || index < 0 || index >= injectors) throw new IllegalArgumentException("Invalid fusion share request");
        return energy / injectors + (index < energy % injectors ? 1 : 0);
    }
    @Override public int fusingTicks(int recipeTier, int injectorTier) {
        checkTier(recipeTier);
        checkTier(injectorTier);
        if (injectorTier < recipeTier) throw new IllegalArgumentException("Injectors below the recipe tier cannot fuse");
        int headroom = injectorTier - recipeTier;
        return Math.max(FUSING_FLOOR, FUSING_BASE[recipeTier] * (5 - headroom) / 5);
    }
    @Override public int comparator(FusionController.Phase phase, double progress, boolean outputWaiting, boolean canStart) {
        double p = Double.isNaN(progress) ? 0 : Math.clamp(progress, 0, 1);
        return switch (phase) {
            case CHARGING -> 2 + (int) Math.floor(6 * p);
            case FUSING -> 9 + (int) Math.floor(5 * p);
            case READY -> 14;
            case IDLE -> outputWaiting ? 15 : canStart ? 1 : 0;
        };
    }
    private static int checkTier(int tier) {
        if (tier < 0 || tier >= TIERS) throw new IllegalArgumentException("Unknown fusion tier " + tier);
        return tier;
    }
}
