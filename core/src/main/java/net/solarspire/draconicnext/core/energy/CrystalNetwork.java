package net.solarspire.draconicnext.core.energy;

import net.solarspire.draconicnext.api.crystal.CrystalController;

/** Tier tables and link rules of the crystal network (docs/next/energy-network.md section 2). */
public final class CrystalNetwork {
    private CrystalNetwork() {}

    public static final long[] CAPACITY = {5_000_000L, 30_000_000L, 180_000_000L, 1_000_000_000L};
    public static final long[] LINK_RATE = {50_000L, 400_000L, 3_000_000L, 24_000_000L};
    public static final int[] LINK_RANGE = {32, 64, 128, 256};
    public static final int[] RELAY_LINKS = {6, 10, 16, 24};
    public static final int[] DIRECT_LINKS = {1, 2, 3, 4};
    public static final int[] WIRELESS_LINKS = {2, 4, 6, 8};
    public static final int[] WIRELESS_RECEIVERS = {16, 32, 64, 128};
    public static final int[] RECEIVER_REACH = {128, 128, 128, 256};
    /** Absolute limit for any link, including saved ones. */
    public static final int MAX_RANGE = CrystalController.MAX_LINK_RANGE;
    /** Pressure head per role. */
    public static final double SOURCE_HEAD = 0.25, SINK_HEAD = -0.25;

    static int checkedTier(int tier) {
        if (tier < 0 || tier > 3) throw new IllegalArgumentException("Invalid crystal tier");
        return tier;
    }
    static double head(CrystalController.Role role) {
        return switch (role) { case SOURCE -> SOURCE_HEAD; case SINK -> SINK_HEAD; case RELAY -> 0; };
    }

    /**
     * Toggles a reciprocal link. Unlinks a linked pair; otherwise links when both ends accept the link and the
     * distance is within the larger range of the two ends. Never leaves a one-sided link behind.
     */
    public static boolean toggleLink(CrystalController first, CrystalController second) {
        if (first == null || second == null || first == second || first.position().equals(second.position())) return false;
        boolean forward = first.links().contains(second.position()), backward = second.links().contains(first.position());
        if (forward || backward) {
            first.removeLink(second.position());
            second.removeLink(first.position());
            return true;
        }
        int range = Math.max(first.linkRange(), second.linkRange());
        if (!first.position().within(second.position(), range)) return false;
        if (!first.canLink(second.position()) || !second.canLink(first.position())) return false;
        if (!first.addLink(second.position())) return false;
        if (!second.addLink(first.position())) {
            first.removeLink(second.position());
            return false;
        }
        return true;
    }
}
