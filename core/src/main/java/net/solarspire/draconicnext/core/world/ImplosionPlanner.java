package net.solarspire.draconicnext.core.world;

import net.solarspire.draconicnext.api.world.WorldgenRules.ImplosionSchedule;
import net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial;
import net.solarspire.draconicnext.api.world.WorldgenRules.IslandShape;
import java.util.Arrays;

/**
 * Outside-in island collapse (docs/next/chaos-worldgen.md section 2.6). Columns are ordered by a jittered distance
 * so the front advances as ragged petals; spans are computed lazily so the planning cost stays proportional to the
 * column count, not the island volume.
 */
final class ImplosionPlanner implements ImplosionSchedule {
    private static final int INDEX_BITS = 22;
    private final IslandShape island;
    private final ChaosIslandModel model;
    private final short[] dxs, dzs;
    private final float[] fronts;
    private final int[] lows, highs;
    private final boolean[] resolved;

    ImplosionPlanner(IslandShape island) {
        this.island = island;
        this.model = island instanceof ChaosIslandModel chaos ? chaos : null;
        int reach = model != null ? model.contentReach() : island.reach();
        if (reach >= Short.MAX_VALUE) throw new IllegalArgumentException("Island too large to plan");
        LatticeNoise petals = new LatticeNoise(island.seed() ^ 0x1A1B_0001L);
        LatticeNoise grain = petals.fork(2);
        int estimate = (int) (Math.PI * (reach + 1) * (reach + 1)) + 16;
        long[] keys = new long[estimate];
        short[] rawX = new short[estimate], rawZ = new short[estimate];
        float[] rawFront = new float[estimate];
        int count = 0;
        long reachSq = (long) reach * reach;
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                if ((long) dx * dx + (long) dz * dz > reachSq) continue;
                double d = Math.sqrt((double) dx * dx + (double) dz * dz);
                double theta = Math.atan2(dz, dx);
                double front = Math.max(0, d - 8 * Math.abs(petals.noise(Math.cos(theta) * 2.5, Math.sin(theta) * 2.5)) - 3 * grain.noise(dx / 24D, dz / 24D));
                if (count == keys.length) {
                    int size = keys.length * 2;
                    keys = Arrays.copyOf(keys, size); rawX = Arrays.copyOf(rawX, size); rawZ = Arrays.copyOf(rawZ, size);
                    rawFront = Arrays.copyOf(rawFront, size);
                }
                rawX[count] = (short) dx; rawZ[count] = (short) dz; rawFront[count] = (float) front;
                // Descending front: invert the quantised distance; ties keep scan order.
                long quantised = (long) ((reach + 16 - front) * 256);
                keys[count] = (quantised << INDEX_BITS) | count;
                count++;
            }
        }
        if (count >= (1 << INDEX_BITS)) throw new IllegalArgumentException("Island too large to plan");
        keys = Arrays.copyOf(keys, count);
        Arrays.sort(keys);
        dxs = new short[count]; dzs = new short[count]; fronts = new float[count];
        long mask = (1L << INDEX_BITS) - 1;
        float previous = Float.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            int source = (int) (keys[i] & mask);
            dxs[i] = rawX[source]; dzs[i] = rawZ[source];
            // Quantisation may reorder fronts within 1/256 of a block; keep the sequence non-increasing.
            previous = Math.min(previous, rawFront[source]);
            fronts[i] = previous;
        }
        lows = new int[count];
        highs = new int[count];
        resolved = new boolean[count];
    }

    @Override public int columns() { return dxs.length; }
    @Override public int dx(int index) { return dxs[index]; }
    @Override public int dz(int index) { return dzs[index]; }
    @Override public double front(int index) { return fronts[index]; }
    @Override public int low(int index) { resolve(index); return lows[index]; }
    @Override public int high(int index) { resolve(index); return highs[index]; }

    @Override public int advance(int from, int blockBudget) {
        if (from >= dxs.length) return dxs.length;
        int index = from;
        long spent = 0;
        while (index < dxs.length) {
            resolve(index);
            int cost = Math.max(1, highs[index] - lows[index] + 1);
            if (index > from && spent + cost > blockBudget) break;
            spent += cost;
            index++;
        }
        return index;
    }

    private void resolve(int index) {
        if (resolved[index]) return;
        resolved[index] = true;
        int[] span;
        if (model != null) span = model.collapseSpan(dxs[index], dzs[index]);
        else span = scan(dxs[index], dzs[index]);
        if (span == null) { lows[index] = 1; highs[index] = 0; }
        else { lows[index] = span[0]; highs[index] = span[1]; }
    }

    private int[] scan(int dx, int dz) {
        IslandMaterial[] column = new IslandMaterial[island.maxDy() - island.minDy() + 1];
        if (!island.column(dx, dz, column)) return null;
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int i = 0; i < column.length; i++) {
            if (column[i] == IslandMaterial.AIR) continue;
            low = Math.min(low, island.minDy() + i);
            high = Math.max(high, island.minDy() + i);
        }
        return low > high ? null : new int[]{low - 3, high + 44};
    }
}
