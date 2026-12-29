package net.solarspire.draconicnext.common.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.solarspire.draconicnext.common.DraconicNext;
import java.util.BitSet;
import java.util.List;
import java.util.stream.LongStream;

/** Chunks of one dimension that ore retro generation is finished with, as one bit per chunk grouped by 32x32 region. */
final class OreRetroGenData extends SavedData {
    private record Region(long key, LongStream done, LongStream spilled) {
        static final Codec<Region> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("region").forGetter(Region::key),
                Codec.LONG_STREAM.fieldOf("done").forGetter(Region::done),
                Codec.LONG_STREAM.fieldOf("spilled").forGetter(Region::spilled)
        ).apply(instance, Region::new));
    }
    private static final Codec<OreRetroGenData> CODEC = Region.CODEC.listOf().fieldOf("regions").codec().xmap(OreRetroGenData::new, OreRetroGenData::regions);
    static final SavedDataType<OreRetroGenData> TYPE = new SavedDataType<>(DraconicNext.id("ore_retrogen"), OreRetroGenData::new, CODEC,
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final Long2ObjectOpenHashMap<BitSet> done = new Long2ObjectOpenHashMap<>(), spilled = new Long2ObjectOpenHashMap<>();

    OreRetroGenData() {}
    private OreRetroGenData(List<Region> regions) {
        for (Region region : regions) {
            done.put(region.key, BitSet.valueOf(region.done.toArray()));
            spilled.put(region.key, BitSet.valueOf(region.spilled.toArray()));
        }
    }
    private List<Region> regions() {
        var keys = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(done.keySet());
        keys.addAll(spilled.keySet());
        return keys.longStream().mapToObj(key -> new Region(key, words(done, key), words(spilled, key))).toList();
    }
    private static LongStream words(Long2ObjectOpenHashMap<BitSet> bits, long key) {
        BitSet set = bits.get(key);
        return set == null ? LongStream.empty() : LongStream.of(set.toLongArray());
    }
    private static long region(ChunkPos pos) { return ChunkPos.pack(pos.x() >> 5, pos.z() >> 5); }
    private static int bit(ChunkPos pos) { return (pos.x() & 31) | (pos.z() & 31) << 5; }
    private static boolean get(Long2ObjectOpenHashMap<BitSet> bits, ChunkPos pos) {
        BitSet set = bits.get(region(pos));
        return set != null && set.get(bit(pos));
    }
    private void set(Long2ObjectOpenHashMap<BitSet> bits, ChunkPos pos) {
        bits.computeIfAbsent(region(pos), key -> new BitSet(1024)).set(bit(pos));
        setDirty();
    }
    boolean isDone(ChunkPos pos) { return get(done, pos); }
    void setDone(ChunkPos pos) { set(done, pos); }
    /** Ore in this unfinished chunk came from a vein of a finished neighbour, so it does not count as its own. */
    boolean isSpilled(ChunkPos pos) { return get(spilled, pos); }
    void setSpilled(ChunkPos pos) { set(spilled, pos); }
}
