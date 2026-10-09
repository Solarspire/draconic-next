package net.solarspire.draconicnext.core.world;

import net.solarspire.draconicnext.api.world.WorldgenRules.CometMaterial;
import net.solarspire.draconicnext.api.world.WorldgenRules.CometPlan;
import net.solarspire.draconicnext.api.world.WorldgenRules.CometShape;

/**
 * A comet: a noise-deformed nucleus with a heat shield on its leading face and a curved, flaring tail sampled along a
 * quadratic curve (docs/next/chaos-worldgen.md section 2.5). Block decisions come from coordinate hashes, so any chunk
 * evaluates the same comet identically.
 */
final class CometModel implements CometShape {
    private final CometPlan plan;
    private final LatticeNoise noise;
    private final double travelX, travelY, travelZ;
    private final double[] sx, sy, sz, sRadius, sFraction;
    private final int minX, minY, minZ, maxX, maxY, maxZ;

    CometModel(CometPlan plan) {
        this.plan = plan;
        this.noise = new LatticeNoise(plan.seed());
        // Travel direction points from the tail end of the curve toward the head.
        double tx = plan.headX() - plan.controlX(), ty = plan.headY() - plan.controlY(), tz = plan.headZ() - plan.controlZ();
        double length = Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (length < 1e-6) { tx = 1; ty = 0; tz = 0; length = 1; }
        travelX = tx / length; travelY = ty / length; travelZ = tz / length;

        double approxLength = distance(plan.headX(), plan.headY(), plan.headZ(), plan.controlX(), plan.controlY(), plan.controlZ())
                + distance(plan.controlX(), plan.controlY(), plan.controlZ(), plan.tailX(), plan.tailY(), plan.tailZ());
        int samples = Math.max(8, (int) Math.ceil(approxLength / 1.5));
        sx = new double[samples + 1]; sy = new double[samples + 1]; sz = new double[samples + 1];
        sRadius = new double[samples + 1]; sFraction = new double[samples + 1];
        double nucleusReach = plan.nucleusRadius() * 1.35 + 1;
        double lx = plan.headX() - nucleusReach, ly = plan.headY() - nucleusReach, lz = plan.headZ() - nucleusReach;
        double hx = plan.headX() + nucleusReach, hy = plan.headY() + nucleusReach, hz = plan.headZ() + nucleusReach;
        for (int i = 0; i <= samples; i++) {
            double s = i / (double) samples, a = (1 - s) * (1 - s), b = 2 * (1 - s) * s, c = s * s;
            sx[i] = a * plan.headX() + b * plan.controlX() + c * plan.tailX();
            sy[i] = a * plan.headY() + b * plan.controlY() + c * plan.tailY();
            sz[i] = a * plan.headZ() + b * plan.controlZ() + c * plan.tailZ();
            sRadius[i] = 1.5 + s * plan.tailRadius();
            sFraction[i] = s;
            lx = Math.min(lx, sx[i] - sRadius[i]); ly = Math.min(ly, sy[i] - sRadius[i]); lz = Math.min(lz, sz[i] - sRadius[i]);
            hx = Math.max(hx, sx[i] + sRadius[i]); hy = Math.max(hy, sy[i] + sRadius[i]); hz = Math.max(hz, sz[i] + sRadius[i]);
        }
        minX = (int) Math.floor(lx); minY = (int) Math.floor(ly); minZ = (int) Math.floor(lz);
        maxX = (int) Math.ceil(hx); maxY = (int) Math.ceil(hy); maxZ = (int) Math.ceil(hz);
    }

    private static double distance(double x1, double y1, double z1, double x2, double y2, double z2) {
        double dx = x1 - x2, dy = y1 - y2, dz = z1 - z2;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    @Override public int minX() { return minX; }
    @Override public int minY() { return minY; }
    @Override public int minZ() { return minZ; }
    @Override public int maxX() { return maxX; }
    @Override public int maxY() { return maxY; }
    @Override public int maxZ() { return maxZ; }

    @Override public CometMaterial material(int x, int y, int z) {
        if (x < minX || x > maxX || y < minY || y > maxY || z < minZ || z > maxZ) return CometMaterial.AIR;
        CometMaterial nucleus = nucleus(x, y, z);
        if (nucleus != null) return nucleus;
        double best = 0;
        for (int i = 1; i < sx.length; i++) {
            double s = sFraction[i];
            if (s < 0.05) continue;
            double r = sRadius[i];
            double dx = x - sx[i], dy = y - sy[i], dz = z - sz[i];
            if (Math.abs(dx) > r || Math.abs(dy) > r || Math.abs(dz) > r) continue;
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d >= r) continue;
            double ratio = d / r;
            double p = 0.24 * Math.pow(1 - s, 1.4) * (1 - ratio * ratio);
            if (d < 1.2) p = Math.max(p, 0.55 * (1 - s));
            best = Math.max(best, p);
        }
        if (best <= 0 || LatticeNoise.unit(plan.seed(), x, y, z) >= best) return CometMaterial.AIR;
        return LatticeNoise.unit(plan.seed() ^ 0x6117, x, y, z) < 0.07 ? CometMaterial.TAIL_GLINT : CometMaterial.TAIL;
    }

    private CometMaterial nucleus(int x, int y, int z) {
        double dx = x - plan.headX(), dy = y - plan.headY(), dz = z - plan.headZ();
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double r0 = plan.nucleusRadius();
        if (d > r0 * 1.35) return null;
        if (d < 0.5) return LatticeNoise.unit(plan.seed() ^ 0x0C0E, x, y, z) < 0.4 ? CometMaterial.ORE : CometMaterial.CORE;
        double ux = dx / d, uy = dy / d, uz = dz / d;
        double deformed = r0 * (1 + 0.28 * noise.noise(ux * 1.8 + 3.3, uy * 1.8 - 1.1, uz * 1.8 + 7.7));
        if (d > deformed) return null;
        double facing = ux * travelX + uy * travelY + uz * travelZ;
        if (d > deformed - 1.5 && facing > 0.35) return CometMaterial.HEAT_SHIELD;
        if (d < deformed * 0.45) return LatticeNoise.unit(plan.seed() ^ 0x0C0E, x, y, z) < 0.4 ? CometMaterial.ORE : CometMaterial.CORE;
        return LatticeNoise.unit(plan.seed() ^ 0xC2057, x, y, z) < 0.06 ? CometMaterial.ORE : CometMaterial.CRUST;
    }
}
