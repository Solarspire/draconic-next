package net.solarspire.draconicnext.api.energy;

import net.solarspire.draconicnext.api.crystal.GridPosition;
import java.util.List;

/** Energy storage core rules (docs/next/energy-core.md): tiers, shells, stabilizers, forming, bandwidth and signals. */
public interface EnergyCoreController {
    enum Material { DRACONIUM, REDSTONE, AWAKENED }
    enum Phase { IDLE, FORMING, ONLINE }
    enum Axis { X, Y, Z }
    record Requirement(GridPosition offset, Material material) {}
    /**
     * Stabilizer arrangement for a tier: count, whether each must be a formed large stabilizer (a 3x3 ring) instead of
     * a single block, and the placement window along an axis.
     */
    record StabilizerRule(int count, boolean large, int minDistance, int maxDistance) {}
    /** A located stabilizer: offset from the core and the axis toward it. */
    record StabilizerAnchor(GridPosition offset, Axis axis) {}
    /**
     * What a core sees at a stabilizer position: nothing usable (empty, or claimed by another core), a single
     * stabilizer block, a hidden member of a formed ring, or the centre of a formed large stabilizer whose ring lies
     * across the named axis.
     */
    enum StabilizerKind {
        NONE, SINGLE, MEMBER, LARGE_X, LARGE_Y, LARGE_Z;
        public static StabilizerKind large(Axis ringAxis) {
            return switch (ringAxis) { case X -> LARGE_X; case Y -> LARGE_Y; case Z -> LARGE_Z; };
        }
    }
    /** Read-only world view relative to the core: the stabilizer, free for this core, at the offset. */
    @FunctionalInterface interface StabilizerProbe { StabilizerKind stabilizer(GridPosition offset); }
    /** Result of a core tick. */
    enum Event { NONE, FORMED }

    int MAX_TIER = 8;
    /** Ticks spent in {@link Phase#FORMING}. */
    int FORMING_TICKS = 40;

    int tier();
    Phase phase();
    /** True when online. */
    default boolean active() { return phase() == Phase.ONLINE; }
    /** 0..1 progress of the forming phase (1 when online). */
    double formingProgress();
    /** The core store; inserts and extracts are limited by the per-tick bandwidth. */
    EnergyStore energy();
    /** Per-tick bandwidth in each direction. */
    long bandwidth();
    /** Shell blocks for the selected tier, inside out (ascending distance, then height). */
    List<Requirement> structure();
    /** Largest coordinate of the shell (0 for tier 1). */
    int extent();
    /** Euclidean radius of the outermost shell block (0 for tier 1). */
    double shellRadius();
    /** Maximum pylon distance from the core centre. */
    int pylonReach();
    StabilizerRule stabilizerRule();
    /** Finds a valid stabilizer arrangement for the selected tier, or an empty list. */
    List<StabilizerAnchor> locateStabilizers(StabilizerProbe probe);
    /** Offsets of the 3x3 ring around a stabilizer centre, across the axis (excluding the centre). */
    static List<GridPosition> ring(GridPosition centre, Axis axis) {
        var ring = new java.util.ArrayList<GridPosition>(8);
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) if (a != 0 || b != 0) ring.add(switch (axis) {
            case X -> new GridPosition(centre.x(), centre.y() + a, centre.z() + b);
            case Y -> new GridPosition(centre.x() + a, centre.y(), centre.z() + b);
            case Z -> new GridPosition(centre.x() + a, centre.y() + b, centre.z());
        });
        return ring;
    }
    /**
     * Axes (X, Y, Z order) across which {@code centre} and its whole 3x3 ring are free stabilizer blocks: the
     * orientations in which a large stabilizer can form around it.
     */
    static List<Axis> completeRings(GridPosition centre, java.util.function.Predicate<GridPosition> free) {
        if (!free.test(centre)) return List.of();
        var axes = new java.util.ArrayList<Axis>(3);
        for (Axis axis : Axis.values()) if (ring(centre, axis).stream().allMatch(free)) axes.add(axis);
        return List.copyOf(axes);
    }
    /** Refuses changes while not idle, and capacity reductions that would discard charge. */
    boolean selectTier(int tier);
    /** Starts forming from idle when the structure and stabilizers were found valid. */
    boolean activate(boolean structureValid);
    /** Refills the bandwidth and advances forming; a failed check during forming returns the core to idle. */
    Event tick(boolean structureValid);
    void deactivate();
    /** Comparator signal: 0 empty, 15 full, otherwise {@code 1 + floor(14 * fill)}. */
    int signal();
    EnergyCoreState snapshot();
    void restore(EnergyCoreState state);
}
