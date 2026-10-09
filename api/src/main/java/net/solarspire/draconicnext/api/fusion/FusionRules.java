package net.solarspire.draconicnext.api.fusion;

/** Stateless fusion rules: placement, charging, timing and comparator output (docs/next/fusion.md). */
public interface FusionRules {
    /** Injector tiers: 0 basic, 1 wyvern, 2 draconic, 3 chaotic. */
    int TIERS = 4;
    int MAX_INGREDIENTS = 64;

    /** Largest forward distance any injector tier can reach; bounds the core's injector search. */
    int maxReach();
    /** Maximum forward distance (blocks) from an injector of {@code tier} to the core. */
    int reach(int tier);
    /** Largest allowed offset on each lateral axis at {@code forward} blocks. */
    int coneHalfWidth(int forward);
    /** Whether a core at the given forward and lateral offsets is inside the focus of an injector of {@code tier}. */
    boolean inFocus(int tier, int forward, int lateralA, int lateralB);
    /** Energy an injector of {@code tier} accepts per tick from all sources together. */
    long intakeRate(int tier);
    /** Share of {@code energy} held by injector {@code index} of {@code injectors}; shares sum to {@code energy}. */
    long share(long energy, int injectors, int index);
    /** Fusing duration in ticks for a recipe tier and the lowest participating injector tier. */
    int fusingTicks(int recipeTier, int injectorTier);
    /**
     * Comparator signal. An active craft reports its phase band; otherwise 15 with output waiting, 1 when a craft could
     * start, else 0.
     */
    int comparator(FusionController.Phase phase, double progress, boolean outputWaiting, boolean canStart);
}
