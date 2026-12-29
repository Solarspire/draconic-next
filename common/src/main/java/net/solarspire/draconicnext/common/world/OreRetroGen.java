package net.solarspire.draconicnext.common.world;

import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.DraconiumOreBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Adds draconium ore to chunks generated before the mod was installed ({@code enableRetroGen}). A loaded chunk waits
 * until all its neighbours are loaded, because veins reach into them, and then runs the ordinary ore features once.
 * Chunks that already hold their own draconium are recorded as finished and never touched.
 */
public final class OreRetroGen {
    private static final int CHUNKS_PER_TICK = 4, WAITING_CHECKED_PER_TICK = 64;
    private static final List<String> FEATURES = List.of("draconium_overworld", "draconium_nether", "draconium_end");
    private static final Map<ServerLevel, LongLinkedOpenHashSet> WAITING = new WeakHashMap<>();
    private OreRetroGen() {}

    private static boolean enabled(ServerLevel level) {
        var world = DraconicNext.config().world();
        return world.worldGenEnabled() && world.oreGen().enableRetroGen() && world.oreGen().allows(level.dimension().identifier());
    }
    public static void onChunkLoaded(ServerLevel level, LevelChunk chunk) {
        if (!enabled(level)) return;
        long key = chunk.getPos().pack();
        if (level.getServer().isSameThread()) queue(level, key);
        else level.getServer().execute(() -> queue(level, key));
    }
    private static void queue(ServerLevel level, long key) { WAITING.computeIfAbsent(level, ignored -> new LongLinkedOpenHashSet()).add(key); }

    public static void tick(ServerLevel level) {
        LongLinkedOpenHashSet waiting = WAITING.get(level);
        if (waiting == null) return;
        int generated = 0;
        for (int checked = Math.min(WAITING_CHECKED_PER_TICK, waiting.size()); checked > 0 && generated < CHUNKS_PER_TICK; checked--) {
            long key = waiting.removeFirstLong();
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
            if (chunk == null) continue; // unloaded again: it comes back with its next load
            Result result = process(level, chunk);
            if (result == Result.WAIT) waiting.add(key);
            else if (result == Result.GENERATED) generated++;
        }
        if (waiting.isEmpty()) WAITING.remove(level);
    }

    public enum Result { WAIT, SKIPPED, GENERATED }
    /** Handles one chunk now, whatever the setting; public for the world checks. */
    public static Result process(ServerLevel level, LevelChunk chunk) {
        OreRetroGenData data = level.getDataStorage().computeIfAbsent(OreRetroGenData.TYPE);
        ChunkPos pos = chunk.getPos();
        if (data.isDone(pos)) return Result.SKIPPED;
        if (hasOre(chunk) && !data.isSpilled(pos)) { data.setDone(pos); return Result.SKIPPED; }
        List<LevelChunk> neighbours = new ArrayList<>(8);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            if (x == 0 && z == 0) continue;
            LevelChunk neighbour = level.getChunkSource().getChunkNow(pos.x() + x, pos.z() + z);
            if (neighbour == null) return Result.WAIT;
            neighbours.add(neighbour);
        }
        // Vein placement reads a height map that finished chunks no longer keep.
        var wanted = java.util.EnumSet.of(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG);
        net.minecraft.world.level.levelgen.Heightmap.primeHeightmaps(chunk, wanted);
        for (LevelChunk neighbour : neighbours) net.minecraft.world.level.levelgen.Heightmap.primeHeightmaps(neighbour, wanted);
        List<LevelChunk> clean = neighbours.stream().filter(neighbour -> !hasOre(neighbour)).toList();
        BlockPos origin = new BlockPos(pos.getMinBlockX(), level.getMinY(), pos.getMinBlockZ());
        var random = new WorldgenRandom(new XoroshiroRandomSource(level.getSeed()));
        long seed = random.setDecorationSeed(level.getSeed(), origin.getX(), origin.getZ());
        var features = level.registryAccess().lookupOrThrow(Registries.PLACED_FEATURE);
        var placer = new net.minecraft.world.level.levelgen.placement.FeaturePlacer(level, level.getChunkSource().getGenerator());
        for (int i = 0; i < FEATURES.size(); i++) {
            // Each feature only passes its biome filter in the dimension it belongs to.
            random.setFeatureSeed(seed, i, 0);
            placer.placeWithBiomeCheck(features.getOrThrow(ResourceKey.create(Registries.PLACED_FEATURE, DraconicNext.id(FEATURES.get(i)))).value(), random, origin);
        }
        data.setDone(pos);
        publish(level, chunk);
        for (LevelChunk neighbour : neighbours) {
            if (!publish(level, neighbour) || !clean.contains(neighbour) || data.isDone(neighbour.getPos())) continue;
            data.setSpilled(neighbour.getPos());
        }
        return Result.GENERATED;
    }
    private static boolean ore(BlockState state) { return state.getBlock() instanceof DraconiumOreBlock; }
    private static boolean hasOre(LevelChunk chunk) {
        for (LevelChunkSection section : chunk.getSections()) if (holdsOre(section)) return true;
        return false;
    }
    /** Palettes keep entries of blocks that are gone, so a palette hit is confirmed block by block. */
    private static boolean holdsOre(LevelChunkSection section) {
        if (section.hasOnlyAir() || !section.maybeHas(OreRetroGen::ore)) return false;
        for (int i = 0; i < 4096; i++) if (ore(section.getBlockState(i & 15, i >> 8, i >> 4 & 15))) return true;
        return false;
    }
    /** Ore features write straight into the sections: marks the chunk for saving and sends its ore to watching players. */
    private static boolean publish(ServerLevel level, LevelChunk chunk) {
        boolean found = false;
        for (int index = 0; index < chunk.getSectionsCount(); index++) {
            LevelChunkSection section = chunk.getSection(index);
            if (section.hasOnlyAir() || !section.maybeHas(OreRetroGen::ore)) continue;
            int minY = net.minecraft.core.SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(index));
            for (int i = 0; i < 4096; i++) {
                if (!ore(section.getBlockState(i & 15, i >> 8, i >> 4 & 15))) continue;
                found = true;
                level.getChunkSource().blockChanged(new BlockPos(chunk.getPos().getMinBlockX() + (i & 15), minY + (i >> 8), chunk.getPos().getMinBlockZ() + (i >> 4 & 15)));
            }
        }
        if (found) chunk.markUnsaved();
        return found;
    }
}
