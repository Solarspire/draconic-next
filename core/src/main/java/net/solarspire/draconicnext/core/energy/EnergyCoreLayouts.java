package net.solarspire.draconicnext.core.energy;

import net.solarspire.draconicnext.api.crystal.GridPosition;
import net.solarspire.draconicnext.api.energy.EnergyCoreController.Material;
import net.solarspire.draconicnext.api.energy.EnergyCoreController.Requirement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shell layouts (docs/next/energy-core.md section 2): the original tier shapes. Every shell is symmetric under the 48
 * reflections and axis swaps of the cube, so a layout is a list of symmetry classes, each named by the sorted
 * |x| |y| |z| digits of its positions; every position of a class takes the class's material. Tier 2 is a plus of
 * draconium, tier 3 a solid draconium cube, tiers 4-7 a redstone heart in a draconium casing, tier 8 a solid draconium
 * body in a draconic casing (hard mode: a thicker casing).
 */
final class EnergyCoreLayouts {
    private EnergyCoreLayouts() {}

    /** Per tier: redstone, draconium and draconic classes. */
    private static final String[][] SHELLS = {
            {"", "", ""},
            {"", "001", ""},
            {"", "001 011 111", ""},
            {"001 011 111", "002 012 112", ""},
            {"001 011 111 002 012 112", "022 003 122 013 113", ""},
            {"001 011 111 002 012 112 022 003 122 013 113 222", "023 123 004 014 223 114", ""},
            {"001 011 111 002 012 112 022 003 122 013 113 222 023 123 004 014 223 114", "033 133 024 124 233 224 005 015 115", ""},
            {"", "001 011 111 002 012 112 022 003 122 013 113 222 023 123 004 014 223 033 114 133 024 124 233 224 005 034 015 134 115 333 025 234 125 225 334", "044 144 035 135 006 244 016 116 235 026 126 344 335 226"}};
    private static final String[] HARD_EIGHT = {"", "001 011 111 002 012 112 022 003 122 013 113 222 023 123 004 014 223 033 114 133 024 124 233 224 333", "005 034 015 134 115 025 234 125 044 144 225 035 334 135 006 244 016 116 235 026 126 344 335 226"};
    private static final Material[] MATERIALS = {Material.REDSTONE, Material.DRACONIUM, Material.AWAKENED};

    static List<Requirement> layout(int tier, boolean hardMode) {
        Map<String, Material> classes = new HashMap<>();
        String[] shell = tier == 8 && hardMode ? HARD_EIGHT : SHELLS[tier - 1];
        for (int m = 0; m < MATERIALS.length; m++) {
            for (String name : shell[m].split(" ")) if (!name.isEmpty()) classes.put(name, MATERIALS[m]);
        }
        List<Requirement> result = new ArrayList<>();
        int extent = tier == 1 ? 0 : tier <= 3 ? 1 : tier - 2;
        for (int x = -extent; x <= extent; x++) for (int y = -extent; y <= extent; y++) for (int z = -extent; z <= extent; z++) {
            Material material = classes.get(symmetryClass(x, y, z));
            if (material != null) result.add(new Requirement(new GridPosition(x, y, z), material));
        }
        // Inside out, bottom to top within a shell: the assembly and validation order.
        result.sort(Comparator.<Requirement>comparingInt(r -> r2(r.offset())).thenComparingInt(r -> r.offset().y())
                .thenComparingInt(r -> r.offset().x()).thenComparingInt(r -> r.offset().z()));
        return List.copyOf(result);
    }
    /** The sorted absolute coordinates as digits, e.g. (-1, 0, 2) is "012". */
    private static String symmetryClass(int x, int y, int z) {
        int[] a = {Math.abs(x), Math.abs(y), Math.abs(z)};
        Arrays.sort(a);
        return "" + a[0] + a[1] + a[2];
    }
    static int r2(GridPosition p) { return p.x() * p.x() + p.y() * p.y() + p.z() * p.z(); }
}
