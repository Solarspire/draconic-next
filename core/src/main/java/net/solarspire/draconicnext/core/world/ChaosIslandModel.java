package net.solarspire.draconicnext.core.world;

import net.solarspire.draconicnext.api.world.WorldgenRules.IslandMaterial;
import net.solarspire.draconicnext.api.world.WorldgenRules.IslandShape;
import net.solarspire.draconicnext.api.world.WorldgenRules.Landmark;
import net.solarspire.draconicnext.api.world.WorldgenRules.Reserved;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;

import static net.solarspire.draconicnext.core.world.LatticeNoise.clamp;
import static net.solarspire.draconicnext.core.world.LatticeNoise.smoothstep;

/**
 * The Draconic Next chaos island: a warped, lobed inverted mountain with a terraced arena, buried heart geode,
 * fissures, spires, obelisk sockets and a tilted debris belt. See {@code docs/next/chaos-worldgen.md} section 2.3.
 * Every value derives from the island seed; the model is immutable.
 */
final class ChaosIslandModel implements IslandShape {
    private static final double[] TIER_RADIUS = {0, 0.32, 0.56, 0.80};
    private static final int[] TIER_TOP = {-1, 2, 5, 8};
    static final int ARENA_RIM = 8;
    private static final int PLATEAU_MAX = 33;
    private static final int SOCKET_RADIUS = 4;
    private static final int SPIRE_SPACING = 22;
    private static final int SPIRE_RESERVED_CLEARANCE = 14;
    private static final int LEY_LINES = 6;

    private final long seed;
    private final int radius;
    private final int arenaRadius;
    private final double depth;
    private final double scale;
    private final int heartDy, heartRadius, heartHalfHeight;
    private final double warpAmplitude;
    private final double strataAngleCos, strataAngleSin;
    private final double leyPhase;
    private final double[] lobeAngle, lobeWidth;
    private final LatticeNoise warpX, warpZ, edgeNoise, topNoise, ridgeNoise, bottomNoise, spikeNoise, overhangNoise,
            fissureNoise, fissureDepthNoise, scorchNoise, strataNoise, arenaNoise, clearNoise, spireNoise, debrisNoise;
    private final int clearRadius, clearFade;
    private final List<Spire> spires = new ArrayList<>();
    private final List<Debris> debris = new ArrayList<>();
    private final List<Socket> sockets = new ArrayList<>();
    private final List<Landmark> landmarks;
    private final int contentReach;
    private final int minDy, maxDy;

    private record Spire(int x, int baseDy, int z, int radius, int height, double tiltX, double tiltZ) {}
    private record Debris(int x, int y, int z, int radius, int index) {}
    private record Socket(int x, int top, int z) {}

    /** Intermediate column values (relative to the crystal). */
    private record Profile(double tEffective, double top, double bottom, boolean arena, boolean fissure, int fissureDepth,
            Socket socket, double socketDistance) {}

    ChaosIslandModel(long seed, int size, List<Reserved> reserved) {
        if (size < 16) throw new IllegalArgumentException("Island radius must be at least 16");
        this.seed = seed;
        this.radius = size;
        this.scale = clamp(size / 128D, 0.6, 2.0);
        this.arenaRadius = (int) Math.min(60, 0.55 * size);
        this.heartDy = -(int) Math.round(26 * scale);
        this.heartRadius = (int) Math.round(13 * scale);
        this.heartHalfHeight = (int) Math.round(9 * scale);
        this.depth = Math.max(Math.min(0.45 * size, 120), -heartDy + heartHalfHeight + 6);
        this.warpAmplitude = 0.18 * size;
        LatticeNoise base = new LatticeNoise(seed);
        warpX = base.fork(1); warpZ = base.fork(2); edgeNoise = base.fork(3); topNoise = base.fork(4);
        ridgeNoise = base.fork(5); bottomNoise = base.fork(6); spikeNoise = base.fork(7); overhangNoise = base.fork(8);
        fissureNoise = base.fork(9); fissureDepthNoise = base.fork(10); scorchNoise = base.fork(11); strataNoise = base.fork(12);
        arenaNoise = base.fork(13); clearNoise = base.fork(14); spireNoise = base.fork(15); debrisNoise = base.fork(16);

        SplittableRandom random = new SplittableRandom(LatticeNoise.mix(seed ^ 0x5EED_C4A0_51A7L));
        double strataAngle = random.nextDouble() * Math.PI * 2;
        strataAngleCos = Math.cos(strataAngle);
        strataAngleSin = Math.sin(strataAngle);
        leyPhase = random.nextDouble() * Math.PI * 2;
        int lobes = 3 + random.nextInt(3);
        lobeAngle = new double[lobes];
        lobeWidth = new double[lobes];
        double start = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < lobes; i++) {
            lobeAngle[i] = start + (i + 0.25 + random.nextDouble() * 0.5) * Math.PI * 2 / lobes;
            lobeWidth[i] = 0.25 + random.nextDouble() * 0.25;
        }

        clearRadius = (int) Math.ceil(1.75 * size + 16);
        clearFade = 48;

        // Obelisk sockets under every reserved column that lands on solid island.
        for (Reserved point : reserved) {
            Profile profile = profile(point.dx(), point.dz(), false);
            if (profile == null || profile.tEffective > 0.95 || profile.top < profile.bottom + 4) continue;
            sockets.add(new Socket(point.dx(), (int) Math.floor(profile.top), point.dz()));
        }

        // Spires: seeded dart throwing on the plateau.
        int target = (int) clamp(Math.round(size * (double) size / 900D), 4, 64);
        int innerRing = arenaRadius + 12;
        for (int attempt = 0; attempt < target * 30 && spires.size() < target; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double dist = innerRing + random.nextDouble() * Math.max(1, size - innerRing);
            int x = (int) Math.round(Math.cos(angle) * dist), z = (int) Math.round(Math.sin(angle) * dist);
            int height = (int) Math.round((18 + random.nextDouble() * 20) * Math.sqrt(scale));
            int spireRadius = 3 + random.nextInt(3);
            double tiltX = (random.nextDouble() - 0.5) * 0.6, tiltZ = (random.nextDouble() - 0.5) * 0.6;
            Profile profile = profile(x, z, false);
            if (profile == null || profile.tEffective > 0.86 || profile.fissure || profile.arena) continue;
            if (Math.hypot(x, z) < innerRing) continue;
            if (!clearOf(x, z, reserved, SPIRE_RESERVED_CLEARANCE + spireRadius)) continue;
            // The leaning tip must keep clear of the guardian crystals too.
            if (!clearOf((int) Math.round(x + tiltX * height), (int) Math.round(z + tiltZ * height), reserved, SPIRE_RESERVED_CLEARANCE)) continue;
            boolean spaced = true;
            for (Spire other : spires) {
                if (Math.hypot(other.x - x, other.z - z) < SPIRE_SPACING) { spaced = false; break; }
            }
            if (!spaced) continue;
            spires.add(new Spire(x, (int) Math.floor(profile.top) - 3, z, spireRadius, height, tiltX, tiltZ));
        }

        // Debris belt on a tilted ring.
        int count = Math.max(6, Math.round(size / 6F));
        double tilt = Math.toRadians(6 + random.nextDouble() * 8);
        double maxRise = 40;
        double rise = Math.min(Math.tan(tilt), maxRise / (1.55 * size));
        double tiltAzimuth = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < count; i++) {
            double angle = (i + 0.2 + random.nextDouble() * 0.6) * Math.PI * 2 / count;
            double dist = size * (1.18 + random.nextDouble() * 0.37);
            int x = (int) Math.round(Math.cos(angle) * dist), z = (int) Math.round(Math.sin(angle) * dist);
            int y = (int) Math.round(-4 + rise * dist * Math.cos(angle - tiltAzimuth) + (random.nextDouble() - 0.5) * 10);
            debris.add(new Debris(x, y, z, 3 + random.nextInt(6), i));
        }

        List<Landmark> list = new ArrayList<>();
        int reach = (int) Math.ceil(Math.max(1.7 * size + 2, 100)), low = -(int) Math.ceil(depth + 16) - 2, high = PLATEAU_MAX + 1;
        low = Math.min(low, heartDy - heartHalfHeight - 2);
        for (Socket socket : sockets) {
            list.add(new Landmark(Landmark.Kind.SOCKET, socket.x, socket.top, socket.z, SOCKET_RADIUS, 1));
            high = Math.max(high, socket.top + 1);
        }
        for (Spire spire : spires) {
            list.add(new Landmark(Landmark.Kind.SPIRE, spire.x, spire.baseDy, spire.z, spire.radius, spire.height));
            high = Math.max(high, spire.baseDy + spire.height + 1);
            reach = Math.max(reach, (int) Math.ceil(Math.hypot(spire.x, spire.z) + spire.radius + 0.4 * spire.height + 2));
        }
        for (Debris chunk : debris) {
            list.add(new Landmark(Landmark.Kind.DEBRIS, chunk.x, chunk.y, chunk.z, chunk.radius, (int) Math.ceil(chunk.radius * 0.6) * 2));
            low = Math.min(low, chunk.y - chunk.radius - 2);
            high = Math.max(high, chunk.y + chunk.radius + 2);
            reach = Math.max(reach, (int) Math.ceil(Math.hypot(chunk.x, chunk.z) + chunk.radius * 1.4 + 2));
        }
        landmarks = List.copyOf(list);
        contentReach = reach;
        minDy = low;
        maxDy = high;
    }

    static int reachFor(int size) { return (int) Math.ceil(1.75 * size + 16) + 48; }

    private static boolean clearOf(int x, int z, List<Reserved> reserved, double distance) {
        for (Reserved point : reserved) {
            if (Math.hypot(point.dx() - x, point.dz() - z) < distance) return false;
        }
        return true;
    }

    // region silhouette

    private double edge(double theta) {
        double edge = radius * (0.82 + 0.16 * edgeNoise.noise(Math.cos(theta) * 1.4 + 5.1, Math.sin(theta) * 1.4 - 3.7));
        for (int i = 0; i < lobeAngle.length; i++) {
            double delta = Math.IEEEremainder(theta - lobeAngle[i], Math.PI * 2);
            edge += 0.22 * radius * Math.exp(-(delta / lobeWidth[i]) * (delta / lobeWidth[i]));
        }
        return clamp(edge, 0.7 * radius, 1.2 * radius);
    }

    private int arenaTop(double distance, double theta) {
        double wobble = 2.5 * arenaNoise.noise(Math.cos(theta) * 2 + 1.3, Math.sin(theta) * 2 - 0.7) * smoothstep(0, 0.3 * arenaRadius, distance);
        double d = distance + wobble;
        int tier = 0;
        for (int i = TIER_RADIUS.length - 1; i > 0; i--) {
            if (d >= TIER_RADIUS[i] * arenaRadius) { tier = i; break; }
        }
        return TIER_TOP[tier];
    }

    /** Column profile, or null when the column holds no island body. */
    private Profile profile(int dx, int dz, boolean withSockets) {
        double d0 = Math.sqrt((double) dx * dx + (double) dz * dz);
        double wx = dx + warpAmplitude * warpX.noise(dx / 96D, dz / 96D);
        double wz = dz + warpAmplitude * warpZ.noise(dx / 96D, dz / 96D);
        double t = Math.hypot(wx, wz) / edge(Math.atan2(wz, wx));
        double arenaWeight = 1 - smoothstep(arenaRadius, arenaRadius + 16, d0);
        double te = t + (Math.min(t, 0.7) - t) * arenaWeight;
        if (te >= 1.2) return null;

        double plateau = 12 + 7 * topNoise.fbm(wx / 64, wz / 64, 3)
                + 14 * smoothstep(0.40, 0.62, te) * (1 - smoothstep(0.80, 0.95, te)) * ridgeNoise.ridged(wx / 38, wz / 38, 3);
        double shore = smoothstep(0.86, 1.05, te);
        plateau -= 18 * shore * shore;
        boolean arena = d0 < arenaRadius;
        double top;
        if (arena) top = arenaTop(d0, Math.atan2(dz, dx));
        else if (d0 < arenaRadius + 16) top = ARENA_RIM + (Math.max(plateau, ARENA_RIM) - ARENA_RIM) * smoothstep(arenaRadius, arenaRadius + 16, d0);
        else top = plateau;

        double spike = Math.max(0, spikeNoise.ridged(wx / 10, wz / 10, 2) - 0.55) / 0.45;
        double bottom = -(depth * (1 - Math.pow(te, 1.7)) * (0.8 + 0.2 * bottomNoise.noise(wx / 50, wz / 50)) + 16 * spike * Math.max(0, 1 - te));

        Socket socket = null;
        double socketDistance = Double.MAX_VALUE;
        if (withSockets) {
            for (Socket candidate : sockets) {
                double distance = Math.hypot(candidate.x - dx, candidate.z - dz);
                if (distance <= SOCKET_RADIUS + 0.5 && distance < socketDistance) { socket = candidate; socketDistance = distance; }
            }
            if (socket != null) top = socket.top;
        }

        boolean fissure = false;
        int fissureDepth = 0;
        if (!arena && socket == null && d0 > arenaRadius + 6 && te < 0.85
                && 1 - Math.abs(fissureNoise.noise(wx / 55, wz / 55)) > 0.975) {
            fissure = true;
            fissureDepth = 5 + (int) Math.floor(3 * (fissureDepthNoise.noise(wx / 20, wz / 20) + 1));
        }
        return new Profile(te, top, bottom, arena, fissure, fissureDepth, socket, socketDistance);
    }

    // endregion

    @Override public long seed() { return seed; }
    @Override public int radius() { return radius; }
    @Override public int arenaRadius() { return arenaRadius; }
    @Override public int reach() { return clearRadius + clearFade; }
    @Override public int minDy() { return minDy; }
    @Override public int maxDy() { return maxDy; }
    @Override public List<Landmark> landmarks() { return landmarks; }
    @Override public int heartDy() { return heartDy; }
    @Override public int heartRadius() { return heartRadius; }

    /** Horizontal radius within which any island block (body, spire, debris) may exist. */
    int contentReach() { return contentReach; }

    @Override public boolean clearsVanilla(int dx, int dz) {
        double d = Math.sqrt((double) dx * dx + (double) dz * dz);
        if (d <= clearRadius) return true;
        if (d >= clearRadius + clearFade) return false;
        double fraction = (d - clearRadius) / clearFade;
        return clearNoise.noise(dx / 14D, dz / 14D) * 0.5 + 0.5 > Math.pow(fraction, 0.8);
    }

    @Override public int surface(int dx, int dz) {
        IslandMaterial[] out = new IslandMaterial[maxDy - minDy + 1];
        if (!column(dx, dz, out)) return Integer.MIN_VALUE;
        for (int i = out.length - 1; i >= 0; i--) if (out[i].solid()) return minDy + i;
        return Integer.MIN_VALUE;
    }

    @Override public boolean column(int dx, int dz, IslandMaterial[] out) {
        if (out.length != maxDy - minDy + 1) throw new IllegalArgumentException("Column buffer must span minDy..maxDy");
        Arrays.fill(out, IslandMaterial.AIR);
        double d0 = Math.sqrt((double) dx * dx + (double) dz * dz);
        if (d0 > contentReach) return false;
        boolean any = false;
        Profile profile = profile(dx, dz, true);
        if (profile != null) any = fillBody(dx, dz, d0, profile, out);
        any |= fillSpires(dx, dz, out);
        any |= fillDebris(dx, dz, out);
        any |= fillHeart(dx, dz, d0, out);
        return any;
    }

    /** Vertical span (relative, inclusive) an island collapse must erase in the column; null when nothing to erase. */
    int[] collapseSpan(int dx, int dz) {
        double d0 = Math.sqrt((double) dx * dx + (double) dz * dz);
        if (d0 > contentReach) return null;
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        Profile profile = profile(dx, dz, true);
        if (profile != null || d0 <= Math.max(1.2 * radius, 100)) {
            double top = profile == null ? ARENA_RIM : Math.max(profile.top, 12);
            double bottom = profile == null ? -4 : Math.min(profile.bottom, -4);
            low = (int) Math.floor(bottom) - 3;
            high = (int) Math.ceil(top) + 44;
            if (d0 <= heartRadius + 2) low = Math.min(low, heartDy - heartHalfHeight - 2);
        }
        for (Debris chunk : debris) {
            if (Math.abs(chunk.x - dx) > chunk.radius * 1.4 + 1 || Math.abs(chunk.z - dz) > chunk.radius * 1.4 + 1) continue;
            low = Math.min(low, chunk.y - chunk.radius - 2);
            high = Math.max(high, chunk.y + chunk.radius + 2);
        }
        if (low > high) return null;
        return new int[]{Math.max(low, minDy - 4), high};
    }

    // region fill

    private boolean fillBody(int dx, int dz, double d0, Profile p, IslandMaterial[] out) {
        int top = (int) Math.floor(p.top);
        int bottom = (int) Math.ceil(p.bottom);
        double te = p.tEffective;
        boolean ledgeOnly = te > 1;
        if (ledgeOnly) bottom = top - 6;
        if (top < bottom) return false;
        boolean edgeBand = te > 0.78 && p.socket == null && !p.arena;
        int carveTo = p.fissure ? top - p.fissureDepth : Integer.MAX_VALUE;
        boolean scorch = !p.arena && p.socket == null && scorchNoise.noise(dx / 24D, dz / 24D) > 0.55;
        double strataOffset = 0.15 * (dx * strataAngleCos + dz * strataAngleSin) + 3 * strataNoise.noise(dx / 40D, dz / 40D);
        boolean inlay = p.arena && d0 > 5 && onLeyLine(dx, dz, d0);
        boolean any = false;
        for (int dy = Math.max(bottom, minDy); dy <= Math.min(top, maxDy); dy++) {
            if (edgeBand && te + 0.25 * overhangNoise.noise(dx / 16D, dy / 10D, dz / 16D) >= 1.0) continue;
            int depthBelowTop = top - dy;
            IslandMaterial material;
            if (p.fissure && dy > carveTo) continue;
            if (p.fissure && dy == carveTo) material = IslandMaterial.FISSURE_GLOW;
            else if (depthBelowTop == 0) {
                if (p.socket != null) material = p.socketDistance < 1.5 ? IslandMaterial.SOCKET_CORE : IslandMaterial.SOCKET;
                else if (p.arena) material = d0 <= 4.5 ? IslandMaterial.HEART_PLINTH : inlay ? IslandMaterial.ARENA_INLAY : IslandMaterial.ARENA_FLOOR;
                else material = scorch ? IslandMaterial.SCORCH : IslandMaterial.SURFACE;
            } else if (p.arena && depthBelowTop <= 3) material = IslandMaterial.ARENA_RISER;
            else if (depthBelowTop <= 3) material = IslandMaterial.CRUST;
            else if (!ledgeOnly && dy - bottom < 3) {
                material = LatticeNoise.unit(seed, dx, dy, dz) < 0.15 ? IslandMaterial.SCAR_GLOW : IslandMaterial.SCAR;
            } else {
                int band = Math.floorDiv((int) Math.floor(dy + strataOffset), 4);
                material = Math.floorMod(band, 3) == 0 ? IslandMaterial.STRATA : IslandMaterial.STONE;
            }
            out[dy - minDy] = material;
            any = true;
        }
        return any;
    }

    private boolean onLeyLine(int dx, int dz, double d0) {
        double theta = Math.atan2(dz, dx) - leyPhase;
        double sector = Math.PI * 2 / LEY_LINES;
        double offset = Math.IEEEremainder(theta, sector);
        return Math.abs(offset) * d0 < 0.9;
    }

    /** Geode, heart plinth pillar and the open ring shaft around it. Overrides body materials. */
    private boolean fillHeart(int dx, int dz, double d0, IslandMaterial[] out) {
        if (d0 > heartRadius + 1) return false;
        boolean any = false;
        double horizontal = (dx * (double) dx + dz * (double) dz) / ((double) heartRadius * heartRadius);
        for (int dy = heartDy - heartHalfHeight - 1; dy <= -1; dy++) {
            if (dy < minDy || dy > maxDy) continue;
            int index = dy - minDy;
            double vertical = (dy - heartDy) / (double) heartHalfHeight;
            double q = Math.sqrt(horizontal + vertical * vertical);
            double inset = (q - 1) * Math.min(heartRadius, heartHalfHeight);
            IslandMaterial material = null;
            if (inset < 0) {
                if (inset < -4) material = IslandMaterial.CAVITY;
                else if (inset < -3) material = IslandMaterial.GEODE_LINING;
                else material = LatticeNoise.unit(seed ^ 0x0E0E, dx, dy, dz) < 0.06 ? IslandMaterial.GEODE_ORE : IslandMaterial.GEODE_SHELL;
            }
            // The shaft: a solid pillar under the crystal inside an open ring that drops into the geode.
            if (dy > heartDy) {
                if (d0 < 1) material = IslandMaterial.HEART_PLINTH;
                else if (d0 <= 2.3) material = IslandMaterial.CAVITY;
            }
            if (material == null) continue;
            out[index] = material;
            any = true;
        }
        return any;
    }

    private boolean fillSpires(int dx, int dz, IslandMaterial[] out) {
        boolean any = false;
        for (Spire spire : spires) {
            double lean = Math.hypot(spire.tiltX, spire.tiltZ) * spire.height;
            if (Math.abs(dx - spire.x) > spire.radius + lean + 1 || Math.abs(dz - spire.z) > spire.radius + lean + 1) continue;
            for (int h = 0; h <= spire.height; h++) {
                int dy = spire.baseDy + h;
                if (dy < minDy || dy > maxDy) continue;
                double fraction = h / (double) spire.height;
                double cx = spire.x + spire.tiltX * h, cz = spire.z + spire.tiltZ * h;
                double jag = 0.8 + 0.4 * (spireNoise.noise(spire.x * 0.37 + h / 3.0, spire.z * 0.37) * 0.5 + 0.5);
                double r = spire.radius * Math.pow(1 - fraction, 1.25) * jag;
                double dist = Math.hypot(dx - cx, dz - cz);
                if (dist > r) continue;
                out[dy - minDy] = dist < 0.9 && h < spire.height - 2 ? IslandMaterial.SPIRE_CORE : IslandMaterial.SPIRE;
                any = true;
            }
        }
        return any;
    }

    private boolean fillDebris(int dx, int dz, IslandMaterial[] out) {
        boolean any = false;
        for (Debris chunk : debris) {
            double reach = chunk.radius * 1.4 + 1;
            if (Math.abs(chunk.x - dx) > reach || Math.abs(chunk.z - dz) > reach) continue;
            double vertical = Math.max(1.5, chunk.radius * 0.6);
            double hx = (dx - chunk.x) / (double) chunk.radius, hz = (dz - chunk.z) / (double) chunk.radius;
            double horizontal = hx * hx + hz * hz;
            if (horizontal > 2) continue;
            for (int dy = chunk.y - (int) Math.ceil(vertical * 1.4) - 1; dy <= chunk.y + (int) Math.ceil(vertical * 1.4) + 1; dy++) {
                if (dy < minDy || dy > maxDy) continue;
                double vy = (dy - chunk.y) / vertical;
                double q = horizontal + vy * vy;
                double n = debrisNoise.noise(dx / 5D + chunk.index * 3.1, dy / 4D, dz / 5D);
                if (q + 0.35 * n >= 1) continue;
                IslandMaterial material = q < 0.2 ? IslandMaterial.DEBRIS_CORE
                        : LatticeNoise.unit(seed ^ 0xDEB, dx, dy, dz) < 0.025 ? IslandMaterial.DEBRIS_ORE : IslandMaterial.DEBRIS;
                out[dy - minDy] = material;
                any = true;
            }
        }
        return any;
    }

    // endregion
}
