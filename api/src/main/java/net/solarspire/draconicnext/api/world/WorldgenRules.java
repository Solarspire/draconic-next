package net.solarspire.draconicnext.api.world;

import java.util.List;
import java.util.Optional;

/**
 * Shape and placement math for Draconic Next world generation: chaos islands, ender comets, guardian obelisks and the
 * island collapse. Implementations are pure and deterministic: every result is a function of the arguments (world
 * seed and coordinates), never of call order, so chunks may generate in any order and on any thread.
 * See {@code docs/next/chaos-worldgen.md}.
 */
public interface WorldgenRules {
    /** A chaos island location: crystal column and the grid cell it belongs to. */
    record IslandSite(int x, int z, int cellX, int cellZ) {}

    /** Horizontal offset from an island centre that the island must keep clear for another system (guardian crystals). */
    record Reserved(int dx, int dz) {}

    /** Block classes of an island; the Minecraft adapter maps them to block states. */
    enum IslandMaterial {
        AIR, /** Hollow interior filled with chaos atmosphere. */ CAVITY,
        SURFACE, SCORCH, CRUST, STONE, STRATA, SCAR, SCAR_GLOW, FISSURE_GLOW,
        ARENA_FLOOR, ARENA_RISER, ARENA_INLAY, HEART_PLINTH,
        GEODE_SHELL, GEODE_LINING, GEODE_ORE,
        SPIRE, SPIRE_CORE, SOCKET, SOCKET_CORE,
        DEBRIS, DEBRIS_CORE, DEBRIS_ORE;

        public boolean solid() { return this != AIR && this != CAVITY; }
    }

    /** A placed landmark, relative to the island centre ({@code dy} relative to the crystal). */
    record Landmark(Kind kind, int dx, int dy, int dz, int radius, int height) {
        public enum Kind { SPIRE, SOCKET, DEBRIS }
    }

    /** One chaos island, relative to its crystal at (0, 0, 0). Immutable and thread safe. */
    interface IslandShape {
        long seed();
        /** Nominal radius in blocks ({@code chaosIslandSize}). */
        int radius();
        /** Radius of the terraced arena around the crystal. */
        int arenaRadius();
        /** No generated block lies further than this horizontally from the centre. */
        int reach();
        /** Vanilla End terrain is removed in columns for which this is true. */
        boolean clearsVanilla(int dx, int dz);
        /** Lowest and highest relative Y any island block can occupy. */
        int minDy();
        int maxDy();
        /**
         * Fills {@code out[i]} with the material at {@code dy = minDy() + i}; {@code out.length} must be
         * {@code maxDy() - minDy() + 1}. Returns false (and fills AIR) when the column holds nothing.
         */
        boolean column(int dx, int dz, IslandMaterial[] out);
        /** Highest solid relative Y of the column, or {@link Integer#MIN_VALUE} when empty. */
        int surface(int dx, int dz);
        List<Landmark> landmarks();
        /** Vertical centre and radius of the heart geode. */
        int heartDy();
        int heartRadius();
    }

    /** Comet path: a quadratic curve from head through control to tail, plus its radii. */
    record CometPlan(long seed, int headX, int headY, int headZ, int controlX, int controlY, int controlZ,
            int tailX, int tailY, int tailZ, int nucleusRadius, int tailRadius) {}

    enum CometMaterial {
        AIR, HEAT_SHIELD, CRUST, CORE, ORE, TAIL, TAIL_GLINT;

        public boolean solid() { return this != AIR; }
    }

    /** A comet in absolute block coordinates. Immutable and thread safe. */
    interface CometShape {
        int minX(); int minY(); int minZ();
        int maxX(); int maxY(); int maxZ();
        CometMaterial material(int x, int y, int z);
    }

    /**
     * {@code CAGE_*} only appear on caged obelisks: bar walls and a solid roof plate ({@code CAGE_ROOF}; bars are upright
     * panes and cannot seal a ceiling) the player must break through to reach the crystal.
     */
    enum ObeliskMaterial { BODY, SEAM, COLLAR, FANG, FANG_TIP, CAGE_BARS, CAGE_POST, CAGE_ROOF, CAGE_CAP }

    /** One obelisk block relative to the guardian crystal seat. */
    record ObeliskBlock(int dx, int dy, int dz, ObeliskMaterial material) {}

    /**
     * Column order and spans of an island collapse. Columns are ordered from the outside in; spans are relative Y
     * ranges (inclusive) to erase.
     */
    interface ImplosionSchedule {
        int columns();
        int dx(int index);
        int dz(int index);
        int low(int index);
        int high(int index);
        /** Distance of the collapse front when the column at {@code index} is erased. Non-increasing. */
        double front(int index);
        /**
         * First index after {@code from} whose cumulative span from {@code from} would exceed {@code blockBudget};
         * always advances by at least one column while columns remain.
         */
        int advance(int from, int blockBudget);
    }

    /** Crystal height for a configured offset. */
    int chaosIslandY(int yOffset);

    /**
     * The island whose zone is nearest to the block column, or empty near the world origin. Cell size is
     * {@code separation}; island radius {@code size} limits jitter so neighbouring islands never overlap.
     */
    Optional<IslandSite> nearestChaosIsland(long worldSeed, int blockX, int blockZ, int separation, int size);

    /** Upper bound of {@link IslandShape#reach()} for an island of the given radius; cheap. */
    int chaosIslandReach(int size);

    /** Shape of the island centred at the given column. {@code reserved} columns are kept free of spires. */
    IslandShape chaosIsland(long worldSeed, int centerX, int centerZ, int size, List<Reserved> reserved);

    /** Whether a comet may start in the chunk whose minimum corner is given. */
    boolean cometAllowed(long worldSeed, int chunkMinX, int chunkMinZ, int separation, int size);

    /**
     * Plans a comet whose path midpoint lies at the given position, heading toward the nearest island site (or a
     * seed-chosen direction when there is none).
     */
    CometPlan planComet(long cometSeed, int centerX, int centerY, int centerZ, Optional<IslandSite> target);

    CometShape comet(CometPlan plan);

    /**
     * Fight-time obelisk beneath a guardian crystal seat at (0, 0, 0). About two thirds of all seeds are caged (a sealed bar
     * enclosure around the crystal), the rest get open fangs; see {@link #obeliskCaged(long)}.
     */
    List<ObeliskBlock> guardianObelisk(long seed);
    /** Whether {@link #guardianObelisk(long)} builds a cage for this seed. */
    boolean obeliskCaged(long seed);

    /** Collapse plan for an island. */
    ImplosionSchedule planImplosion(IslandShape island);
}
