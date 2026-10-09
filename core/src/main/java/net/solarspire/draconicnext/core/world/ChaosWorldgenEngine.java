package net.solarspire.draconicnext.core.world;

import net.solarspire.draconicnext.api.world.WorldgenRules;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;

/**
 * Reference Draconic Next world generation rules: grid-aligned island sites, the chaos island model, island-seeking
 * comets, fight-time obelisks and the outside-in collapse. Stateless; see {@code docs/next/chaos-worldgen.md}.
 */
public final class ChaosWorldgenEngine implements WorldgenRules {
    /** Islands never generate closer than this to the world origin (main island, gateways, inner outer islands). */
    public static final int ORIGIN_EXCLUSION = 1536;
    /** Comets never start closer than this to the world origin. */
    public static final int COMET_ORIGIN_EXCLUSION = 320;
    static final int BASE_ISLAND_Y = 88;
    private static final int OBELISK_DEPTH = 26;
    private static final int CAGE_RADIUS = 2, CAGE_HEIGHT = 5;
    private static final double CAGE_CHANCE = 0.65;

    @Override public int chaosIslandY(int yOffset) { return BASE_ISLAND_Y + yOffset; }

    private static IslandSite site(long worldSeed, int cellX, int cellZ, int separation, int size) {
        // Islands sit exactly on the separation grid so players can find them by coordinates; only the shape is seeded.
        if (cellX == 0 && cellZ == 0) return null;
        long x = (long) cellX * separation;
        long z = (long) cellZ * separation;
        if (x * x + z * z < (long) ORIGIN_EXCLUSION * ORIGIN_EXCLUSION) return null;
        if (Math.abs(x) > 29_000_000L || Math.abs(z) > 29_000_000L) return null;
        return new IslandSite((int) x, (int) z, cellX, cellZ);
    }

    @Override public Optional<IslandSite> nearestChaosIsland(long worldSeed, int blockX, int blockZ, int separation, int size) {
        if (separation <= 0) throw new IllegalArgumentException("separation must be positive");
        int cellX = (int) Math.floorDiv(blockX + (long) separation / 2, separation);
        int cellZ = (int) Math.floorDiv(blockZ + (long) separation / 2, separation);
        IslandSite best = null;
        long bestDistance = Long.MAX_VALUE;
        for (int i = cellX - 1; i <= cellX + 1; i++) {
            for (int j = cellZ - 1; j <= cellZ + 1; j++) {
                IslandSite candidate = site(worldSeed, i, j, separation, size);
                if (candidate == null) continue;
                long dx = (long) candidate.x() - blockX, dz = (long) candidate.z() - blockZ;
                long distance = dx * dx + dz * dz;
                if (distance < bestDistance) { bestDistance = distance; best = candidate; }
            }
        }
        return Optional.ofNullable(best);
    }

    static long islandSeed(long worldSeed, int centerX, int centerZ) {
        return LatticeNoise.mix(LatticeNoise.hash(worldSeed, centerX, 0x15_1A_4D, centerZ));
    }

    @Override public int chaosIslandReach(int size) { return ChaosIslandModel.reachFor(size); }

    @Override public IslandShape chaosIsland(long worldSeed, int centerX, int centerZ, int size, List<Reserved> reserved) {
        return new ChaosIslandModel(islandSeed(worldSeed, centerX, centerZ), size, List.copyOf(reserved));
    }

    @Override public boolean cometAllowed(long worldSeed, int chunkMinX, int chunkMinZ, int separation, int size) {
        long cx = chunkMinX + 8L, cz = chunkMinZ + 8L;
        if (cx * cx + cz * cz < (long) COMET_ORIGIN_EXCLUSION * COMET_ORIGIN_EXCLUSION) return false;
        Optional<IslandSite> site = nearestChaosIsland(worldSeed, chunkMinX + 8, chunkMinZ + 8, separation, size);
        if (site.isEmpty()) return true;
        long dx = site.get().x() - cx, dz = site.get().z() - cz;
        long keepOut = ChaosIslandModel.reachFor(size) + 48L + 64L;
        return dx * dx + dz * dz > keepOut * keepOut;
    }

    @Override public CometPlan planComet(long cometSeed, int centerX, int centerY, int centerZ, Optional<IslandSite> target) {
        SplittableRandom random = new SplittableRandom(cometSeed);
        double angle;
        if (target.isPresent() && (target.get().x() != centerX || target.get().z() != centerZ)) {
            angle = Math.atan2(target.get().z() - centerZ, target.get().x() - centerX) + (random.nextDouble() - 0.5) * 2 * Math.toRadians(15);
        } else {
            angle = random.nextDouble() * Math.PI * 2;
        }
        int length = 34 + random.nextInt(39);
        int nucleus = 3 + random.nextInt(4);
        int tailRadius = 4 + random.nextInt(6);
        double bend = (random.nextDouble() - 0.5) * 0.4 * length;
        double lift = (random.nextDouble() - 0.5) * 0.1 * length;
        double ux = Math.cos(angle), uz = Math.sin(angle);
        double half = length / 2D;
        int headX = (int) Math.round(centerX + ux * half), headZ = (int) Math.round(centerZ + uz * half);
        int headY = (int) Math.round(centerY - 0.15 * length);
        int tailX = (int) Math.round(centerX - ux * half), tailZ = (int) Math.round(centerZ - uz * half);
        int tailY = (int) Math.round(centerY + 0.15 * length);
        int controlX = (int) Math.round(centerX - uz * bend), controlZ = (int) Math.round(centerZ + ux * bend);
        int controlY = (int) Math.round(centerY + lift);
        return new CometPlan(random.nextLong(), headX, headY, headZ, controlX, controlY, controlZ, tailX, tailY, tailZ, nucleus, tailRadius);
    }

    @Override public CometShape comet(CometPlan plan) {
        if (plan.nucleusRadius() < 1 || plan.tailRadius() < 0) throw new IllegalArgumentException("Invalid comet radii");
        return new CometModel(plan);
    }

    @Override public List<ObeliskBlock> guardianObelisk(long seed) {
        List<ObeliskBlock> blocks = new ArrayList<>();
        // Collar under and around the crystal seat.
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            blocks.add(new ObeliskBlock(x, -1, z, ObeliskMaterial.COLLAR));
            if (x != 0 || z != 0) blocks.add(new ObeliskBlock(x, 0, z, ObeliskMaterial.COLLAR));
        }
        // Star-section body tapering with depth; the lower end crumbles.
        for (int depth = 2; depth <= OBELISK_DEPTH; depth++) {
            double taper = 1 - depth / (double) (OBELISK_DEPTH + 2);
            double arm = 0.8 + 3.5 * taper;
            double halfWidth = Math.max(0.5, 1.3 * taper);
            double core = 0.5 + 1.6 * taper;
            int extent = (int) Math.ceil(arm);
            for (int x = -extent; x <= extent; x++) {
                for (int z = -extent; z <= extent; z++) {
                    boolean onArm = (Math.abs(x) <= arm && Math.abs(z) <= halfWidth) || (Math.abs(z) <= arm && Math.abs(x) <= halfWidth);
                    if (!onArm && Math.hypot(x, z) > core) continue;
                    if (depth > 18 && LatticeNoise.unit(seed, x, depth, z) < (depth - 18) / 12D) continue;
                    boolean seam = (x == 0 || z == 0) && Math.max(Math.abs(x), Math.abs(z)) >= 2;
                    blocks.add(new ObeliskBlock(x, -depth, z, seam ? ObeliskMaterial.SEAM : ObeliskMaterial.BODY));
                }
            }
        }
        if (obeliskCaged(seed)) {
            // Sealed cage: bar walls two blocks out from the seat, obsidian corner posts, a solid roof plate with a capped
            // centre and crying-obsidian finials on the corners.
            for (int dy = 1; dy <= CAGE_HEIGHT; dy++) {
                for (int x = -CAGE_RADIUS; x <= CAGE_RADIUS; x++) {
                    for (int z = -CAGE_RADIUS; z <= CAGE_RADIUS; z++) {
                        boolean edgeX = Math.abs(x) == CAGE_RADIUS, edgeZ = Math.abs(z) == CAGE_RADIUS;
                        if (dy < CAGE_HEIGHT && !edgeX && !edgeZ) continue;
                        ObeliskMaterial material = edgeX && edgeZ ? ObeliskMaterial.CAGE_POST
                                : dy < CAGE_HEIGHT ? ObeliskMaterial.CAGE_BARS
                                : x == 0 && z == 0 ? ObeliskMaterial.CAGE_CAP : ObeliskMaterial.CAGE_ROOF;
                        blocks.add(new ObeliskBlock(x, dy, z, material));
                    }
                }
            }
            for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) {
                blocks.add(new ObeliskBlock(sx * CAGE_RADIUS, CAGE_HEIGHT + 1, sz * CAGE_RADIUS, ObeliskMaterial.FANG_TIP));
            }
            // The wall ring sits on the collar plane; fill the gap between the collar and the posts.
            for (int x = -CAGE_RADIUS; x <= CAGE_RADIUS; x++) for (int z = -CAGE_RADIUS; z <= CAGE_RADIUS; z++) {
                if (Math.abs(x) == CAGE_RADIUS || Math.abs(z) == CAGE_RADIUS) blocks.add(new ObeliskBlock(x, 0, z, ObeliskMaterial.COLLAR));
            }
            return List.copyOf(blocks);
        }
        // Four fangs leaning in over the crystal from the diagonals; the top stays open.
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                for (int dy = 0; dy <= 3; dy++) {
                    double distance = 3.2 - 0.6 * dy;
                    int x = (int) Math.round(sx * distance / Math.sqrt(2)), z = (int) Math.round(sz * distance / Math.sqrt(2));
                    blocks.add(new ObeliskBlock(x, dy, z, dy == 3 ? ObeliskMaterial.FANG_TIP : ObeliskMaterial.FANG));
                }
            }
        }
        return List.copyOf(blocks);
    }

    @Override public boolean obeliskCaged(long seed) { return LatticeNoise.unit(seed, 0x0C, 0x4A, 0x6E) < CAGE_CHANCE; }

    @Override public ImplosionSchedule planImplosion(IslandShape island) { return new ImplosionPlanner(island); }
}
