package net.solarspire.draconicnext.common.world.scar;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.slf4j.Logger;

/**
 * The blast scars of one dimension, saved with that dimension ({@code data/draconicnext/blast_scars.dat}).
 * Loading never fails: an unreadable scar header turns the scar into an expired one (its readable cells still revert to
 * their originals), unreadable sections are dropped (their cells fall back to the generator's biome when the chunk loads,
 * see {@link BlastScars}), and a newer schema expires every scar.
 */
public final class BlastScarData extends SavedData {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final int SCHEMA = 1;
    /** Hard cap on biome cells tracked per dimension (about 6 MB of originals at worst). */
    public static final long MAX_TRACKED_CELLS = 1L << 22;
    /** Hard cap on scars per dimension; the oldest is expired early when a new one would exceed it. */
    public static final int MAX_SCARS = 64;
    public static final Codec<BlastScarData> CODEC = CompoundTag.CODEC.xmap(BlastScarData::read, BlastScarData::write);
    /* Vanilla requires a non-null fixer type; command storage fixers never touch this payload. */
    static final SavedDataType<BlastScarData> TYPE = new SavedDataType<>(DraconicNext.id("blast_scars"), BlastScarData::new, CODEC,
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    private final List<BlastScar> scars = new ArrayList<>();
    private int nextId = 1;

    public BlastScarData() {}

    public static BlastScarData get(ServerLevel level) { return level.getDataStorage().computeIfAbsent(TYPE); }
    /** Replaces the dimension's scars (verification: simulates a reload from saved data). */
    public static void replace(ServerLevel level, BlastScarData data) { level.getDataStorage().set(TYPE, data); data.setDirty(); }

    public List<BlastScar> scars() { return Collections.unmodifiableList(scars); }
    public boolean isEmpty() { return scars.isEmpty(); }
    public long trackedCells() {
        long total = 0;
        for (BlastScar scar : scars) total += scar.cells();
        return total;
    }
    BlastScar add(int x, int y, int z, int radius, int bottomY, long created, long fireTicks, long totalTicks) {
        var scar = new BlastScar(nextId++, x, y, z, radius, bottomY, created, fireTicks, totalTicks);
        scars.add(scar);
        setDirty();
        return scar;
    }
    void remove(BlastScar scar) { if (scars.remove(scar)) setDirty(); }

    // region Persistence
    /** Reads saved scars; never throws (see the class comment). */
    public static BlastScarData read(CompoundTag tag) {
        var data = new BlastScarData();
        int schema = tag.getIntOr("schema", SCHEMA);
        data.nextId = Math.max(1, tag.getIntOr("next_id", 1));
        for (Tag entry : tag.getListOrEmpty("scars")) {
            if (!(entry instanceof CompoundTag scarTag)) continue;
            BlastScar scar = readScar(scarTag, data.nextId);
            if (scar == null) continue;
            if (schema > SCHEMA) scar.expire();
            data.nextId = Math.max(data.nextId, scar.id + 1);
            data.scars.add(scar);
        }
        if (schema > SCHEMA) LOGGER.warn("Blast scar data has a newer schema ({} > {}); reverting every scar", schema, SCHEMA);
        return data;
    }
    private static BlastScar readScar(CompoundTag tag, int fallbackId) {
        BlastScar scar;
        try {
            int radius = tag.getInt("radius").orElseThrow();
            long created = tag.getLong("created").orElseThrow();
            scar = new BlastScar(tag.getIntOr("id", fallbackId), tag.getInt("x").orElseThrow(), tag.getInt("y").orElseThrow(), tag.getInt("z").orElseThrow(),
                    radius, tag.getInt("bottom_y").orElseThrow(), created, tag.getLongOr("fire_ticks", 0), tag.getLongOr("total_ticks", 0));
            scar.setCursor(tag.getIntOr("cursor", Integer.MAX_VALUE));
        } catch (RuntimeException corrupt) {
            // Without a usable header the scar cannot keep going; whatever cells survive revert to their originals.
            LOGGER.warn("Blast scar {} has a corrupt header; reverting it", tag.getIntOr("id", fallbackId));
            scar = new BlastScar(tag.getIntOr("id", fallbackId), 0, 0, 0, 1, Integer.MAX_VALUE, 0, 0, 0);
            scar.setCursor(Integer.MAX_VALUE);
        }
        List<String> biomes = new ArrayList<>();
        for (Tag biome : tag.getListOrEmpty("biomes")) biomes.add(biome instanceof StringTag(String value) ? value : "");
        int dropped = 0;
        for (Tag chunkEntry : tag.getListOrEmpty("chunks")) {
            if (!(chunkEntry instanceof CompoundTag chunkTag) || chunkTag.getLong("pos").isEmpty()) { dropped++; continue; }
            long chunk = chunkTag.getLongOr("pos", 0);
            for (Tag sectionEntry : chunkTag.getListOrEmpty("sections")) {
                try {
                    CompoundTag sectionTag = (CompoundTag) sectionEntry;
                    int[] indices = sectionTag.getIntArray("palette").orElseThrow();
                    List<String> palette = new ArrayList<>(indices.length);
                    for (int index : indices) palette.add(biomes.get(index));
                    byte[] cells = sectionTag.getByteArray("cells").orElse(null);
                    scar.putSection(chunk, sectionTag.getInt("y").orElseThrow(), ScarSection.unpack(palette, cells));
                } catch (RuntimeException corrupt) {
                    dropped++;
                }
            }
        }
        if (dropped > 0) LOGGER.warn("Blast scar {}: dropped {} unreadable entries; those cells fall back to the generated biome", scar.id, dropped);
        return scar;
    }
    public CompoundTag write() {
        var tag = new CompoundTag();
        tag.putInt("schema", SCHEMA);
        tag.putInt("next_id", nextId);
        var list = new ListTag();
        for (BlastScar scar : scars) list.add(writeScar(scar));
        tag.put("scars", list);
        return tag;
    }
    private static CompoundTag writeScar(BlastScar scar) {
        var tag = new CompoundTag();
        tag.putInt("id", scar.id);
        tag.putInt("x", scar.x); tag.putInt("y", scar.y); tag.putInt("z", scar.z);
        tag.putInt("radius", scar.radius); tag.putInt("bottom_y", scar.bottomY);
        tag.putLong("created", scar.created()); tag.putLong("fire_ticks", scar.fireTicks()); tag.putLong("total_ticks", scar.totalTicks());
        tag.putInt("cursor", scar.cursor());
        Map<String, Integer> biomeIndex = new HashMap<>();
        var biomes = new ListTag();
        var chunks = new ListTag();
        for (long chunk : scar.trackedChunks()) {
            var sections = new ListTag();
            for (var entry : scar.sections(chunk).int2ObjectEntrySet()) {
                ScarSection section = entry.getValue();
                if (section.isEmpty()) continue;
                List<String> palette = section.packedPalette();
                int[] indices = new int[palette.size()];
                for (int i = 0; i < indices.length; i++) {
                    indices[i] = biomeIndex.computeIfAbsent(palette.get(i), id -> { biomes.add(StringTag.valueOf(id)); return biomeIndex.size(); });
                }
                var sectionTag = new CompoundTag();
                sectionTag.putInt("y", entry.getIntKey());
                sectionTag.putIntArray("palette", indices);
                byte[] cells = section.packedCells();
                if (cells != null) sectionTag.putByteArray("cells", cells);
                sections.add(sectionTag);
            }
            if (sections.isEmpty()) continue;
            var chunkTag = new CompoundTag();
            chunkTag.putLong("pos", chunk);
            chunkTag.put("sections", sections);
            chunks.add(chunkTag);
        }
        tag.put("biomes", biomes);
        tag.put("chunks", chunks);
        return tag;
    }
    // endregion
}
