package net.solarspire.draconicnext.common.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Geometry of the fusion crafting effects, built on the CPU in plain position + colour quads
 * ({@link FusionShaders#CRYSTAL_TYPE}, {@link FusionShaders#ARC_TYPE}), so it needs no shader of ours.
 * <ul>
 * <li><b>Crystal ball</b>: an icosahedron whose 20 faces are each cut into four facets bulged onto the sphere (80 flat
 * facets). Every facet is shaded as a cut gem face: a fixed key light from above, a cool fill, a white glint and a bright
 * fresnel limb; each facet is inset and framed by a rim, bright along the 30 icosahedron edges and faint along the inner
 * cuts. Only facets turned towards the camera are emitted. {@code dark} runs the glass from glowing cyan to deep navy
 * and {@code red} adds the ember undertone of the final collapse.</li>
 * <li><b>Collapse burst</b>: the same facets with their corners pushed out and in at random (a jagged dark star),
 * blackish red with crimson rims.</li>
 * <li><b>Lightning arc</b>: a jagged polyline (random offsets on two axes perpendicular to the arc, enveloped so both
 * ends stay pinned) with 0-2 forks, drawn as camera-facing ribbons: a wide faint cyan glow and a thin white-cyan core.</li>
 * </ul>
 */
public final class FusionCrystals {
    /** Facet corners (unit sphere) in groups of three, and per facet edge whether it lies on an icosahedron edge. */
    private static final float[][] FACETS;
    private static final boolean[][] MAJOR;
    /** Key light (from above, a little off axis) and the glint half-vector base. */
    private static final Vec3 LIGHT = new Vec3(.35, 1, .25).normalize();
    private static final float INSET = .88F;

    static {
        double t = (1 + Math.sqrt(5)) / 2;
        double[][] v = {{-1, t, 0}, {1, t, 0}, {-1, -t, 0}, {1, -t, 0}, {0, -1, t}, {0, 1, t}, {0, -1, -t}, {0, 1, -t},
                {t, 0, -1}, {t, 0, 1}, {-t, 0, -1}, {-t, 0, 1}};
        int[][] faces = {{0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11}, {1, 5, 9}, {5, 11, 4}, {11, 10, 2}, {10, 7, 6},
                {7, 1, 8}, {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9}, {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}};
        List<float[]> corners = new ArrayList<>();
        List<boolean[]> major = new ArrayList<>();
        for (int[] face : faces) {
            Vec3 a = unit(v[face[0]]), b = unit(v[face[1]]), c = unit(v[face[2]]);
            Vec3 ab = a.add(b).normalize(), bc = b.add(c).normalize(), ca = c.add(a).normalize();
            // Corner facets have two edges on the icosahedron edges; the centre facet has none.
            addFacet(corners, major, a, ab, ca, new boolean[]{true, false, true});
            addFacet(corners, major, ab, b, bc, new boolean[]{true, true, false});
            addFacet(corners, major, ca, bc, c, new boolean[]{false, true, true});
            addFacet(corners, major, ab, bc, ca, new boolean[]{false, false, false});
        }
        FACETS = corners.toArray(new float[0][]);
        MAJOR = major.toArray(new boolean[0][]);
    }

    private FusionCrystals() {}

    private static Vec3 unit(double[] p) { return new Vec3(p[0], p[1], p[2]).normalize(); }
    private static void addFacet(List<float[]> corners, List<boolean[]> major, Vec3 a, Vec3 b, Vec3 c, boolean[] edges) {
        // Outward winding (edge i runs from corner i to corner i + 1).
        if (b.subtract(a).cross(c.subtract(a)).dot(a.add(b).add(c)) < 0) {
            Vec3 swap = b; b = c; c = swap;
            edges = new boolean[]{edges[2], edges[1], edges[0]};
        }
        corners.add(new float[]{(float) a.x, (float) a.y, (float) a.z});
        corners.add(new float[]{(float) b.x, (float) b.y, (float) b.z});
        corners.add(new float[]{(float) c.x, (float) c.y, (float) c.z});
        major.add(edges);
    }

    /** Number of facets of one ball (80). */
    public static int facetCount() { return MAJOR.length; }

    // ---- Crystal ball ----

    /**
     * A crystal ball at {@code centre} (block-entity relative, like {@code eye}). {@code spin} turns it about Y and
     * {@code tilt} leans it about X (radians). {@code tint} is the glass colour at {@code dark} 0, {@code alpha} its
     * overall opacity (fading in or out).
     */
    public static void ball(VertexConsumer buffer, PoseStack.Pose pose, Vec3 centre, float radius, float spin, float tilt, Vec3 eye,
            int tint, float dark, float red, float alpha) {
        if (radius <= .002F || alpha <= .01F) return;
        float cs = Mth.cos(spin), ss = Mth.sin(spin), ct = Mth.cos(tilt), st = Mth.sin(tilt);
        Vec3[] p = new Vec3[3];
        float[] colour = new float[4], rim = new float[4];
        for (int f = 0; f < MAJOR.length; f++) {
            for (int k = 0; k < 3; k++) {
                float[] c = FACETS[f * 3 + k];
                // Spin about Y, then tilt about X.
                double x = c[0] * cs + c[2] * ss, z = -c[0] * ss + c[2] * cs, y = c[1];
                double y2 = y * ct - z * st, z2 = y * st + z * ct;
                p[k] = new Vec3(x, y2, z2);
            }
            Vec3 normal = p[1].subtract(p[0]).cross(p[2].subtract(p[0])).normalize();
            Vec3 mid = p[0].add(p[1]).add(p[2]).scale(radius / 3).add(centre);
            Vec3 view = eye.subtract(mid);
            double distance = view.length();
            if (distance < 1.0E-4) continue;
            view = view.scale(1 / distance);
            double facing = normal.dot(view);
            if (facing <= 0) continue;
            shade(normal, view, facing, tint, dark, red, alpha, colour, rim);
            emitFacet(buffer, pose, centre, radius, p, MAJOR[f], colour, rim);
        }
    }

    /** Facet colour (rgba 0..1) and rim colour for a ball facet. */
    private static void shade(Vec3 normal, Vec3 view, double facing, int tint, float dark, float red, float alpha, float[] out, float[] rim) {
        float tr = (tint >> 16 & 0xFF) / 255F, tg = (tint >> 8 & 0xFF) / 255F, tb = (tint & 0xFF) / 255F;
        float key = (float) Math.max(0, normal.dot(LIGHT));
        float fill = (float) Math.max(0, -normal.y) * .25F;
        float fresnel = (float) Math.pow(1 - facing, 2.2);
        Vec3 half = LIGHT.add(view).normalize();
        float glint = (float) Math.pow(Math.max(0, normal.dot(half)), 40);
        // Glowing glass: a lit body with a cool fill, a bright limb and a white glint.
        float body = .42F + .5F * key + fill;
        float r = tr * body + .55F * fresnel + glint * .9F;
        float g = tg * body + .7F * fresnel + glint * .9F;
        float b = tb * body + .7F * fresnel + glint * .9F;
        // Darkened glass: deep navy, lit faintly, with a slate limb.
        float dr = .03F + .05F * key + .10F * fresnel + glint * .25F, dg = .05F + .07F * key + .22F * fresnel + glint * .3F,
                db = .12F + .14F * key + .32F * fresnel + glint * .35F;
        // Ember undertone of the collapse.
        dr = Mth.lerp(red, dr, .18F + .12F * key + .28F * fresnel);
        dg = Mth.lerp(red, dg, .02F + .04F * fresnel);
        db = Mth.lerp(red, db, .04F + .06F * fresnel);
        out[0] = Mth.lerp(dark, r, dr);
        out[1] = Mth.lerp(dark, g, dg);
        out[2] = Mth.lerp(dark, b, db);
        out[3] = alpha * Mth.lerp(dark, .86F + .12F * fresnel, .95F);
        // Rims: icy white edges on the glowing glass, cyan-slate (or crimson) seams on the dark glass.
        float edgeR = Mth.lerp(dark, .45F + .25F * tr + .3F * fresnel, Mth.lerp(red, .12F, .65F));
        float edgeG = Mth.lerp(dark, .9F + .1F * fresnel, Mth.lerp(red, .45F, .12F));
        float edgeB = Mth.lerp(dark, 1F, Mth.lerp(red, .6F, .1F));
        rim[0] = edgeR; rim[1] = edgeG; rim[2] = edgeB; rim[3] = alpha;
    }

    private static void emitFacet(VertexConsumer buffer, PoseStack.Pose pose, Vec3 centre, float radius, Vec3[] p, boolean[] major,
            float[] colour, float[] rim) {
        Vec3 mid = p[0].add(p[1]).add(p[2]).scale(1 / 3D);
        Vec3[] outer = new Vec3[3], inner = new Vec3[3];
        for (int k = 0; k < 3; k++) {
            outer[k] = centre.add(p[k].scale(radius));
            inner[k] = centre.add(mid.add(p[k].subtract(mid).scale(INSET)).scale(radius));
        }
        int face = argb(colour[3], colour[0], colour[1], colour[2]);
        vertex(buffer, pose, inner[0], face);
        vertex(buffer, pose, inner[1], face);
        vertex(buffer, pose, inner[2], face);
        vertex(buffer, pose, inner[2], face);
        for (int k = 0; k < 3; k++) {
            int next = (k + 1) % 3;
            float w = major[k] ? .75F : .2F;
            int edge = argb(rim[3], Mth.lerp(w, colour[0], rim[0]), Mth.lerp(w, colour[1], rim[1]), Mth.lerp(w, colour[2], rim[2]));
            vertex(buffer, pose, outer[k], edge);
            vertex(buffer, pose, outer[next], edge);
            vertex(buffer, pose, inner[next], face);
            vertex(buffer, pose, inner[k], face);
        }
    }

    // ---- Collapse burst ----

    /**
     * The collapse burst: a jagged dark star of the ball facets with each corner pushed in or out (seeded by
     * {@code seed}, which the caller changes a few times a second so it seethes).
     */
    public static void burst(VertexConsumer buffer, PoseStack.Pose pose, Vec3 centre, float radius, float spin, Vec3 eye, long seed, float alpha) {
        if (radius <= .002F || alpha <= .01F) return;
        Random random = new Random(seed);
        // One displacement per distinct corner direction, so the facets stay joined.
        java.util.Map<Long, Float> spikes = new java.util.HashMap<>();
        float cs = Mth.cos(spin), ss = Mth.sin(spin);
        Vec3[] p = new Vec3[3];
        float[] colour = new float[4], rim = new float[4];
        for (int f = 0; f < MAJOR.length; f++) {
            for (int k = 0; k < 3; k++) {
                float[] c = FACETS[f * 3 + k];
                long corner = Math.round(c[0] * 1000) * 4_000_000L + Math.round(c[1] * 1000) * 2000L + Math.round(c[2] * 1000);
                float spike = spikes.computeIfAbsent(corner, ignored -> .7F + .75F * random.nextFloat() * random.nextFloat());
                p[k] = new Vec3((c[0] * cs + c[2] * ss) * spike, c[1] * spike, (-c[0] * ss + c[2] * cs) * spike);
            }
            Vec3 normal = p[1].subtract(p[0]).cross(p[2].subtract(p[0]));
            if (normal.lengthSqr() < 1.0E-10) continue;
            normal = normal.normalize();
            Vec3 mid = p[0].add(p[1]).add(p[2]).scale(radius / 3).add(centre);
            Vec3 view = eye.subtract(mid).normalize();
            double facing = normal.dot(view);
            if (facing <= 0) continue;
            float key = (float) Math.max(0, normal.dot(LIGHT));
            float fresnel = (float) Math.pow(1 - facing, 2);
            colour[0] = .16F + .22F * key + .45F * fresnel;
            colour[1] = .01F + .02F * key;
            colour[2] = .02F + .03F * key + .05F * fresnel;
            colour[3] = alpha * .96F;
            rim[0] = .85F; rim[1] = .1F; rim[2] = .12F; rim[3] = alpha;
            emitFacet(buffer, pose, centre, radius, p, MAJOR[f], colour, rim);
        }
    }

    // ---- Lightning ----

    /**
     * A lightning arc from {@code from} to {@code to}. {@code width} is the core width; {@code jag} the largest sideways
     * offset as a fraction of the length. The same {@code seed} gives the same arc.
     */
    public static void arc(VertexConsumer buffer, PoseStack.Pose pose, Vec3 from, Vec3 to, Vec3 eye, long seed, float width, float jag,
            float alpha, int glowRgb) {
        double length = from.distanceTo(to);
        if (length < 1.0E-3 || alpha <= .01F) return;
        Random random = new Random(seed);
        Vec3 axis = to.subtract(from).scale(1 / length);
        List<Vec3> main = zigzag(from, to, axis, Math.max(4, Math.min(16, (int) Math.round(length * 4.5))), length * jag, random);
        ribbon(buffer, pose, main, eye, width, alpha, glowRgb);
        int forks = random.nextInt(3);
        for (int i = 0; i < forks && main.size() > 3; i++) {
            Vec3 start = main.get(1 + random.nextInt(main.size() - 3));
            Vec3[] basis = perpendiculars(axis);
            Vec3 dir = axis.add(basis[0].scale(random.nextGaussian() * .9)).add(basis[1].scale(random.nextGaussian() * .9)).normalize();
            double forkLength = length * (.15 + .2 * random.nextDouble());
            Vec3 end = start.add(dir.scale(forkLength));
            ribbon(buffer, pose, zigzag(start, end, dir, Math.max(3, (int) Math.round(forkLength * 5)), forkLength * jag, random), eye,
                    width * .55F, alpha * .8F, glowRgb);
        }
    }

    private static List<Vec3> zigzag(Vec3 from, Vec3 to, Vec3 axis, int segments, double amplitude, Random random) {
        Vec3[] basis = perpendiculars(axis);
        List<Vec3> points = new ArrayList<>(segments + 1);
        for (int i = 0; i <= segments; i++) {
            double t = i / (double) segments;
            Vec3 at = from.add(to.subtract(from).scale(t));
            if (i > 0 && i < segments) {
                double envelope = Math.sqrt(Math.sin(Math.PI * t));
                at = at.add(basis[0].scale((random.nextDouble() * 2 - 1) * amplitude * envelope))
                        .add(basis[1].scale((random.nextDouble() * 2 - 1) * amplitude * envelope))
                        .add(axis.scale((random.nextDouble() - .5) * .4 / segments * from.distanceTo(to)));
            }
            points.add(at);
        }
        return points;
    }

    /** Camera-facing ribbons along {@code path}: the glow (3.5x wide) and the core; both windings are not needed (no culling). */
    private static void ribbon(VertexConsumer buffer, PoseStack.Pose pose, List<Vec3> path, Vec3 eye, float width, float alpha, int glowRgb) {
        int glow = argb(.28F * alpha, (glowRgb >> 16 & 0xFF) / 255F, (glowRgb >> 8 & 0xFF) / 255F, (glowRgb & 0xFF) / 255F);
        int core = argb(.95F * alpha, .78F, .96F, 1F);
        for (int i = 0; i < path.size() - 1; i++) {
            Vec3 a = path.get(i), b = path.get(i + 1);
            float taper = 1 - .35F * i / Math.max(1, path.size() - 2);
            strip(buffer, pose, a, b, eye, width * 3.5F * taper, glow);
            strip(buffer, pose, a, b, eye, width * taper, core);
        }
    }

    /** One camera-facing segment quad, lengthened by half its width at both ends so the joints close. */
    private static void strip(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 eye, float width, int colour) {
        Vec3 axis = b.subtract(a);
        double length = axis.length();
        if (length < 1.0E-5) return;
        axis = axis.scale(1 / length);
        Vec3 side = axis.cross(eye.subtract(a.add(b).scale(.5)));
        if (side.lengthSqr() < 1.0E-10) return;
        side = side.normalize().scale(width / 2);
        Vec3 extend = axis.scale(width / 2);
        Vec3 a0 = a.subtract(extend), b0 = b.add(extend);
        vertex(buffer, pose, a0.subtract(side), colour);
        vertex(buffer, pose, a0.add(side), colour);
        vertex(buffer, pose, b0.add(side), colour);
        vertex(buffer, pose, b0.subtract(side), colour);
    }

    private static Vec3[] perpendiculars(Vec3 axis) {
        Vec3 helper = Math.abs(axis.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 u = axis.cross(helper).normalize();
        return new Vec3[]{u, axis.cross(u).normalize()};
    }

    private static int argb(float a, float r, float g, float b) { return DEEffects.argb(a, r, g, b); }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, int colour) {
        buffer.addVertex(pose, (float) at.x, (float) at.y, (float) at.z).setColor(colour);
    }
}
