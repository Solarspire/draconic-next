package net.solarspire.draconicnext.common.world.scar;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Original biomes of the scarred cells of one chunk section (4 x 4 x 4 biome cells): a small palette of biome ids and one
 * byte per cell, 0 for an untracked cell, otherwise the palette index + 1. Plain Java; no world references.
 */
public final class ScarSection {
    public static final int CELLS = 64;
    private final List<String> palette = new ArrayList<>();
    private final byte[] cells = new byte[CELLS];
    private int tracked;

    /** Cell index of section-local quart coordinates (each 0..3). */
    public static int cell(int x, int y, int z) { return (x & 3) | (z & 3) << 2 | (y & 3) << 4; }
    public int tracked() { return tracked; }
    public boolean isEmpty() { return tracked == 0; }
    public boolean has(int cell) { return cells[cell] != 0; }
    /** The recorded original biome id, or null when the cell is not tracked. */
    public String original(int cell) {
        int index = cells[cell] & 0xFF;
        return index == 0 ? null : palette.get(index - 1);
    }
    /** Records {@code biome} as the cell's original unless it is already tracked: the earliest original wins. */
    public boolean track(int cell, String biome) {
        if (cells[cell] != 0) return false;
        int index = palette.indexOf(biome);
        if (index < 0) {
            if (palette.size() >= CELLS) compact();
            palette.add(biome);
            index = palette.size() - 1;
        }
        cells[cell] = (byte) (index + 1);
        tracked++;
        return true;
    }
    /** Stops tracking a cell and returns its original, or null when it was not tracked. */
    public String untrack(int cell) {
        String original = original(cell);
        if (original != null) {
            cells[cell] = 0;
            tracked--;
        }
        return original;
    }
    /** Drops palette entries no cell uses (at most 64 entries stay reachable). */
    private void compact() {
        List<String> used = new ArrayList<>();
        for (int cell = 0; cell < CELLS; cell++) {
            String original = original(cell);
            if (original == null) continue;
            int index = used.indexOf(original);
            if (index < 0) { used.add(original); index = used.size() - 1; }
            cells[cell] = (byte) (index + 1);
        }
        palette.clear();
        palette.addAll(used);
    }

    // region Persistence
    /** Palette for saving: only ids still in use. Call before {@link #packedCells()}. */
    public List<String> packedPalette() { compact(); return List.copyOf(palette); }
    /** One byte per cell (palette index + 1, 0 untracked), or null when every cell uses the single palette entry. */
    public byte[] packedCells() {
        if (tracked == CELLS && palette.size() == 1) return null;
        return cells.clone();
    }
    /**
     * Restores a saved section. {@code cells} null means every cell uses the single palette entry. Throws
     * {@link IllegalArgumentException} for inconsistent data (the caller drops the section).
     */
    public static ScarSection unpack(List<String> palette, byte[] cells) {
        if (palette.isEmpty() || palette.size() > CELLS) throw new IllegalArgumentException("Scar palette size " + palette.size());
        for (String id : palette) if (id == null || id.isEmpty()) throw new IllegalArgumentException("Empty scar palette entry");
        ScarSection section = new ScarSection();
        section.palette.addAll(palette);
        if (cells == null) {
            if (palette.size() != 1) throw new IllegalArgumentException("Uniform scar section needs one palette entry");
            Arrays.fill(section.cells, (byte) 1);
            section.tracked = CELLS;
            return section;
        }
        if (cells.length != CELLS) throw new IllegalArgumentException("Scar section has " + cells.length + " cells");
        for (int cell = 0; cell < CELLS; cell++) {
            int index = cells[cell] & 0xFF;
            if (index > palette.size()) throw new IllegalArgumentException("Scar cell palette index " + index);
            section.cells[cell] = cells[cell];
            if (index != 0) section.tracked++;
        }
        if (section.tracked == 0) throw new IllegalArgumentException("Empty scar section");
        return section;
    }
    // endregion
}
