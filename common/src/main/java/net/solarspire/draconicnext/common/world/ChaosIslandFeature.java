package net.solarspire.draconicnext.common.world;

import net.solarspire.draconicnext.api.world.WorldgenRules;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.config.DEConfig;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Draconic Next chaos island feature (docs/next/chaos-worldgen.md). Placed once per End chunk; each call writes only
 * inside its own chunk, evaluating the core island model for that chunk's columns. The shape depends only on the
 * world seed and island site, so chunks may generate in any order.
 */
public final class ChaosIslandFeature extends Feature<NoneFeatureConfiguration> {
    /** Registered by the guardian family; placed only when present. */
    public static final Identifier CHAOS_CRYSTAL = DraconicNext.id("chaos_crystal");
    private static final int FLAGS = Block.UPDATE_CLIENTS;

    public ChaosIslandFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    @Override public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        DEConfig.World config = DraconicNext.config().world();
        if (!config.worldGenEnabled() || !config.generateChaosIslands()) return false;
        WorldGenLevel level = context.level();
        if (!Level.END.equals(level.getLevel().dimension())) return false;
        BlockPos origin = context.origin();
        int chunkX = origin.getX() >> 4, chunkZ = origin.getZ() >> 4;
        Optional<WorldgenRules.IslandSite> site = DraconicNext.core().worldgenRules().nearestChaosIsland(level.getSeed(),
                chunkX * 16 + 8, chunkZ * 16 + 8, config.chaosIslandSeparation(), config.chaosIslandSize());
        return site.isPresent() && generateChunk(level, chunkX, chunkZ, site.get());
    }

    /** Guardian crystal columns the island keeps free of spires and marks with obelisk sockets. */
    static List<WorldgenRules.Reserved> reservedColumns() {
        List<WorldgenRules.Reserved> reserved = new ArrayList<>();
        for (var offset : DraconicNext.core().guardianRules().crystalOffsets()) reserved.add(new WorldgenRules.Reserved(offset.x(), offset.z()));
        return reserved;
    }

    private record ShapeKey(long seed, int x, int z, int size) {}
    /** A few recently used immutable shapes; worldgen threads build the same island for hundreds of chunks. */
    private static final java.util.LinkedHashMap<ShapeKey, WorldgenRules.IslandShape> SHAPES = new java.util.LinkedHashMap<>(8, 0.75F, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<ShapeKey, WorldgenRules.IslandShape> eldest) { return size() > 4; }
    };

    /** The island shape for a crystal column in this world under the current configuration. */
    static WorldgenRules.IslandShape shape(long worldSeed, int centerX, int centerZ) {
        int size = DraconicNext.config().world().chaosIslandSize();
        ShapeKey key = new ShapeKey(worldSeed, centerX, centerZ, size);
        synchronized (SHAPES) {
            WorldgenRules.IslandShape cached = SHAPES.get(key);
            if (cached != null) return cached;
        }
        WorldgenRules.IslandShape shape = DraconicNext.core().worldgenRules().chaosIsland(worldSeed, centerX, centerZ, size, reservedColumns());
        synchronized (SHAPES) { SHAPES.put(key, shape); }
        return shape;
    }

    /** Generates this chunk's share of the island at {@code site}. */
    public static boolean generateChunk(WorldGenLevel level, int chunkX, int chunkZ, WorldgenRules.IslandSite site) {
        DEConfig.World config = DraconicNext.config().world();
        WorldgenRules rules = DraconicNext.core().worldgenRules();
        int minX = chunkX * 16, minZ = chunkZ * 16;
        // Nearest point of the chunk to the island centre.
        long nx = Math.max(minX, Math.min(site.x(), minX + 15)) - (long) site.x();
        long nz = Math.max(minZ, Math.min(site.z(), minZ + 15)) - (long) site.z();
        long reach = rules.chaosIslandReach(config.chaosIslandSize());
        if (nx * nx + nz * nz > reach * reach) return false;
        WorldgenRules.IslandShape shape = shape(level.getSeed(), site.x(), site.z());
        BlockPos origin = new BlockPos(site.x(), rules.chaosIslandY(config.chaosIslandYOffset()), site.z());

        if (!config.chaosIslandVoidMode()) {
            clearChunk(level, minX, minZ, origin, shape);
            buildChunk(level, minX, minZ, origin, shape, config);
        }
        if (origin.getX() >= minX && origin.getX() < minX + 16 && origin.getZ() >= minZ && origin.getZ() < minZ + 16) {
            generateStructures(level, origin);
        }
        return true;
    }

    /** Removes vanilla End terrain inside the island's (ragged-edged) void zone so the island floats free. */
    private static void clearChunk(WorldGenLevel level, int minX, int minZ, BlockPos origin, WorldgenRules.IslandShape shape) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockState air = Blocks.AIR.defaultBlockState();
        int fromY = level.getMinY(), toY = level.getMaxY();
        for (int x = minX; x < minX + 16; x++) {
            for (int z = minZ; z < minZ + 16; z++) {
                if (!shape.clearsVanilla(x - origin.getX(), z - origin.getZ())) continue;
                for (int y = fromY; y <= toY; y++) {
                    pos.set(x, y, z);
                    BlockState state = level.getBlockState(pos);
                    if (state.is(Blocks.END_STONE) || state.is(Blocks.CHORUS_PLANT) || state.is(Blocks.CHORUS_FLOWER)) level.setBlock(pos, air, FLAGS);
                }
            }
        }
    }

    private static void buildChunk(WorldGenLevel level, int minX, int minZ, BlockPos origin, WorldgenRules.IslandShape shape, DEConfig.World config) {
        BlockState[] palette = palette(config);
        WorldgenRules.IslandMaterial[] column = new WorldgenRules.IslandMaterial[shape.maxDy() - shape.minDy() + 1];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int minY = level.getMinY(), maxY = level.getMaxY();
        for (int x = minX; x < minX + 16; x++) {
            for (int z = minZ; z < minZ + 16; z++) {
                if (!shape.column(x - origin.getX(), z - origin.getZ(), column)) continue;
                for (int i = 0; i < column.length; i++) {
                    WorldgenRules.IslandMaterial material = column[i];
                    if (material == WorldgenRules.IslandMaterial.AIR) continue;
                    int y = origin.getY() + shape.minDy() + i;
                    if (y < minY || y > maxY) continue;
                    BlockState state = palette[material.ordinal()];
                    if (state != null) level.setBlock(pos.set(x, y, z), state, FLAGS);
                }
            }
        }
    }

    /** Block states for each island material; null leaves the position untouched. */
    private static BlockState[] palette(DEConfig.World config) {
        BlockState endStone = Blocks.END_STONE.defaultBlockState();
        BlockState obsidian = Blocks.OBSIDIAN.defaultBlockState();
        BlockState crying = Blocks.CRYING_OBSIDIAN.defaultBlockState();
        BlockState bricks = Blocks.END_STONE_BRICKS.defaultBlockState();
        BlockState infused = block("infused_obsidian", Blocks.OBSIDIAN);
        BlockState ore = config.disableOreSpawnEnd() ? obsidian : block("end_draconium_ore", Blocks.OBSIDIAN);
        Block atmos = atmos();
        BlockState[] palette = new BlockState[WorldgenRules.IslandMaterial.values().length];
        for (WorldgenRules.IslandMaterial material : WorldgenRules.IslandMaterial.values()) {
            palette[material.ordinal()] = switch (material) {
                case AIR -> null;
                case CAVITY -> atmos != null ? atmos.defaultBlockState() : Blocks.AIR.defaultBlockState();
                case SURFACE, CRUST, STONE, DEBRIS -> endStone;
                case SCORCH, STRATA, SCAR, ARENA_RISER, GEODE_SHELL, SPIRE, DEBRIS_CORE -> obsidian;
                case SCAR_GLOW, FISSURE_GLOW, ARENA_INLAY, GEODE_LINING, SPIRE_CORE -> crying;
                case ARENA_FLOOR, SOCKET -> bricks;
                case HEART_PLINTH, SOCKET_CORE -> infused;
                case GEODE_ORE, DEBRIS_ORE -> ore;
            };
        }
        return palette;
    }

    /** Places the chaos crystal and arms the guardian fight. Runs only for the island's own chunk. */
    private static void generateStructures(WorldGenLevel level, BlockPos center) {
        if (BuiltInRegistries.BLOCK.containsKey(CHAOS_CRYSTAL)) {
            level.setBlock(center, BuiltInRegistries.BLOCK.getValue(CHAOS_CRYSTAL).defaultBlockState(), FLAGS);
        }
        // The fight manager starts waiting for a player and spawns the guardian itself; hand off to the server thread.
        ServerLevel server = level.getLevel();
        BlockPos fixed = center.immutable();
        server.getServer().execute(() -> ChaosIslandHooks.islandGenerated(server, fixed));
    }

    /**
     * Fight-time obelisk: a visual-only lightning flash, a star-section obsidian column hanging beneath the crystal
     * seat and either four fangs leaning over it or a sealed iron-bar cage (core {@code guardianObelisk}).
     *
     * @param crystalPos the position the guardian crystal will sit on (the top of the obelisk).
     */
    public static void generateGuardianObelisk(ServerLevel level, BlockPos crystalPos, RandomSource rand) {
        LightningBolt lightning = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.EVENT);
        if (lightning != null) {
            lightning.setVisualOnly(true);
            lightning.snapTo(crystalPos.getX() + 0.5 + rand.nextInt(3) - 1, crystalPos.getY() + 1, crystalPos.getZ() + 0.5 + rand.nextInt(3) - 1);
            level.addFreshEntity(lightning);
        }
        if (DraconicNext.config().world().chaosIslandVoidMode()) return;

        BlockState obsidian = Blocks.OBSIDIAN.defaultBlockState();
        BlockState crying = Blocks.CRYING_OBSIDIAN.defaultBlockState();
        BlockState infused = block("infused_obsidian", Blocks.OBSIDIAN);
        long seed = level.getSeed() ^ crystalPos.asLong();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        var plan = DraconicNext.core().worldgenRules().guardianObelisk(seed);
        for (WorldgenRules.ObeliskBlock block : plan) {
            BlockState state = switch (block.material()) {
                case BODY, FANG -> obsidian;
                case SEAM, FANG_TIP -> crying;
                case COLLAR, CAGE_CAP -> infused;
                case CAGE_POST -> obsidian;
                case CAGE_BARS -> Blocks.IRON_BARS.defaultBlockState();
                // A closed iron trapdoor lies flat on the wall tops; it only opens with redstone.
                case CAGE_ROOF -> Blocks.IRON_TRAPDOOR.defaultBlockState();
            };
            pos.set(crystalPos.getX() + block.dx(), crystalPos.getY() + block.dy(), crystalPos.getZ() + block.dz());
            if (level.isInWorldBounds(pos)) level.setBlock(pos, state, Block.UPDATE_ALL);
        }
        // Default states carry no connections, and a bar only links to neighbours placed after it: recompute every
        // cage bar against the finished structure so the walls are sealed.
        for (WorldgenRules.ObeliskBlock block : plan) {
            if (block.material() != WorldgenRules.ObeliskMaterial.CAGE_BARS) continue;
            pos.set(crystalPos.getX() + block.dx(), crystalPos.getY() + block.dy(), crystalPos.getZ() + block.dz());
            if (!level.isInWorldBounds(pos)) continue;
            BlockState current = level.getBlockState(pos);
            BlockState connected = Block.updateFromNeighbourShapes(current, level, pos);
            if (connected != current) level.setBlock(pos, connected, Block.UPDATE_CLIENTS);
        }
    }

    static Block atmos() {
        var block = DraconicNext.content().blocks.get("chaos_shard_atmos");
        return block == null ? null : block.get();
    }

    static BlockState block(String name, Block fallback) {
        var block = DraconicNext.content().blocks.get(name);
        if (block != null) return block.get().defaultBlockState();
        return fallback == null ? null : fallback.defaultBlockState();
    }
}
