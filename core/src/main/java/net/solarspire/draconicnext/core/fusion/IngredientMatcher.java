package net.solarspire.draconicnext.core.fusion;

import java.util.Arrays;
import java.util.Objects;

/** Bipartite matching handles overlapping tags and exact ingredients without greedy ordering bugs. */
public final class IngredientMatcher {
    private IngredientMatcher() {}
    public static int[] match(boolean[][] compatible) {
        Objects.requireNonNull(compatible);
        int size = compatible.length;
        if (size == 0 || size > 64) throw new IllegalArgumentException("Fusion requires 1-64 ingredients");
        for (boolean[] row : compatible) if (row == null || row.length != size) throw new IllegalArgumentException("Fusion match matrix must be square");
        int[] slots = new int[size];
        Arrays.fill(slots, -1);
        for (int ingredient = 0; ingredient < size; ingredient++) {
            if (!augment(compatible, ingredient, slots, new boolean[size])) return null;
        }
        int[] result = new int[size];
        for (int slot = 0; slot < size; slot++) result[slots[slot]] = slot;
        return result;
    }
    private static boolean augment(boolean[][] compatible, int ingredient, int[] slots, boolean[] visited) {
        for (int slot = 0; slot < slots.length; slot++) {
            if (!compatible[ingredient][slot] || visited[slot]) continue;
            visited[slot] = true;
            if (slots[slot] < 0 || augment(compatible, slots[slot], slots, visited)) {
                slots[slot] = ingredient;
                return true;
            }
        }
        return false;
    }
}
