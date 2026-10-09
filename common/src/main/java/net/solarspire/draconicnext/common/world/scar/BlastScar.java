package net.solarspire.draconicnext.common.world.scar;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;

/**
 * One blast scar (docs/next/explosion.md, section 8): a vertical cylinder of biome cells around a crater, its timeline and
 * the original biome of every cell it changed, grouped by chunk and section. Chunk keys use Minecraft's packing
 * ({@code x & 0xFFFFFFFF | z << 32}). Plain Java; no world references.
 */
public final class BlastScar {
    /** Base timeline in game ticks: fire for 2 Minecraft days, the scar itself for 10. */
    public static final long BASE_FIRE_TICKS = 48_000, BASE_TOTAL_TICKS = 240_000;
    /** The longest timeline the configuration allows; saved timelines beyond it are clamped. */
    public static final long MAX_TICKS = BASE_TOTAL_TICKS * 10;
    public static final int MAX_RADIUS = 1024;

    public enum Phase { FIRE, SCARRED, EXPIRED }

    public final int id, x, y, z, radius, bottomY;
    private long created, fireTicks, totalTicks;
    /** Application progress through {@link #chunkOrder()}; the scar is complete once it reaches the end. */
    private int cursor;
    private long cells;
    private final Long2ObjectOpenHashMap<Int2ObjectOpenHashMap<ScarSection>> chunks = new Long2ObjectOpenHashMap<>();
    private long[] order;

    public BlastScar(int id, int x, int y, int z, int radius, int bottomY, long created, long fireTicks, long totalTicks) {
        if (radius < 1 || radius > MAX_RADIUS) throw new IllegalArgumentException("Scar radius " + radius);
        this.id = id;
        this.x = x;
        this.y = y;
        this.z = z;
        this.radius = radius;
        this.bottomY = bottomY;
        this.created = created;
        this.totalTicks = Math.clamp(totalTicks, 0, MAX_TICKS);
        this.fireTicks = Math.clamp(fireTicks, 0, this.totalTicks);
    }

    // region Timeline
    public long created() { return created; }
    public long fireTicks() { return fireTicks; }
    public long totalTicks() { return totalTicks; }
    public long expiresAt() { return created + totalTicks; }
    public Phase phase(long now) {
        long age = Math.max(0, now - created);
        return age >= totalTicks ? Phase.EXPIRED : age < fireTicks ? Phase.FIRE : Phase.SCARRED;
    }
    /** Ticks until the next phase change (0 once expired). */
    public long remaining(long now) {
        long age = Math.max(0, now - created);
        return age < fireTicks ? fireTicks - age : Math.max(0, totalTicks - age);
    }
    /**
     * A creation time in the future (saved data moved to another world, or a clock reset) would stretch the scar; it is
     * rebased onto {@code now}. Returns true if anything changed.
     */
    public boolean normalize(long now) {
        if (created <= now) return false;
        created = now;
        return true;
    }
    /** Ends the scar now (admin clear, too many scars, unreadable data): its cells revert. */
    public void expire() {
        totalTicks = 0;
        fireTicks = 0;
    }
    // endregion

    // region Geometry
    /** True when the biome cell at quart coordinates lies in the scar (its centre within the cylinder). */
    public boolean containsCell(int quartX, int quartY, int quartZ) {
        if (quartY * 4 + 2 < bottomY) return false;
        long dx = quartX * 4L + 2 - x, dz = quartZ * 4L + 2 - z;
        return dx * dx + dz * dz <= (long) radius * radius;
    }
    /** True when the column at block coordinates lies in the scar. */
    public boolean containsColumn(double blockX, double blockZ) {
        double dx = blockX - (x + 0.5), dz = blockZ - (z + 0.5);
        return dx * dx + dz * dz <= (double) radius * radius;
    }
    /** Chunk keys whose biome cells may be in the scar, nearest first (deterministic for the scar's origin and radius). */
    public long[] chunkOrder() {
        if (order != null) return order;
        int minX = (x - radius) >> 4, maxX = (x + radius) >> 4, minZ = (z - radius) >> 4, maxZ = (z + radius) >> 4;
        List<long[]> found = new ArrayList<>();
        for (int cx = minX; cx <= maxX; cx++) {
            for (int cz = minZ; cz <= maxZ; cz++) {
                long nx = Math.clamp(x, cx * 16L, cx * 16L + 15) - x, nz = Math.clamp(z, cz * 16L, cz * 16L + 15) - z;
                long distance = nx * nx + nz * nz;
                if (distance <= (long) radius * radius) found.add(new long[]{distance, chunkKey(cx, cz)});
            }
        }
        found.sort((a, b) -> a[0] != b[0] ? Long.compare(a[0], b[0]) : Long.compare(a[1], b[1]));
        order = found.stream().mapToLong(entry -> entry[1]).toArray();
        return order;
    }
    public int cursor() { return cursor; }
    public void setCursor(int cursor) { this.cursor = Math.clamp(cursor, 0, chunkOrder().length); }
    public boolean applied() { return cursor >= chunkOrder().length; }
    /** Estimated biome cells of the full cylinder from {@code bottomY} to {@code topY} (exclusive). */
    public static long estimateCells(int radius, int bottomY, int topY) {
        double columns = Math.PI * (radius / 4D + 0.5) * (radius / 4D + 0.5);
        return (long) Math.ceil(columns * Math.max(0, (topY - bottomY + 3) / 4));
    }
    public static long chunkKey(int chunkX, int chunkZ) { return chunkX & 0xFFFFFFFFL | (chunkZ & 0xFFFFFFFFL) << 32; }
    // endregion

    // region Tracked cells
    public long cells() { return cells; }
    public boolean tracks(long chunk) { return chunks.containsKey(chunk); }
    public long[] trackedChunks() { return chunks.keySet().toLongArray(); }
    public int trackedChunkCount() { return chunks.size(); }
    /** Sections of a tracked chunk (live view; null when the chunk is not tracked). */
    public Int2ObjectOpenHashMap<ScarSection> sections(long chunk) { return chunks.get(chunk); }
    public String original(long chunk, int sectionY, int cell) {
        var sections = chunks.get(chunk);
        ScarSection section = sections == null ? null : sections.get(sectionY);
        return section == null ? null : section.original(cell);
    }
    /** Records a cell's original biome; a cell already tracked keeps its first original. Returns true if newly tracked. */
    public boolean track(long chunk, int sectionY, int cell, String original) {
        boolean added = chunks.computeIfAbsent(chunk, key -> new Int2ObjectOpenHashMap<>()).computeIfAbsent(sectionY, key -> new ScarSection()).track(cell, original);
        if (added) cells++;
        return added;
    }
    /** Stops tracking a cell and returns its original (null if it was not tracked). */
    public String untrack(long chunk, int sectionY, int cell) {
        var sections = chunks.get(chunk);
        ScarSection section = sections == null ? null : sections.get(sectionY);
        if (section == null) return null;
        String original = section.untrack(cell);
        if (original == null) return null;
        cells--;
        if (section.isEmpty()) {
            sections.remove(sectionY);
            if (sections.isEmpty()) chunks.remove(chunk);
        }
        return original;
    }
    /** Forgets everything recorded for a chunk. */
    public void forget(long chunk) {
        var sections = chunks.remove(chunk);
        if (sections != null) for (ScarSection section : sections.values()) cells -= section.tracked();
    }
    /** Adds a loaded section (persistence); a section already present is replaced. */
    public void putSection(long chunk, int sectionY, ScarSection section) {
        var sections = chunks.computeIfAbsent(chunk, key -> new Int2ObjectOpenHashMap<>());
        ScarSection previous = sections.put(sectionY, section);
        if (previous != null) cells -= previous.tracked();
        cells += section.tracked();
    }
    // endregion

    @Override public String toString() {
        return "BlastScar[" + id + " at " + x + "," + y + "," + z + " r=" + radius + " cells=" + cells + " chunks=" + chunks.size()
                + " created=" + created + " fire=" + fireTicks + " total=" + totalTicks + " cursor=" + cursor + "/" + chunkOrder().length + "]";
    }
}
