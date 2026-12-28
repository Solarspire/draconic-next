package net.solarspire.draconicnext.common.world.scar;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;

/**
 * World adapter of reactor blast scars (docs/next/explosion.md, section 8): turns the biome cells around a crater into
 * {@code draconicnext:plasma_scar}, burns living entities inside it during the fire phase, and restores every cell's
 * original biome when the scar expires. Driven once per server level tick ({@code ServerLevelTickMixin}) and by chunk loads
 * ({@code LevelChunkPostLoadMixin}). Server thread only.
 *
 * <p>Failsafes: application, audits and reverts share a per-tick time budget and never load chunks; chunks unloaded at
 * expiry revert when they next load; a scar biome cell no live scar accounts for (lost or corrupt data, a scar dropped by
 * the cap) reverts to the biome the generator would place there; originals whose biome no longer exists fall back the
 * same way; restoring only touches cells that still hold the scar biome, so it is idempotent.
 */
public final class BlastScars {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final ResourceKey<Biome> PLASMA_SCAR = ResourceKey.create(Registries.BIOME, DraconicNext.id("plasma_scar"));
    /** Saved as an original when it is unknown; reverts to the generated biome. */
    static final String UNKNOWN_ORIGINAL = PLASMA_SCAR.identifier().toString();
    /** Blocks past the blast radius, so the biome blend lies outside the ejecta rim. */
    public static final int RIM_MARGIN = 8;
    /** A scar the cell cap would shrink below this radius is not created. */
    public static final int MIN_RADIUS = 8;
    /** Server time per level tick shared by application, audits and reverts. */
    public static final long TICK_NANOS = 3_000_000L;
    public static final int FIRE_INTERVAL = 10, SWEEP_INTERVAL = 20;
    /** Fire set on each pulse: outlasts the pulse interval, so entities keep burning while inside. */
    public static final int FIRE_PULSE_TICKS = 60;
    /** Chunks that loaded holding scar biome cells, audited on the next tick (weak keys: unloaded levels are not retained). */
    private static final Map<ServerLevel, LongOpenHashSet> LOADED = new WeakHashMap<>();
    /** Levels whose expired scars should be swept on the next tick rather than the next sweep interval. */
    private static final Set<ServerLevel> SWEEP_NOW = Collections.newSetFromMap(new WeakHashMap<>());

    private BlastScars() {}

    // region Creation
    /** Called when a large reactor explosion detonates: scars the crater area if enabled. */
    public static BlastScar blast(ServerLevel level, BlockPos origin, int blastRadius) {
        var config = BlastScarConfig.current();
        if (!config.blastScarEnabled() || blastRadius <= 0 || config.totalTicks() <= 0) return null;
        return create(level, origin, blastRadius + RIM_MARGIN, level.getGameTime(), config.fireTicks(), config.totalTicks());
    }

    /**
     * Registers a scar; its cells are written over the next ticks (nearest chunks first, loaded chunks only). The radius
     * shrinks to fit the per-dimension cell cap; returns null when nothing fits or the biome is missing.
     */
    public static BlastScar create(ServerLevel level, BlockPos origin, int radius, long now, long fireTicks, long totalTicks) {
        if (scarBiome(level) == null) {
            LOGGER.warn("Biome {} is not registered; no blast scar created", UNKNOWN_ORIGINAL);
            return null;
        }
        var data = BlastScarData.get(level);
        List<BlastScar> active = new ArrayList<>();
        for (BlastScar scar : data.scars()) if (scar.phase(now) != BlastScar.Phase.EXPIRED) active.add(scar);
        for (int i = 0; i <= active.size() - BlastScarData.MAX_SCARS; i++) {
            active.get(i).expire();
            data.setDirty();
            SWEEP_NOW.add(level);
        }
        int top = level.getMaxY() + 1;
        radius = Math.min(radius, BlastScar.MAX_RADIUS);
        // Expired scars still waiting for unloaded chunks give way first, oldest first; their cells then revert to the
        // generated biome when those chunks load (the orphan audit).
        long wanted = BlastScar.estimateCells(radius, bottom(level, origin, radius), top);
        for (BlastScar old : List.copyOf(data.scars())) {
            if (BlastScarData.MAX_TRACKED_CELLS - data.trackedCells() >= wanted) break;
            if (old.phase(now) != BlastScar.Phase.EXPIRED) continue;
            data.remove(old);
            LOGGER.warn("Blast scar {} dropped {} cells waiting for unloaded chunks to make room; they revert to the generated biome", old.id, old.cells());
        }
        long room = BlastScarData.MAX_TRACKED_CELLS - data.trackedCells();
        while (radius >= MIN_RADIUS && BlastScar.estimateCells(radius, bottom(level, origin, radius), top) > room) radius = radius * 15 / 16;
        if (radius < MIN_RADIUS) {
            LOGGER.warn("Blast scar at {} skipped: the dimension already tracks {} biome cells", origin.toShortString(), data.trackedCells());
            return null;
        }
        var scar = data.add(origin.getX(), origin.getY(), origin.getZ(), radius, bottom(level, origin, radius), now, fireTicks, totalTicks);
        LOGGER.info("Blast scar {} at {} in {}: radius {}, fire {} ticks, reverts after {} ticks", scar.id, origin.toShortString(),
                level.dimension().identifier(), radius, scar.fireTicks(), scar.totalTicks());
        return scar;
    }
    private static int bottom(ServerLevel level, BlockPos origin, int radius) { return Math.max(level.getMinY(), origin.getY() - radius); }

    /** Expires scars now (admin command); loaded chunks revert on the next tick, unloaded ones when they load. */
    public static int expire(ServerLevel level, java.util.function.Predicate<BlastScar> filter) {
        int count = 0;
        var data = BlastScarData.get(level);
        long now = level.getGameTime();
        for (BlastScar scar : data.scars()) {
            if (scar.phase(now) == BlastScar.Phase.EXPIRED || !filter.test(scar)) continue;
            scar.expire();
            count++;
        }
        if (count > 0) { data.setDirty(); SWEEP_NOW.add(level); }
        return count;
    }
    // endregion

    // region Tick
    public static void tick(ServerLevel level) {
        long now = level.getGameTime();
        tick(level, now, TICK_NANOS, now % SWEEP_INTERVAL == 0 || SWEEP_NOW.remove(level), now % FIRE_INTERVAL == 0);
    }

    /** One scar step at game time {@code now} within {@code budgetNanos}; public for the world checks. */
    public static void tick(ServerLevel level, long now, long budgetNanos, boolean sweep, boolean fire) {
        LongOpenHashSet loaded = LOADED.get(level);
        var data = level.getDataStorage().computeIfAbsent(BlastScarData.TYPE);
        if (data.isEmpty() && (loaded == null || loaded.isEmpty())) return;
        long start = System.nanoTime(), budget = Math.max(0, budgetNanos);
        Holder<Biome> scarBiome = scarBiome(level);
        Set<ChunkAccess> changed = new LinkedHashSet<>();
        for (BlastScar scar : data.scars()) {
            if (scar.normalize(now)) data.setDirty();
            if (scarBiome == null && scar.phase(now) != BlastScar.Phase.EXPIRED) { scar.expire(); data.setDirty(); }
        }
        // Chunks that loaded holding scar cells: revert expired and orphaned cells.
        if (loaded != null) {
            for (var iterator = loaded.iterator(); iterator.hasNext() && System.nanoTime() - start < budget; ) {
                long key = iterator.nextLong();
                iterator.remove();
                LevelChunk chunk = level.getChunkSource().getChunkNow(net.minecraft.world.level.ChunkPos.getX(key), net.minecraft.world.level.ChunkPos.getZ(key));
                if (chunk != null && audit(level, data, chunk, scarBiome, now)) changed.add(chunk);
            }
        }
        // Expired scars: revert their loaded chunks; unloaded ones wait for their chunk to load.
        if (sweep) {
            for (BlastScar scar : List.copyOf(data.scars())) {
                if (scar.phase(now) != BlastScar.Phase.EXPIRED) continue;
                for (long key : scar.trackedChunks()) {
                    if (System.nanoTime() - start >= budget) break;
                    LevelChunk chunk = level.getChunkSource().getChunkNow(net.minecraft.world.level.ChunkPos.getX(key), net.minecraft.world.level.ChunkPos.getZ(key));
                    if (chunk != null && audit(level, data, chunk, scarBiome, now)) changed.add(chunk);
                }
                if (scar.cells() == 0) {
                    data.remove(scar);
                    LOGGER.info("Blast scar {} has fully reverted", scar.id);
                }
            }
        }
        // New scars: write the scar biome, nearest chunks first.
        if (scarBiome != null) {
            for (BlastScar scar : data.scars()) {
                if (scar.applied() || scar.phase(now) == BlastScar.Phase.EXPIRED) continue;
                long[] order = scar.chunkOrder();
                while (!scar.applied() && System.nanoTime() - start < budget) {
                    long key = order[scar.cursor()];
                    LevelChunk chunk = level.getChunkSource().getChunkNow(net.minecraft.world.level.ChunkPos.getX(key), net.minecraft.world.level.ChunkPos.getZ(key));
                    if (chunk != null && apply(level, data, scar, chunk, scarBiome)) changed.add(chunk);
                    scar.setCursor(scar.cursor() + 1);
                    data.setDirty();
                }
            }
        }
        if (fire && BlastScarConfig.current().blastScarEnabled()) burn(level, data, now);
        if (!changed.isEmpty()) level.getChunkSource().chunkMap.resendBiomesForChunks(List.copyOf(changed));
    }

    /** Chunk load hook: queues chunks holding scar biome cells for an audit on the next tick. */
    public static void onChunkLoaded(ServerLevel level, LevelChunk chunk) {
        for (LevelChunkSection section : chunk.getSections()) {
            if (section.getBiomes().maybeHas(biome -> biome.is(PLASMA_SCAR))) {
                long key = chunk.getPos().pack();
                // Vanilla promotes chunks on the server thread; anything else hands the key over to it.
                if (level.getServer().isSameThread()) LOADED.computeIfAbsent(level, ignored -> new LongOpenHashSet()).add(key);
                else level.getServer().execute(() -> LOADED.computeIfAbsent(level, ignored -> new LongOpenHashSet()).add(key));
                return;
            }
        }
    }
    // endregion

    // region Biome cells
    /** Writes the scar biome into the scar's cells of a chunk, recording originals. Returns true if any cell changed. */
    static boolean apply(ServerLevel level, BlastScarData data, BlastScar scar, LevelChunk chunk, Holder<Biome> scarBiome) {
        long key = chunk.getPos().pack();
        int baseX = QuartPos.fromBlock(chunk.getPos().getMinBlockX()), baseZ = QuartPos.fromBlock(chunk.getPos().getMinBlockZ());
        int columns = 0;
        for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) if (scar.containsCell(baseX + x, Integer.MAX_VALUE / 8, baseZ + z)) columns |= 1 << (x | z << 2);
        if (columns == 0) return false;
        final int mask = columns;
        long room = BlastScarData.MAX_TRACKED_CELLS - data.trackedCells();
        boolean changed = false;
        for (int index = 0; index < chunk.getSectionsCount(); index++) {
            int sectionY = chunk.getSectionYFromSectionIndex(index);
            if (sectionY * 16 + 14 < scar.bottomY) continue;
            LevelChunkSection section = chunk.getSection(index);
            boolean[] scarred = new boolean[ScarSection.CELLS];
            boolean any = false;
            for (int cell = 0; cell < ScarSection.CELLS; cell++) {
                int x = cell & 3, z = cell >> 2 & 3, y = cell >> 4;
                if ((mask >> (x | z << 2) & 1) == 0 || !scar.containsCell(baseX + x, QuartPos.fromSection(sectionY) + y, baseZ + z)) continue;
                if (holdsScar(section, x, y, z)) {
                    // Already scarred: an overlapping scar takes the cell over with its earliest original and its later timeline.
                    if (scar.original(key, sectionY, cell) != null) continue;
                    String original = null;
                    for (BlastScar other : data.scars()) {
                        if (other == scar) continue;
                        String previous = other.untrack(key, sectionY, cell);
                        if (previous != null && original == null) original = previous;
                        else if (previous != null) room++;
                    }
                    if (original != null) scar.track(key, sectionY, cell, original);
                    else if (room > 0 && scar.track(key, sectionY, cell, UNKNOWN_ORIGINAL)) room--;
                    continue;
                }
                if (room <= 0) continue;
                scar.track(key, sectionY, cell, original(section, x, y, z));
                room--;
                scarred[cell] = any = true;
            }
            if (!any) continue;
            section.fillBiome((x, y, z) -> scarred[cell(x, y, z)] ? scarBiome : section.getBiome(x & 15, y & 15, z & 15),
                    chunk.getPos().getMinBlockX(), SectionPos.sectionToBlockCoord(sectionY), chunk.getPos().getMinBlockZ());
            changed = true;
        }
        if (changed) chunk.markUnsaved();
        data.setDirty();
        return changed;
    }

    /** Cell index of block coordinates: scars keep 4 x 4 x 4 cells, the world stores one biome per block. */
    private static int cell(int x, int y, int z) { return ScarSection.cell(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z)); }
    /** True when any block of the section-local cell has the scar biome. */
    private static boolean holdsScar(LevelChunkSection section, int x, int y, int z) {
        for (int i = 0; i < 64; i++) if (section.getBiome(x * 4 + (i & 3), y * 4 + (i >> 4), z * 4 + (i >> 2 & 3)).is(PLASMA_SCAR)) return true;
        return false;
    }
    /** The one biome id of a section-local cell. A cell on a biome border has several and is generated again block by block. */
    private static String original(LevelChunkSection section, int x, int y, int z) {
        Holder<Biome> first = section.getBiome(x * 4, y * 4, z * 4);
        for (int i = 1; i < 64; i++) if (!section.getBiome(x * 4 + (i & 3), y * 4 + (i >> 4), z * 4 + (i >> 2 & 3)).equals(first)) return UNKNOWN_ORIGINAL;
        return first.unwrapKey().map(biome -> biome.identifier().toString()).orElse(UNKNOWN_ORIGINAL);
    }

    /**
     * Reverts the scar biome cells of a loaded chunk that no live scar holds: expired scars restore their originals,
     * untracked cells and missing biomes get the generated biome. Forgets the expired scars' records for the chunk.
     * Returns true if any cell changed. Idempotent.
     */
    static boolean audit(ServerLevel level, BlastScarData data, LevelChunk chunk, Holder<Biome> scarBiome, long now) {
        long key = chunk.getPos().pack();
        List<BlastScar> trackers = new ArrayList<>();
        boolean expiredTracker = false;
        for (BlastScar scar : data.scars()) {
            if (!scar.tracks(key)) continue;
            trackers.add(scar);
            expiredTracker |= scar.phase(now) == BlastScar.Phase.EXPIRED;
        }
        int baseX = QuartPos.fromBlock(chunk.getPos().getMinBlockX()), baseZ = QuartPos.fromBlock(chunk.getPos().getMinBlockZ());
        boolean[] changed = {false};
        Map<String, Holder<Biome>> resolved = new HashMap<>();
        for (int index = 0; index < chunk.getSectionsCount(); index++) {
            LevelChunkSection section = chunk.getSection(index);
            // Without the scar biome registered, only cells an expired scar recorded are restored; nothing else is touched.
            if (scarBiome != null ? !section.getBiomes().maybeHas(biome -> biome.is(PLASMA_SCAR)) : !expiredTracker) continue;
            int sectionY = chunk.getSectionYFromSectionIndex(index);
            // Decide first, so sections that need nothing (a live scar's own cells) are left untouched.
            @SuppressWarnings("unchecked") Holder<Biome>[] targets = (Holder<Biome>[]) new Holder<?>[ScarSection.CELLS];
            boolean[] restore = new boolean[ScarSection.CELLS];
            boolean any = false;
            cells:
            for (int cell = 0; cell < ScarSection.CELLS; cell++) {
                int x = cell & 3, z = cell >> 2 & 3, y = cell >> 4;
                if (scarBiome != null && !holdsScar(section, x, y, z)) continue;
                String original = null;
                boolean tracked = false;
                for (BlastScar scar : trackers) {
                    String recorded = scar.original(key, sectionY, cell);
                    if (recorded == null) continue;
                    tracked = true;
                    if (scar.phase(now) != BlastScar.Phase.EXPIRED) continue cells;
                    if (original == null) original = recorded;
                }
                if (!tracked && scarBiome == null) continue;
                Holder<Biome> restored = original == null ? null : resolved.computeIfAbsent(original, id -> resolve(level, id));
                targets[cell] = restored;
                restore[cell] = any = true;
            }
            if (!any) continue;
            section.fillBiome((x, y, z) -> {
                Holder<Biome> current = section.getBiome(x & 15, y & 15, z & 15);
                int cell = cell(x, y, z);
                if (!restore[cell] || scarBiome != null && !current.is(PLASMA_SCAR)) return current;
                return targets[cell] != null ? targets[cell] : level.getUncachedBiome(x, y, z);
            }, chunk.getPos().getMinBlockX(), SectionPos.sectionToBlockCoord(sectionY), chunk.getPos().getMinBlockZ());
            changed[0] = true;
        }
        for (BlastScar scar : trackers) {
            if (scar.phase(now) == BlastScar.Phase.EXPIRED) { scar.forget(key); data.setDirty(); }
        }
        if (changed[0]) chunk.markUnsaved();
        return changed[0];
    }

    /** The registered biome for a saved id, or null when it is unknown (the caller falls back to the generated biome). */
    private static Holder<Biome> resolve(ServerLevel level, String id) {
        Identifier identifier = Identifier.tryParse(id);
        if (identifier == null || id.equals(UNKNOWN_ORIGINAL)) return null;
        return level.registryAccess().lookupOrThrow(Registries.BIOME).get(ResourceKey.create(Registries.BIOME, identifier)).<Holder<Biome>>map(holder -> holder).orElse(null);
    }
    public static Holder<Biome> scarBiome(ServerLevel level) {
        return level.registryAccess().lookupOrThrow(Registries.BIOME).get(PLASMA_SCAR).<Holder<Biome>>map(holder -> holder).orElse(null);
    }
    // endregion

    // region Fire
    /** Sets every living entity standing in a fire-phase scar alight (creative and spectator players excepted). */
    static void burn(ServerLevel level, BlastScarData data, long now) {
        Map<LivingEntity, Boolean> seen = new IdentityHashMap<>();
        for (BlastScar scar : data.scars()) {
            if (scar.phase(now) != BlastScar.Phase.FIRE || scar.cells() == 0) continue;
            var box = new AABB(scar.x - scar.radius, scar.bottomY, scar.z - scar.radius, scar.x + scar.radius + 1, level.getMaxY() + 1, scar.z + scar.radius + 1);
            for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box, BlastScars::burnable)) {
                if (seen.put(entity, Boolean.TRUE) != null || !scar.containsColumn(entity.getX(), entity.getZ())) continue;
                BlockPos pos = entity.blockPosition();
                if (!level.getBiome(pos).is(PLASMA_SCAR)) continue;
                entity.igniteForTicks(FIRE_PULSE_TICKS);
            }
        }
    }
    private static boolean burnable(LivingEntity entity) {
        return entity.isAlive() && !entity.isSpectator() && !(entity instanceof Player player && (player.isCreative() || player.isSpectator()));
    }
    // endregion
}
