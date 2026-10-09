package net.solarspire.draconicnext.core.reactor;

import net.solarspire.draconicnext.api.reactor.ExplosionPlan;
import java.util.Objects;

/**
 * Reactor detonation plan (docs/next/explosion.md).
 *
 * <p>Planning sweeps a coarse cubic lattice outward from the core in order of squared cell distance. Each cell inherits
 * the absorption of its strictly-closer neighbours, weighted towards the radial direction, then adds the mean hardness of
 * its own material (an upwind transport sweep that yields soft-edged blast shadows behind hard terrain). Application
 * walks the same order and decides each block's fate lazily from the interpolated absorption, its own hardness and
 * seeded noise, so no list of destroyed positions is ever stored.
 */
public final class BlastLattice implements ExplosionPlan {
    /** Effective radius cap; bounds memory and work for extreme configuration scales. */
    public static final int MAX_RADIUS = 640;
    /** Most cells per half axis; the cell edge grows with the radius to respect it. */
    private static final int GRID_HALF = 64;
    /** Cells up to this edge length are read completely; larger ones are sampled once per stratum. */
    private static final int FULL_READ_EDGE = 4, STRATA = 4;
    private static final double KAPPA = 0.75, LN7 = Math.log(7), MAX_HARDNESS = 40, LIQUID_HARDNESS = 0.35, JITTER = 0.6;
    /** Share of a cell's inherited absorption taken from its least-absorbed upstream neighbour: the blast wraps edges. */
    private static final double LEAK = 0.35;
    private static final byte UNSEEN = 0, LIVE = 1, EMPTY = 2, DEAD = 3;
    private static final long SALT_SAMPLE = 0x51, SALT_JITTER = 0x52, SALT_SHAPE = 0x53, SALT_FLOOR = 0x54, SALT_SCORCH = 0x55, SALT_RIM = 0x56;
    private static final int[][] DIRECTIONS = new int[26][];
    private static final double[] DIRECTION_LENGTH = new double[26];
    static {
        int index = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dy == 0 && dz == 0) continue;
            DIRECTIONS[index] = new int[]{dx, dy, dz};
            DIRECTION_LENGTH[index++] = Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    private final BlockProbe probe;
    private final int ox, oy, oz, radius, cell, half, n, width, jMin, jMax, minY, maxY;
    private final long seed, radiusSq;
    /** Crater reach, scorch/rim band width, shape noise amplitude and wavelength, absorption saturation, rim height. */
    private final double reach, band, roughness, wavelength, saturated, ejectaHeight;
    private final float[] absorbIn, cost;
    private final byte[] state;
    private final int[] order;
    private final PositionSet ejecta = new PositionSet();
    private int planCursor, applyCursor, blockCursor;
    private long units;

    public BlastLattice(Spec spec, BlockProbe probe) {
        this.probe = Objects.requireNonNull(probe, "probe");
        ox = spec.x(); oy = spec.y(); oz = spec.z();
        seed = spec.seed();
        minY = probe.minY(); maxY = probe.maxY();
        radius = Math.min(MAX_RADIUS, spec.radius());
        radiusSq = (long) radius * radius;
        cell = Math.max(1, Math.ceilDiv(Math.max(1, radius), GRID_HALF));
        half = cell / 2;
        n = radius == 0 ? 0 : Math.ceilDiv(radius, cell) + 1;
        width = 2 * n + 1;
        band = Math.max(3, 0.12 * radius);
        roughness = 0.05 * radius;
        wavelength = Math.max(5, radius / 6D);
        reach = radius - band - roughness - JITTER - 0.5;
        saturated = 2D * radius + 1;
        ejectaHeight = Math.clamp(Math.round(radius / 32D), 1, 12);
        jMin = Math.max(-n, cellOf(minY - oy));
        jMax = Math.min(n, cellOf(maxY - oy));
        if (radius == 0 || maxY < minY || jMin > jMax) {
            absorbIn = cost = new float[0];
            state = new byte[0];
            order = new int[0];
            return;
        }
        int cells = (jMax - jMin + 1) * width * width;
        absorbIn = new float[cells];
        cost = new float[cells];
        state = new byte[cells];
        order = sortByDistance();
    }

    // region Lattice geometry
    private int cellOf(int offset) { return Math.floorDiv(offset + half, cell); }
    private int index(int i, int j, int k) { return ((j - jMin) * width + i + n) * width + k + n; }
    private boolean inGrid(int i, int j, int k) { return i >= -n && i <= n && k >= -n && k <= n && j >= jMin && j <= jMax; }
    private int cellI(int index) { return index / width % width - n; }
    private int cellJ(int index) { return index / (width * width) + jMin; }
    private int cellK(int index) { return index % width - n; }
    private static long lengthSq(long i, long j, long k) { return i * i + j * j + k * k; }

    /** Counting sort of every cell inside the lattice sphere by squared cell distance, so upstream cells come first. */
    private int[] sortByDistance() {
        int limit = n * n;
        int[] starts = new int[limit + 2];
        for (int j = jMin; j <= jMax; j++) for (int i = -n; i <= n; i++) for (int k = -n; k <= n; k++) {
            long d2 = lengthSq(i, j, k);
            if (d2 <= limit) starts[(int) d2 + 1]++;
        }
        for (int d = 1; d < starts.length; d++) starts[d] += starts[d - 1];
        int[] sorted = new int[starts[limit + 1]];
        for (int j = jMin; j <= jMax; j++) for (int i = -n; i <= n; i++) for (int k = -n; k <= n; k++) {
            long d2 = lengthSq(i, j, k);
            if (d2 <= limit) sorted[starts[(int) d2]++] = index(i, j, k);
        }
        return sorted;
    }
    // endregion

    // region Planning
    @Override public boolean plan(int budget) {
        long start = units;
        while (planCursor < order.length && units - start < budget) survey(order[planCursor++]);
        return planned();
    }
    @Override public boolean planned() { return planCursor >= order.length; }
    @Override public int radius() { return radius; }

    /** Absorption leaving a finished cell towards its downstream neighbours. */
    private double outgoing(int index) {
        if (state[index] == DEAD) return saturated;
        double span = index == index(0, 0, 0) ? cell / 2D : cell;
        return Math.min(saturated, absorbIn[index] + span * cost[index]);
    }

    private void survey(int index) {
        units++;
        int i = cellI(index), j = cellJ(index), k = cellK(index);
        long d2 = lengthSq(i, j, k);
        double inherited;
        if (d2 == 0) inherited = 0;
        else {
            double length = Math.sqrt(d2), weights = 0, total = 0, least = saturated;
            for (int d = 0; d < 26; d++) {
                int[] dir = DIRECTIONS[d];
                int ai = i + dir[0], aj = j + dir[1], ak = k + dir[2];
                if (lengthSq(ai, aj, ak) >= d2 || !inGrid(ai, aj, ak)) continue;
                // Alignment of the step (upstream -> this cell) with the outward radial direction.
                double cos = -(dir[0] * i + dir[1] * j + dir[2] * k) / (length * DIRECTION_LENGTH[d]);
                if (cos <= 0) continue;
                double weight = cos * cos;
                weight *= weight;
                weight *= weight;
                double outgoing = outgoing(index(ai, aj, ak));
                weights += weight;
                total += weight * outgoing;
                least = Math.min(least, outgoing);
            }
            inherited = weights > 0 ? (1 - LEAK) * total / weights + LEAK * least : saturated;
        }
        absorbIn[index] = (float) Math.min(inherited, saturated);
        double nearest = cell * (Math.sqrt(d2) - 0.87);
        if (radius + cell - nearest - inherited <= 0) {
            state[index] = DEAD;
            return;
        }
        int x0 = i * cell - half, y0 = j * cell - half, z0 = k * cell - half;
        int yLow = Math.max(y0, minY - oy), yHigh = Math.min(y0 + cell - 1, maxY - oy);
        double sum = 0;
        int samples = 0;
        boolean occupied = false;
        if (cell <= FULL_READ_EDGE) {
            for (int x = x0; x < x0 + cell; x++) for (int y = yLow; y <= yHigh; y++) for (int z = z0; z < z0 + cell; z++) {
                if (x == 0 && y == 0 && z == 0) continue;
                Kind kind = kindAt(x, y, z);
                occupied |= kind != Kind.AIR;
                sum += hardnessAt(kind, x, y, z);
                samples++;
            }
        } else {
            for (int sx = 0; sx < STRATA; sx++) for (int sy = 0; sy < STRATA; sy++) for (int sz = 0; sz < STRATA; sz++) {
                int ly = Math.max(yLow, y0 + sy * cell / STRATA), hy = Math.min(yHigh, y0 + (sy + 1) * cell / STRATA - 1);
                if (ly > hy) continue;
                int lx = x0 + sx * cell / STRATA, lz = z0 + sz * cell / STRATA;
                long h = hash(index, sx * 16 + sy * 4 + sz, 0, SALT_SAMPLE);
                int x = lx + (int) Math.floorMod(h, (long) (x0 + (sx + 1) * cell / STRATA - lx));
                int y = ly + (int) Math.floorMod(h >>> 21, (long) (hy - ly + 1));
                int z = lz + (int) Math.floorMod(h >>> 42, (long) (z0 + (sz + 1) * cell / STRATA - lz));
                if (x == 0 && y == 0 && z == 0) continue;
                Kind kind = kindAt(x, y, z);
                occupied |= kind != Kind.AIR;
                sum += hardnessAt(kind, x, y, z);
                samples++;
            }
            occupied = true; // Sampling cannot prove a large cell empty.
        }
        cost[index] = samples == 0 ? 0 : (float) (sum / samples);
        state[index] = occupied ? LIVE : EMPTY;
    }
    // endregion

    // region Material model
    /** Extra reach a block absorbs per block of travel through it. */
    static double hardness(Kind kind, double resistance) {
        return switch (kind) {
            case AIR -> 0;
            case LIQUID -> LIQUID_HARDNESS;
            case IMMUNE -> MAX_HARDNESS;
            case SOLID -> solidHardness(resistance);
            case LOOSE -> solidHardness(resistance) / 2;
        };
    }
    private static double solidHardness(double resistance) {
        if (!(resistance > 0)) return 0;
        double t = Math.log1p(resistance) / LN7;
        return Math.min(MAX_HARDNESS, KAPPA * t * t);
    }
    private Kind kindAt(int x, int y, int z) {
        units++;
        Kind kind = probe.kind(ox + x, oy + y, oz + z);
        return kind == null ? Kind.AIR : kind;
    }
    private double hardnessAt(Kind kind, int x, int y, int z) {
        if (kind != Kind.SOLID && kind != Kind.LOOSE) return hardness(kind, 0);
        units++;
        return hardness(kind, probe.resistance(ox + x, oy + y, oz + z));
    }
    // endregion

    // region Field queries
    /** Absorption before reaching a point given as an offset from the origin block (block centres at integers). */
    private double absorption(double x, double y, double z) {
        double gx = (x + half - (cell - 1) / 2D) / cell, gy = (y + half - (cell - 1) / 2D) / cell, gz = (z + half - (cell - 1) / 2D) / cell;
        int i0 = (int) Math.floor(gx), j0 = (int) Math.floor(gy), k0 = (int) Math.floor(gz);
        double tx = gx - i0, ty = gy - j0, tz = gz - k0, value = 0;
        for (int corner = 0; corner < 8; corner++) {
            int di = corner & 1, dj = corner >> 1 & 1, dk = corner >> 2 & 1;
            double weight = (di == 0 ? 1 - tx : tx) * (dj == 0 ? 1 - ty : ty) * (dk == 0 ? 1 - tz : tz);
            if (weight > 0) value += weight * cellAbsorption(i0 + di, j0 + dj, k0 + dk);
        }
        return value;
    }
    private double cellAbsorption(int i, int j, int k) {
        if (order.length == 0 || i < -n || i > n || k < -n || k > n) return saturated;
        j = Math.clamp(j, jMin, jMax);
        int index = index(i, j, k);
        return state[index] == UNSEEN ? saturated : absorbIn[index];
    }
    private double noise(int x, int y, int z) {
        return roughness * valueNoise(x / wavelength, y / wavelength, z / wavelength, SALT_SHAPE)
                + JITTER * (2 * unit(hash(x, y, z, SALT_JITTER)) - 1);
    }
    /** Reach left at a block after spreading, absorption and shape noise. */
    private double remaining(int x, int y, int z, double distance) {
        return reach - distance - absorption(x, y, z) + noise(x, y, z);
    }
    private boolean inside(int x, int y, int z) {
        int wy = oy + y;
        return wy >= minY && wy <= maxY && lengthSq(x, y, z) <= radiusSq;
    }
    /** True when the position belongs to the cleared crater volume (air inside the reach, or a block that is destroyed). */
    private boolean crater(int x, int y, int z) {
        if (!inside(x, y, z)) return false;
        double s = remaining(x, y, z, Math.sqrt(lengthSq(x, y, z)));
        if (s <= 0) return false;
        Kind kind = kindAt(x, y, z);
        if (kind == Kind.AIR) return true;
        return kind != Kind.IMMUNE && s > hardnessAt(kind, x, y, z);
    }
    // endregion

    // region Application
    @Override public int apply(double front, int budget, Sink sink) {
        if (!planned()) throw new IllegalStateException("Explosion is not planned yet");
        Objects.requireNonNull(sink, "sink");
        long start = units;
        int volume = cell * cell * cell;
        while (applyCursor < order.length) {
            int index = order[applyCursor];
            if (state[index] != LIVE) {
                units++;
                applyCursor++;
                blockCursor = 0;
                if (units - start >= budget) break;
                continue;
            }
            int i = cellI(index), j = cellJ(index), k = cellK(index);
            if (cell * (Math.sqrt(lengthSq(i, j, k)) - 0.87) > front) break;
            while (blockCursor < volume) {
                if (units - start >= budget) return (int) (units - start);
                int block = blockCursor++;
                int x = i * cell - half + block / (cell * cell), y = j * cell - half + block / cell % cell, z = k * cell - half + block % cell;
                if (oy + y >= minY && oy + y <= maxY) visit(x, y, z, sink);
            }
            applyCursor++;
            blockCursor = 0;
        }
        return (int) (units - start);
    }
    @Override public boolean applied() { return planned() && applyCursor >= order.length; }

    private void emit(Sink sink, int x, int y, int z, Effect effect) {
        units += WRITE_COST;
        sink.accept(ox + x, oy + y, oz + z, effect);
    }

    private void visit(int x, int y, int z, Sink sink) {
        if (x == 0 && y == 0 && z == 0) return;
        long d2 = lengthSq(x, y, z);
        if (d2 > radiusSq) return;
        double distance = Math.sqrt(d2), base = reach - distance - absorption(x, y, z);
        if (base + roughness + JITTER <= -band) return;
        Kind kind = kindAt(x, y, z);
        if (kind == Kind.AIR || kind == Kind.IMMUNE) return;
        double s = base + noise(x, y, z);
        if (s > hardnessAt(kind, x, y, z)) {
            emit(sink, x, y, z, Effect.CLEAR);
            return;
        }
        if (s <= -band) return;
        double heat = 1 - distance / radius;
        switch (kind) {
            case LIQUID -> {
                if (crater(x, y - 1, z) || crater(x + 1, y, z) || crater(x - 1, y, z) || crater(x, y, z + 1) || crater(x, y, z - 1)) {
                    emit(sink, x, y, z, Effect.SETTLE);
                }
            }
            // Loose ground (sand, gravel) above the crater goes with it rather than hanging over the void; otherwise it is
            // scorched, melted and rimmed like solid ground.
            case LOOSE -> {
                if (crater(x, y - 1, z)) emit(sink, x, y, z, Effect.CLEAR);
                else surface(x, y, z, s, heat, sink);
            }
            default -> surface(x, y, z, s, heat, sink);
        }
    }

    /** Treatment of a surviving solid or loose block: molten crater floor, hot walls, or the scorched rim with ejecta. */
    private void surface(int x, int y, int z, double s, double heat, Sink sink) {
        if (ejecta.contains(x, y, z)) return;
        if (crater(x, y + 1, z)) {
            molten(x, y, z, heat, sink);
            return;
        }
        if (crater(x + 1, y, z) || crater(x - 1, y, z) || crater(x, y, z + 1) || crater(x, y, z - 1) || crater(x, y - 1, z)) {
            molten(x, y, z, heat * 0.6, sink);
            return;
        }
        if (oy + y + 1 > maxY || kindAt(x, y + 1, z) != Kind.AIR) return;
        double depth = Math.clamp(-s / band, 0, 1);
        double bump = depth < 0.25 ? depth / 0.25 : (1 - depth) / 0.75;
        double clump = (valueNoise(x / wavelength, 0, z / wavelength, SALT_RIM) + 1) / 2;
        int height = (int) Math.round(ejectaHeight * bump * (0.5 + clump));
        if (height > 0) {
            for (int dy = 1; dy <= height; dy++) {
                if (!inside(x, y + dy, z) || dy > 1 && kindAt(x, y + dy, z) != Kind.AIR || crater(x, y + dy, z)) break;
                ejecta.add(x, y + dy, z);
                emit(sink, x, y + dy, z, Effect.EJECTA);
            }
            return;
        }
        if (unit(hash(x, y, z, SALT_SCORCH)) < 0.85 * Math.pow(1 - depth, 1.5)) emit(sink, x, y, z, Effect.SCORCH);
    }
    private void molten(int x, int y, int z, double heat, Sink sink) {
        double roll = unit(hash(x, y, z, SALT_FLOOR));
        double lava = 0.14 * heat * heat, magma = lava + 0.30 * heat, glass = magma + 0.20 * heat + 0.05;
        Effect effect = roll < lava ? Effect.MOLTEN : roll < magma ? Effect.MAGMA : roll < glass ? Effect.VITRIFY : roll < 0.95 ? Effect.SCORCH : null;
        if (effect != null) emit(sink, x, y, z, effect);
    }
    // endregion

    // region Entities
    @Override public Impact impact(double px, double py, double pz) {
        if (order.length == 0 || !planned()) return Impact.NONE;
        double x = px - ox - 0.5, y = py - oy - 0.5, z = pz - oz - 0.5;
        double distance = Math.sqrt(x * x + y * y + z * z);
        if (distance > radius) return Impact.NONE;
        double exposure = Math.clamp((radius - distance - absorption(x, y, z) - cover(x, y, z, distance)) / radius, 0, 1);
        if (exposure <= 0) return Impact.NONE;
        float damage = (float) (1600 * exposure * exposure * exposure + 30 * exposure);
        double push = 3.2 * Math.pow(exposure, 0.75);
        int burn = exposure > 0.08 ? (int) Math.round(20 * (4 + 20 * exposure)) : 0;
        return new Impact(exposure, damage, push, burn);
    }
    /** Hardness of the blocks on a short ray from the point toward the core: local cover finer than the lattice. */
    private double cover(double x, double y, double z, double distance) {
        double length = Math.min(distance - 1.5, cell + 4);
        if (length <= 0) return 0;
        double dx = -x / distance, dy = -y / distance, dz = -z / distance, total = 0;
        int lastX = (int) Math.floor(x + 0.5), lastY = (int) Math.floor(y + 0.5), lastZ = (int) Math.floor(z + 0.5);
        for (double t = 0.5; t <= length; t += 0.5) {
            int bx = (int) Math.floor(x + dx * t + 0.5), by = (int) Math.floor(y + dy * t + 0.5), bz = (int) Math.floor(z + dz * t + 0.5);
            if (bx == lastX && by == lastY && bz == lastZ) continue;
            lastX = bx; lastY = by; lastZ = bz;
            if (oy + by < minY || oy + by > maxY) continue;
            total += hardnessAt(kindAt(bx, by, bz), bx, by, bz);
        }
        return total;
    }
    // endregion

    // region Deterministic randomness
    private long hash(long a, long b, long c, long salt) {
        long h = mix(seed ^ salt * 0x9E3779B97F4A7C15L);
        h = mix(h ^ a * 0xC2B2AE3D27D4EB4FL);
        h = mix(h ^ b * 0x165667B19E3779F9L);
        return mix(h ^ c * 0xD6E8FEB86659FD93L);
    }
    private static long mix(long value) {
        value = (value ^ value >>> 30) * 0xBF58476D1CE4E5B9L;
        value = (value ^ value >>> 27) * 0x94D049BB133111EBL;
        return value ^ value >>> 31;
    }
    private static double unit(long hash) { return (hash >>> 11) * 0x1.0p-53; }
    /** Smooth 3-D value noise in [-1, 1]. */
    private double valueNoise(double x, double y, double z, long salt) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
        double fx = fade(x - ix), fy = fade(y - iy), fz = fade(z - iz), value = 0;
        for (int corner = 0; corner < 8; corner++) {
            int cx = corner & 1, cy = corner >> 1 & 1, cz = corner >> 2 & 1;
            double weight = (cx == 0 ? 1 - fx : fx) * (cy == 0 ? 1 - fy : fy) * (cz == 0 ? 1 - fz : fz);
            value += weight * (2 * unit(hash(ix + cx, iy + cy, iz + cz, salt)) - 1);
        }
        return value;
    }
    private static double fade(double t) { return t * t * (3 - 2 * t); }
    // endregion

    /** Open-addressing set of block offsets (rim positions already filled with ejecta). */
    private static final class PositionSet {
        private static final long EMPTY_SLOT = Long.MIN_VALUE;
        private long[] slots = filled(64);
        private int size;
        private static long[] filled(int length) { long[] array = new long[length]; java.util.Arrays.fill(array, EMPTY_SLOT); return array; }
        private static long key(int x, int y, int z) { return ((long) x & 0x1FFFFF) << 42 | ((long) y & 0x1FFFFF) << 21 | (long) z & 0x1FFFFF; }
        boolean contains(int x, int y, int z) {
            long key = key(x, y, z);
            for (int slot = slot(key, slots.length); ; slot = slot + 1 & slots.length - 1) {
                if (slots[slot] == EMPTY_SLOT) return false;
                if (slots[slot] == key) return true;
            }
        }
        void add(int x, int y, int z) {
            if ((size + 1) * 2 > slots.length) {
                long[] old = slots;
                slots = filled(old.length * 2);
                for (long key : old) if (key != EMPTY_SLOT) insert(key);
            }
            if (insert(key(x, y, z))) size++;
        }
        private boolean insert(long key) {
            for (int slot = slot(key, slots.length); ; slot = slot + 1 & slots.length - 1) {
                if (slots[slot] == key) return false;
                if (slots[slot] == EMPTY_SLOT) { slots[slot] = key; return true; }
            }
        }
        private static int slot(long key, int length) { return (int) mix(key) & length - 1; }
    }
}
