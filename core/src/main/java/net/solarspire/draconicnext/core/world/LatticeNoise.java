package net.solarspire.draconicnext.core.world;

/**
 * Seeded gradient lattice noise in two and three dimensions. Lattice corners pick a gradient through a 64-bit
 * coordinate hash (no permutation table) and are blended with a quintic curve. Output is roughly in [-1, 1].
 * Immutable and thread safe.
 */
final class LatticeNoise {
    private static final double[] GRAD2_X = new double[16];
    private static final double[] GRAD2_Z = new double[16];
    private static final int[][] GRAD3 = {
            {1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {-1, -1, 0}, {1, 0, 1}, {-1, 0, 1},
            {1, 0, -1}, {-1, 0, -1}, {0, 1, 1}, {0, -1, 1}, {0, 1, -1}, {0, -1, -1}};

    static {
        for (int i = 0; i < 16; i++) {
            double angle = (i + 0.5) * Math.PI * 2 / 16;
            GRAD2_X[i] = Math.cos(angle);
            GRAD2_Z[i] = Math.sin(angle);
        }
    }

    private final long seed;

    LatticeNoise(long seed) { this.seed = mix(seed ^ 0x6A09E667F3BCC909L); }

    /** Derives an independent noise source. */
    LatticeNoise fork(long salt) { return new LatticeNoise(seed * 31 + salt); }

    static long mix(long z) {
        z = (z ^ (z >>> 33)) * 0xFF51AFD7ED558CCDL;
        z = (z ^ (z >>> 33)) * 0xC4CEB9FE1A85EC53L;
        return z ^ (z >>> 33);
    }

    static long hash(long seed, int x, int y, int z) {
        return mix(seed + x * 0x9E3779B97F4A7C15L + y * 0xD1B54A32D192ED03L + z * 0xABC98388FB8FAC03L);
    }

    /** Uniform value in [0, 1) for a block coordinate. */
    static double unit(long seed, int x, int y, int z) {
        return (hash(seed, x, y, z) >>> 11) * 0x1.0p-53;
    }

    private static double fade(double t) { return t * t * t * (t * (t * 6 - 15) + 10); }

    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }

    private double corner2(int ix, int iz, double fx, double fz) {
        int g = (int) (hash(seed, ix, 0, iz) >>> 60);
        return GRAD2_X[g] * fx + GRAD2_Z[g] * fz;
    }

    double noise(double x, double z) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        double fx = x - ix, fz = z - iz;
        double u = fade(fx), v = fade(fz);
        double a = lerp(corner2(ix, iz, fx, fz), corner2(ix + 1, iz, fx - 1, fz), u);
        double b = lerp(corner2(ix, iz + 1, fx, fz - 1), corner2(ix + 1, iz + 1, fx - 1, fz - 1), u);
        return lerp(a, b, v) * 1.41;
    }

    private double corner3(int ix, int iy, int iz, double fx, double fy, double fz) {
        int[] g = GRAD3[(int) ((hash(seed, ix, iy, iz) >>> 33) % 12)];
        return g[0] * fx + g[1] * fy + g[2] * fz;
    }

    double noise(double x, double y, double z) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
        double fx = x - ix, fy = y - iy, fz = z - iz;
        double u = fade(fx), v = fade(fy), w = fade(fz);
        double x00 = lerp(corner3(ix, iy, iz, fx, fy, fz), corner3(ix + 1, iy, iz, fx - 1, fy, fz), u);
        double x10 = lerp(corner3(ix, iy + 1, iz, fx, fy - 1, fz), corner3(ix + 1, iy + 1, iz, fx - 1, fy - 1, fz), u);
        double x01 = lerp(corner3(ix, iy, iz + 1, fx, fy, fz - 1), corner3(ix + 1, iy, iz + 1, fx - 1, fy, fz - 1), u);
        double x11 = lerp(corner3(ix, iy + 1, iz + 1, fx, fy - 1, fz - 1), corner3(ix + 1, iy + 1, iz + 1, fx - 1, fy - 1, fz - 1), u);
        return lerp(lerp(x00, x10, v), lerp(x01, x11, v), w);
    }

    /** Fractal sum normalised to roughly [-1, 1]. */
    double fbm(double x, double z, int octaves) {
        double sum = 0, amplitude = 1, total = 0, frequency = 1;
        for (int i = 0; i < octaves; i++) {
            sum += amplitude * noise(x * frequency + i * 19.19, z * frequency - i * 7.73);
            total += amplitude;
            amplitude *= 0.5;
            frequency *= 2.03;
        }
        return sum / total;
    }

    /** Sharp crests near 1, broad troughs near 0. */
    double ridged(double x, double z, int octaves) {
        double sum = 0, amplitude = 1, total = 0, frequency = 1;
        for (int i = 0; i < octaves; i++) {
            double n = 1 - Math.abs(noise(x * frequency - i * 11.3, z * frequency + i * 5.9));
            sum += amplitude * n * n;
            total += amplitude;
            amplitude *= 0.5;
            frequency *= 2.11;
        }
        return Math.min(1, sum / total);
    }

    static double clamp(double v, double lo, double hi) { return v < lo ? lo : v > hi ? hi : v; }

    static double smoothstep(double edge0, double edge1, double x) {
        double t = clamp((x - edge0) / (edge1 - edge0), 0, 1);
        return t * t * (3 - 2 * t);
    }
}
