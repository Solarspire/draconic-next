package net.solarspire.draconicnext.api.reactor;

/**
 * Incremental plan for the large reactor detonation (see {@code docs/next/explosion.md}). The plan only reads the world
 * through {@link BlockProbe}; adapters drive {@link #plan(int)} during the fuse, then {@link #apply(double, int, Sink)}
 * as the shock front expands, writing the emitted {@link Effect}s to the world. All coordinates are absolute block
 * coordinates; nothing is emitted farther than {@link #radius()} from the origin or outside the probe's height range.
 */
public interface ExplosionPlan {
    /** Material class of a block. */
    enum Kind { AIR, SOLID, LOOSE, LIQUID, IMMUNE }

    /** World change requested for one position. */
    enum Effect {
        /** Destroy the block (no drops). */
        CLEAR,
        /** Replace with a static lava source. */
        MOLTEN,
        /** Replace with a magma block. */
        MAGMA,
        /** Replace with obsidian (glassed rock). */
        VITRIFY,
        /** Replace with a scorched variant of the block, or burn it away. */
        SCORCH,
        /** Place rim debris into this air position. */
        EJECTA,
        /** Wake a liquid or falling block at the crater edge so it settles into the crater. */
        SETTLE
    }

    /** Read-only world access. Must never load terrain: unloaded positions report {@link Kind#AIR}. */
    interface BlockProbe {
        Kind kind(int x, int y, int z);
        /** Blast resistance of the block; only queried for solid and loose blocks. */
        double resistance(int x, int y, int z);
        /** Lowest valid block y (inclusive). */
        int minY();
        /** Highest valid block y (inclusive). */
        int maxY();
    }

    /** Receives effects in application order. */
    @FunctionalInterface interface Sink { void accept(int x, int y, int z, Effect effect); }

    /** Blast parameters: origin block, requested radius (clamped by the implementation) and deterministic seed. */
    record Spec(int x, int y, int z, int radius, long seed) {
        public Spec { if (radius < 0) throw new IllegalArgumentException("Explosion radius must not be negative"); }
    }

    /** What the blast does to an entity at a point. */
    record Impact(double exposure, float damage, double push, int burnTicks) {
        public static final Impact NONE = new Impact(0, 0, 0, 0);
    }

    /** Budget units charged per emitted effect; probe reads and lattice cells cost one unit each. */
    int WRITE_COST = 4;
    /** Largest overshoot of a single {@link #plan} or {@link #apply} call beyond its budget (one cell or block visit). */
    int MAX_STEP_OVERSHOOT = 160;

    /** Surveys terrain for at most about {@code budget} probe reads. Returns {@link #planned()}. */
    boolean plan(int budget);
    boolean planned();
    /** Effective radius after clamping. */
    int radius();
    /**
     * Emits effects for terrain within {@code front} blocks of the origin, spending at most about {@code budget} units.
     * Requires {@link #planned()}. Returns the units spent.
     */
    int apply(double front, int budget, Sink sink);
    boolean applied();
    /** Blast impact at a point (entity centre), including local cover between the point and the origin. */
    Impact impact(double x, double y, double z);
}
