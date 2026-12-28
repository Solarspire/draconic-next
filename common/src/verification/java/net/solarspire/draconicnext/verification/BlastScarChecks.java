package net.solarspire.draconicnext.verification;

import net.solarspire.draconicnext.common.world.scar.BlastScar;
import net.solarspire.draconicnext.common.world.scar.BlastScarData;
import net.solarspire.draconicnext.common.world.scar.BlastScars;
import net.solarspire.draconicnext.common.world.scar.ScarSection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Reactor blast scar world checks (docs/next/explosion.md, section 8) on the flat plains smoke world: biome cells change
 * and record their originals, the saved data round-trips and survives corruption, the fire phase ignites and ends, expiry
 * restores the exact originals (a chunk loading after expiry included), a removed biome and an orphaned scar cell fall
 * back to the generated biome, overlapping scars hand cells over, and the cell cap shrinks a huge scar.
 */
final class BlastScarChecks {
    @FunctionalInterface interface Require { void check(boolean condition, String message); }
    @FunctionalInterface private interface CellFilter { boolean test(int qx, int qy, int qz); }
    private static final String REMOVED = "draconicnext:removed_test_biome";

    private BlastScarChecks() {}

    static void run(ServerLevel level, Require require) {
        var config = net.solarspire.draconicnext.common.config.DEConfig.parse("{\"world\":{\"blastScarFireMultiplier\":0.5,\"blastScarDurationMultiplier\":0.05}}").world().blastScar();
        require.check(net.solarspire.draconicnext.common.config.DEConfig.DEFAULTS.world().blastScar().equals(
                net.solarspire.draconicnext.common.world.scar.BlastScarConfig.DEFAULTS) && config.totalTicks() == 12_000 && config.fireTicks() == 12_000
                && net.solarspire.draconicnext.common.world.scar.BlastScarConfig.DEFAULTS.fireTicks() == 48_000
                && net.solarspire.draconicnext.common.world.scar.BlastScarConfig.DEFAULTS.totalTicks() == 240_000, "Blast scar settings must parse with the fire capped by the scar");
        var biomes = level.registryAccess().lookupOrThrow(Registries.BIOME);
        Holder<Biome> plains = biomes.getOrThrow(Biomes.PLAINS), desert = biomes.getOrThrow(Biomes.DESERT), scarBiome = BlastScars.scarBiome(level);
        require.check(scarBiome != null, "The plasma_scar biome must be registered from the datapack");
        BlastScarData.replace(level, new BlastScarData());
        BlockPos origin = new BlockPos(3000, -60, 3000);
        List<LevelChunk> chunks = new ArrayList<>();
        for (int cx = 184; cx <= 191; cx++) for (int cz = 184; cz <= 191; cz++) chunks.add(level.getChunk(cx, cz));
        // Known originals: plains, plus a desert patch inside the scar so sections hold mixed palettes.
        paint(level, chunks, (qx, qy, qz) -> true, plains);
        paint(level, chunks, (qx, qy, qz) -> qx >= 748 && qx < 751 && qz >= 748 && qz < 752 && qy >= -16 && qy < -12, desert);
        Map<Long, Holder<Biome>> before = snapshot(chunks);

        // Creation: every cell of the cylinder becomes the scar biome and records its original.
        long now = level.getGameTime();
        BlastScar scar = BlastScars.create(level, origin, 24, now, BlastScar.BASE_FIRE_TICKS, BlastScar.BASE_TOTAL_TICKS);
        require.check(scar != null && scar.radius == 24 && scar.bottomY == level.getMinY(), "A blast scar must be created around the crater: " + scar);
        BlastScars.tick(level, now, Long.MAX_VALUE, false, false);
        require.check(scar.applied(), "The scar must finish spreading over loaded chunks");
        int inside = 0;
        for (LevelChunk chunk : chunks) {
            long key = chunk.getPos().pack();
            for (int index = 0; index < chunk.getSectionsCount(); index++) {
                int sectionY = chunk.getSectionYFromSectionIndex(index);
                for (int cell = 0; cell < ScarSection.CELLS; cell++) {
                    int qx = (chunk.getPos().getMinBlockX() >> 2) + (cell & 3), qz = (chunk.getPos().getMinBlockZ() >> 2) + (cell >> 2 & 3), qy = sectionY * 4 + (cell >> 4);
                    Holder<Biome> current = cellBiome(chunk, qx, qy, qz), original = before.get(BlockPos.asLong(qx, qy, qz));
                    if (scar.containsCell(qx, qy, qz)) {
                        inside++;
                        String recorded = scar.original(key, sectionY, cell);
                        require.check(current.is(BlastScars.PLASMA_SCAR) && recorded != null && original.is(net.minecraft.resources.Identifier.parse(recorded)),
                                "Scar cell " + qx + "," + qy + "," + qz + " must hold the scar biome and its original " + original.getRegisteredName() + ", got " + recorded);
                    } else {
                        require.check(current == original, "Cells outside the scar must keep their biome");
                    }
                }
            }
        }
        require.check(inside > 1000 && scar.cells() == inside, "The scar must track every changed cell: " + scar.cells() + " / " + inside);
        LevelChunk centre = level.getChunk(187, 187), waiting = level.getChunk(186, 186);
        require.check(centre.isUnsaved() && scar.tracks(waiting.getPos().pack()), "Scarred chunks must be marked for saving");

        // A cell whose original biome no longer exists falls back to the generated biome (plains on the flat world).
        long removedChunk = centre.getPos().pack();
        int removedCell = ScarSection.cell(749, -15, 749);
        require.check(desert.is(net.minecraft.resources.Identifier.parse(scar.original(removedChunk, -4, removedCell))), "The desert patch must be recorded");
        scar.untrack(removedChunk, -4, removedCell);
        scar.track(removedChunk, -4, removedCell, REMOVED);

        // Save and reload the dimension's scar data.
        var data = BlastScarData.get(level);
        var saved = (CompoundTag) BlastScarData.CODEC.encodeStart(NbtOps.INSTANCE, data).getOrThrow();
        BlastScarData reloaded = BlastScarData.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
        BlastScar restored = reloaded.scars().size() == 1 ? reloaded.scars().getFirst() : null;
        require.check(restored != null && restored.cells() == scar.cells() && restored.created() == scar.created() && restored.fireTicks() == scar.fireTicks()
                && restored.totalTicks() == scar.totalTicks() && restored.applied() && restored.radius == scar.radius, "Scar data must survive a reload: " + restored);
        for (long chunk : scar.trackedChunks()) {
            for (var section : scar.sections(chunk).int2ObjectEntrySet()) {
                for (int cell = 0; cell < ScarSection.CELLS; cell++) {
                    String original = section.getValue().original(cell);
                    require.check(java.util.Objects.equals(original, restored.original(chunk, section.getIntKey(), cell)), "Reloaded originals must match");
                }
            }
        }
        BlastScarData.replace(level, reloaded);
        scar = restored;
        checkCorruptData(require, now);

        // Fire phase: living entities in the scar burn; outside the scar, or after two days, they do not.
        ArmorStand burning = stand(level, 3000.5, 3000.5), safe = stand(level, 3040.5, 3000.5);
        BlastScars.tick(level, now + 100, Long.MAX_VALUE, false, true);
        require.check(burning.getRemainingFireTicks() > 0 && safe.getRemainingFireTicks() <= 0, "Entities inside a fresh scar must catch fire, others must not");
        burning.setRemainingFireTicks(0);
        long later = now + BlastScar.BASE_FIRE_TICKS + 10;
        BlastScars.tick(level, later, Long.MAX_VALUE, false, true);
        require.check(scar.phase(later) == BlastScar.Phase.SCARRED && burning.getRemainingFireTicks() <= 0, "The fire must stop after two Minecraft days");
        burning.discard();
        safe.discard();

        // Expiry: a chunk loading after expiry reverts on its own; the sweep reverts the rest; exact originals return.
        long expired = now + BlastScar.BASE_TOTAL_TICKS + 20;
        require.check(scar.phase(expired) == BlastScar.Phase.EXPIRED, "The scar must expire after ten Minecraft days");
        BlastScars.onChunkLoaded(level, centre);
        BlastScars.tick(level, expired, Long.MAX_VALUE, false, false);
        before.put(BlockPos.asLong(749, -15, 749), plains);
        require.check(matches(List.of(centre), before) && !scar.tracks(removedChunk), "A chunk loaded after expiry must revert to its exact originals (a removed biome to the generated one)");
        require.check(hasScar(waiting) && scar.tracks(waiting.getPos().pack()), "Chunks not yet swept must still wait");
        BlastScars.tick(level, expired, Long.MAX_VALUE, true, false);
        require.check(matches(chunks, before) && BlastScarData.get(level).isEmpty(), "Expiry must restore every original and drop the scar");
        for (LevelChunk chunk : chunks) BlastScars.onChunkLoaded(level, chunk);
        BlastScars.tick(level, expired + 20, Long.MAX_VALUE, true, false);
        require.check(matches(chunks, before), "Reverting must be idempotent");

        // An orphaned scar cell (lost data) reverts to the generated biome when its chunk loads.
        paint(level, List.of(centre), (qx, qy, qz) -> qx == 750 && qy == -15 && qz == 750, scarBiome);
        BlastScars.onChunkLoaded(level, centre);
        BlastScars.tick(level, expired + 40, Long.MAX_VALUE, false, false);
        require.check(cellBiome(centre, 750, -15, 750).is(Biomes.PLAINS), "An untracked scar cell must revert to the generated biome");

        // Overlap: the newer scar takes shared cells over with their earliest original and keeps them past the older expiry.
        before = snapshot(chunks);
        long start = expired + 100;
        BlastScar older = BlastScars.create(level, origin, 16, start, 0, BlastScar.BASE_TOTAL_TICKS);
        BlastScars.tick(level, start, Long.MAX_VALUE, false, false);
        BlastScar newer = BlastScars.create(level, origin.offset(12, 0, 0), 16, start + 50, 0, BlastScar.BASE_TOTAL_TICKS);
        BlastScars.tick(level, start + 50, Long.MAX_VALUE, false, false);
        long shared = centre.getPos().pack();
        int sharedCell = ScarSection.cell(751, -15, 750);
        require.check(older.containsCell(751, -15, 750) && newer.containsCell(751, -15, 750) && older.original(shared, -4, sharedCell) == null
                && "minecraft:plains".equals(newer.original(shared, -4, sharedCell)), "Overlapping scars must hand shared cells to the newer scar with their original");
        older.expire();
        BlastScars.tick(level, start + 60, Long.MAX_VALUE, true, false);
        require.check(cellBiome(centre, 751, -15, 750).is(BlastScars.PLASMA_SCAR) && older.containsCell(747, -15, 750) && !newer.containsCell(747, -15, 750)
                && level.getBiome(new BlockPos(747 * 4, -15 * 4, 750 * 4)).is(Biomes.PLAINS),
                "Shared cells must outlive the older scar; its own cells revert");
        newer.expire();
        BlastScars.tick(level, start + 80, Long.MAX_VALUE, true, false);
        require.check(matches(chunks, before) && BlastScarData.get(level).isEmpty(), "Overlapping scars must revert to the earliest originals");

        // Cell cap: a huge scar shrinks to fit (never applied here).
        BlastScar huge = BlastScars.create(level, origin, BlastScar.MAX_RADIUS, start, 0, 1);
        require.check(huge != null && huge.radius < BlastScar.MAX_RADIUS && BlastScar.estimateCells(huge.radius, huge.bottomY, level.getMaxY() + 1) <= BlastScarData.MAX_TRACKED_CELLS,
                "A huge scar must shrink to the cell cap: " + huge);
        BlastScarData.replace(level, new BlastScarData());
        paint(level, chunks, (qx, qy, qz) -> true, plains);
    }

    /** Unreadable scar headers become expired scars, inconsistent sections are dropped, a newer schema expires everything. */
    private static void checkCorruptData(Require require, long now) {
        var bad = new CompoundTag();
        bad.putString("x", "bad");
        bad.putInt("id", 7);
        var biomes = new ListTag();
        biomes.add(StringTag.valueOf("minecraft:desert"));
        bad.put("biomes", biomes);
        bad.put("chunks", chunkList(new IntArrayTag(new int[]{0}), new byte[ScarSection.CELLS], (byte) 1));
        var broken = new CompoundTag();
        broken.putInt("id", 8); broken.putInt("x", 0); broken.putInt("y", 0); broken.putInt("z", 0); broken.putInt("radius", 16); broken.putInt("bottom_y", -64);
        broken.putLong("created", now); broken.putLong("fire_ticks", 100); broken.putLong("total_ticks", 1000);
        broken.put("biomes", biomes.copy());
        broken.put("chunks", chunkList(new IntArrayTag(new int[]{5}), new byte[]{1, 2}, (byte) 0));
        var tag = new CompoundTag();
        var scars = new ListTag();
        scars.add(bad);
        scars.add(broken);
        scars.add(StringTag.valueOf("garbage"));
        tag.put("scars", scars);
        BlastScarData data = BlastScarData.read(tag);
        require.check(data.scars().size() == 2 && data.scars().get(0).phase(now) == BlastScar.Phase.EXPIRED && data.scars().get(0).cells() == ScarSection.CELLS
                && data.scars().get(1).cells() == 0 && data.scars().get(1).phase(now) == BlastScar.Phase.FIRE, "Corrupt scar data must load safely");
        tag.putInt("schema", 99);
        require.check(BlastScarData.read(tag).scars().stream().allMatch(scar -> scar.phase(now) == BlastScar.Phase.EXPIRED), "A newer schema must revert every scar");
    }
    private static ListTag chunkList(IntArrayTag palette, byte[] cells, byte fill) {
        if (fill != 0) java.util.Arrays.fill(cells, fill);
        var section = new CompoundTag();
        section.putInt("y", -4);
        section.put("palette", palette);
        section.putByteArray("cells", cells);
        var sections = new ListTag();
        sections.add(section);
        var chunk = new CompoundTag();
        chunk.putLong("pos", BlastScar.chunkKey(187, 187));
        chunk.put("sections", sections);
        var list = new ListTag();
        list.add(chunk);
        list.add(StringTag.valueOf("garbage"));
        return list;
    }

    private static ArmorStand stand(ServerLevel level, double x, double z) {
        ArmorStand stand = net.minecraft.world.entity.EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.COMMAND);
        stand.setPos(x, -60, z);
        level.addFreshEntity(stand);
        return stand;
    }
    private static void paint(ServerLevel level, List<LevelChunk> chunks, CellFilter filter, Holder<Biome> biome) {
        for (LevelChunk chunk : chunks) {
            for (int index = 0; index < chunk.getSectionsCount(); index++) {
                LevelChunkSection section = chunk.getSection(index);
                section.fillBiome((x, y, z) -> filter.test(x >> 2, y >> 2, z >> 2) ? biome : section.getBiome(x & 15, y & 15, z & 15),
                        chunk.getPos().getMinBlockX(), chunk.getSectionYFromSectionIndex(index) * 16, chunk.getPos().getMinBlockZ());
            }
            chunk.markUnsaved();
        }
        level.getChunkSource().chunkMap.resendBiomesForChunks(List.copyOf(chunks));
    }
    /** The biome of a 4 x 4 x 4 cell, which must be the same in all of its blocks. */
    private static Holder<Biome> cellBiome(LevelChunk chunk, int qx, int qy, int qz) {
        Holder<Biome> first = chunk.getBiome(qx * 4, qy * 4, qz * 4);
        for (int i = 1; i < 64; i++) {
            if (chunk.getBiome(qx * 4 + (i & 3), qy * 4 + (i >> 4), qz * 4 + (i >> 2 & 3)) != first) throw new AssertionError("Mixed biomes in cell " + qx + "," + qy + "," + qz);
        }
        return first;
    }
    private static Map<Long, Holder<Biome>> snapshot(List<LevelChunk> chunks) {
        Map<Long, Holder<Biome>> biomes = new HashMap<>();
        forEachCell(chunks, (chunk, qx, qy, qz) -> biomes.put(BlockPos.asLong(qx, qy, qz), cellBiome(chunk, qx, qy, qz)));
        return biomes;
    }
    private static boolean matches(List<LevelChunk> chunks, Map<Long, Holder<Biome>> expected) {
        boolean[] same = {true};
        forEachCell(chunks, (chunk, qx, qy, qz) -> same[0] &= cellBiome(chunk, qx, qy, qz) == expected.get(BlockPos.asLong(qx, qy, qz)));
        return same[0];
    }
    private static boolean hasScar(LevelChunk chunk) {
        boolean[] found = {false};
        forEachCell(List.of(chunk), (c, qx, qy, qz) -> found[0] |= cellBiome(c, qx, qy, qz).is(BlastScars.PLASMA_SCAR));
        return found[0];
    }
    @FunctionalInterface private interface CellVisitor { void visit(LevelChunk chunk, int qx, int qy, int qz); }
    private static void forEachCell(List<LevelChunk> chunks, CellVisitor visitor) {
        for (LevelChunk chunk : chunks) {
            int baseX = chunk.getPos().getMinBlockX() >> 2, baseZ = chunk.getPos().getMinBlockZ() >> 2;
            for (int qy = chunk.getMinY() >> 2; qy < (chunk.getMaxY() + 1) >> 2; qy++) {
                for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) visitor.visit(chunk, baseX + x, qy, baseZ + z);
            }
        }
    }
}
