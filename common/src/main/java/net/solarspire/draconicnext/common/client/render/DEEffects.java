package net.solarspire.draconicnext.common.client.render;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Client effect primitives owned by block entity renderers ({@code docs/next/visuals.md}, section 5): sparks from the
 * 8x8 DE particle sheet, textured icosahedron orbs and energy bolts. Effects are ticked by their owning block entity's
 * client ticker and submitted by its renderer; no raw GL.
 */
public final class DEEffects {
    public static final Identifier PARTICLE_SHEET = DraconicNext.id("textures/particle/particles.png");
    public static final Identifier FUSION_ORB = DraconicNext.id("textures/blocks/fusion_crafting/fusion_particle.png");
    public static final Identifier CELESTIAL_ORB = DraconicNext.id("textures/particle/celestial_manipulator.png");
    public static final int FULL_BRIGHT = 0xF000F0;
    public static final SoundEvent FUSION_COMPLETE = sound("fusion_complete"), FUSION_ROTATION = sound("fusion_rotation"),
            ENERGY_BOLT = sound("energy_bolt"), SUN_DIAL = sound("sun_dial_effect"), ELECTRIC_BUZZ = sound("electric_buzz"), BOOM = sound("boom");
    private DEEffects() {}
    private static SoundEvent sound(String name) { return SoundEvent.createVariableRangeEvent(DraconicNext.id(name)); }

    public static int argb(float a, float r, float g, float b) {
        return (Math.clamp((int) (a * 255), 0, 255) << 24) | (Math.clamp((int) (r * 255), 0, 255) << 16)
                | (Math.clamp((int) (g * 255), 0, 255) << 8) | Math.clamp((int) (b * 255), 0, 255);
    }

    // ---- Sheet sparks ----

    /** A particle on the 8x8 DE sheet. Override {@link #update} for custom motion. */
    public static class Spark {
        public double x, y, z, xo, yo, zo, mx, my, mz;
        public int age, maxAge = 20, texX, texY = 1;
        public float scale = 1, red = 1, green = 1, blue = 1, alpha = 1;
        /** When set (and on the spark row) the spark steps through the five spark frames, two ticks each. */
        public boolean randomFrame = true, removed;
        protected final Random random;
        protected final int framePhase;
        float baseScale = 1;
        /** Sets the size the spark shrinks from at the end of its life. */
        public void baseScale(float scale) { baseScale = scale; }
        public Spark(Random random, Vec3 pos) {
            this.random = random;
            x = xo = pos.x; y = yo = pos.y; z = zo = pos.z;
            framePhase = random.nextInt(5);
        }
        /**
         * A free cyan spark: launched in a uniformly random direction at 0.03-0.06 x {@code scale} blocks per tick, damped
         * with a slight lift, shrinking over the last 40 % of its 12-27 tick life.
         */
        public static Spark sub(Random random, Vec3 pos, float scale) {
            Spark spark = new Spark(random, pos);
            Vec3 dir = randomUnit(random);
            double speed = (.03 + random.nextDouble() * .03) * scale;
            spark.mx = dir.x * speed;
            spark.my = dir.y * speed;
            spark.mz = dir.z * speed;
            spark.maxAge = 12 + random.nextInt(16);
            spark.red = 0;
            spark.scale = scale;
            spark.baseScale = scale;
            return spark;
        }
        public final void tick() {
            xo = x; yo = y; zo = z;
            if (randomFrame && texY == 1) texX = (framePhase + age / 2) % 5;
            update();
            if (age++ > maxAge) removed = true;
        }
        protected void update() {
            mx *= .93; my = my * .93 + .002; mz *= .93;
            x += mx; y += my; z += mz;
            float t = age / (float) Math.max(1, maxAge);
            if (t > .6F) {
                float k = Math.min(1, (t - .6F) / .4F);
                scale = baseScale * (1 - k) * (1 - k);
            }
        }
    }

    /** A uniformly distributed unit vector. */
    static Vec3 randomUnit(Random random) {
        Vec3 v = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian());
        return v.lengthSqr() < 1.0E-9 ? new Vec3(0, 1, 0) : v.normalize();
    }

    public static final class SparkList {
        private final List<Spark> sparks = new ArrayList<>();
        public void add(Spark spark) { if (sparks.size() < 4000) sparks.add(spark); }
        public void tick() {
            for (int i = 0; i < sparks.size(); i++) sparks.get(i).tick();
            sparks.removeIf(spark -> spark.removed);
        }
        public boolean isEmpty() { return sparks.isEmpty(); }
        /** Plain values for submission: x, y, z (relative to {@code origin}), half size, argb, u, v per spark. */
        public float[] extract(BlockPos origin, float partialTick) {
            float[] out = new float[sparks.size() * 7];
            int i = 0;
            for (Spark s : sparks) {
                out[i++] = (float) (Mth.lerp(partialTick, s.xo, s.x) - origin.getX());
                out[i++] = (float) (Mth.lerp(partialTick, s.yo, s.y) - origin.getY());
                out[i++] = (float) (Mth.lerp(partialTick, s.zo, s.z) - origin.getZ());
                out[i++] = .1F * s.scale;
                out[i++] = Float.intBitsToFloat(argb(s.alpha, s.red, s.green, s.blue));
                out[i++] = s.texX / 8F;
                out[i++] = s.texY / 8F;
            }
            return out;
        }
    }

    /** Camera-facing quads for sparks extracted by {@link SparkList#extract}. */
    public static void submitSparks(PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera, float[] sparks) {
        if (sparks == null || sparks.length == 0) return;
        Quaternionf facing = new Quaternionf(camera.orientation);
        collector.submitCustomGeometry(pose, DERenderTypes.emissive(PARTICLE_SHEET), (matrix, buffer) -> {
            Vector3f[] corners = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
            for (int i = 0; i + 6 < sparks.length; i += 7) {
                float x = sparks[i], y = sparks[i + 1], z = sparks[i + 2], size = sparks[i + 3];
                int colour = Float.floatToRawIntBits(sparks[i + 4]);
                float u0 = sparks[i + 5], v0 = sparks[i + 6], u1 = u0 + .125F, v1 = v0 + .125F;
                corners[0].set(-size, -size, 0).rotate(facing);
                corners[1].set(-size, size, 0).rotate(facing);
                corners[2].set(size, size, 0).rotate(facing);
                corners[3].set(size, -size, 0).rotate(facing);
                vertex(matrix, buffer, x + corners[0].x, y + corners[0].y, z + corners[0].z, u1, v1, colour, 0, 0, 1);
                vertex(matrix, buffer, x + corners[1].x, y + corners[1].y, z + corners[1].z, u1, v0, colour, 0, 0, 1);
                vertex(matrix, buffer, x + corners[2].x, y + corners[2].y, z + corners[2].z, u0, v0, colour, 0, 0, 1);
                vertex(matrix, buffer, x + corners[3].x, y + corners[3].y, z + corners[3].z, u0, v1, colour, 0, 0, 1);
            }
        });
    }

    // ---- Orbs ----

    private static final float[][] ICOSAHEDRON;
    static {
        float t = (float) ((1 + Math.sqrt(5)) / 2);
        float[][] v = {{-1, t, 0}, {1, t, 0}, {-1, -t, 0}, {1, -t, 0}, {0, -1, t}, {0, 1, t}, {0, -1, -t}, {0, 1, -t},
                {t, 0, -1}, {t, 0, 1}, {-t, 0, -1}, {-t, 0, 1}};
        int[][] faces = {{0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11}, {1, 5, 9}, {5, 11, 4}, {11, 10, 2}, {10, 7, 6},
                {7, 1, 8}, {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9}, {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}};
        ICOSAHEDRON = new float[faces.length * 3][];
        int i = 0;
        for (int[] face : faces) for (int index : face) {
            float[] p = v[index];
            float length = (float) Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]);
            float nx = p[0] / length, ny = p[1] / length, nz = p[2] / length;
            float u = (float) (.5 + Math.atan2(nz, nx) / (2 * Math.PI)), w = (float) (.5 - Math.asin(ny) / Math.PI);
            ICOSAHEDRON[i++] = new float[]{nx, ny, nz, u, w};
        }
    }

    /** A fusion/celestial orb: unit icosahedron scaled by {@code radius}, spun about Y, full bright and tinted. */
    public static void submitOrb(PoseStack pose, SubmitNodeCollector collector, Identifier texture, double x, double y, double z,
            float radius, float spinDegrees, int colour) {
        if (radius <= 0 || (colour >>> 24) == 0) return;
        pose.pushPose();
        pose.translate(x, y, z);
        pose.rotate(com.mojang.math.Axis.YP.rotationDegrees(spinDegrees));
        pose.scale(radius, radius, radius);
        collector.submitCustomGeometry(pose, DERenderTypes.emissive(texture), (matrix, buffer) -> {
            for (int i = 0; i < ICOSAHEDRON.length; i += 3) {
                float[] a = ICOSAHEDRON[i], b = ICOSAHEDRON[i + 1], c = ICOSAHEDRON[i + 2];
                vertex(matrix, buffer, a[0], a[1], a[2], a[3], a[4], colour, a[0], a[1], a[2]);
                vertex(matrix, buffer, b[0], b[1], b[2], b[3], b[4], colour, b[0], b[1], b[2]);
                vertex(matrix, buffer, c[0], c[1], c[2], c[3], c[4], colour, c[0], c[1], c[2]);
                vertex(matrix, buffer, c[0], c[1], c[2], c[3], c[4], colour, c[0], c[1], c[2]);
            }
        });
        pose.popPose();
    }

    // ---- Energy bolts ----

    private static final int BOLT_COLOUR = argb(.32F, .4F, .62F, .95F);

    /**
     * An energy bolt from {@code from} to {@code to} built by midpoint displacement: each subdivision level (as many as fit
     * in {@code maxSegments}) offsets the new midpoints on two axes perpendicular to the bolt by up to half the current
     * deflection, starting at {@code maxDeflection} and halving per level. The bolt tapers to half width at its end; with
     * {@code corona} 2-4 thinner branches fork from random interior points. The same {@code seed} gives the same bolt.
     */
    public static void submitBolt(PoseStack pose, SubmitNodeCollector collector, Vec3 from, Vec3 to, double scale, double maxDeflection,
            int maxSegments, long seed, boolean corona) {
        double distance = from.distanceTo(to);
        if (distance <= 0 || maxSegments < 2) return;
        Random random = new Random(seed);
        Vec3 axis = to.subtract(from).scale(1 / distance);
        int levels = Math.max(1, 31 - Integer.numberOfLeadingZeros(maxSegments));
        List<Vec3> main = displace(from, to, levels, maxDeflection, perpendiculars(axis), random);
        List<Vec3[]> segments = new ArrayList<>();
        List<Float> widths = new ArrayList<>();
        float width = (float) (scale * (.6 + .4 * random.nextDouble()));
        addPath(main, width, segments, widths);
        if (corona && main.size() > 2) {
            int branches = 2 + random.nextInt(3);
            Vec3[] basis = perpendiculars(axis);
            for (int branch = 0; branch < branches; branch++) {
                Vec3 origin = main.get(1 + random.nextInt(main.size() - 2));
                Vec3 dir = axis.add(basis[0].scale(random.nextGaussian() * .8)).add(basis[1].scale(random.nextGaussian() * .8)).normalize();
                Vec3 end = origin.add(dir.scale(distance * (.2 + .25 * random.nextDouble())));
                addPath(displace(origin, end, Math.max(1, levels - 2), maxDeflection * .5, perpendiculars(dir), random), width * .45F, segments, widths);
            }
        }
        collector.submitCustomGeometry(pose, DERenderTypes.additiveColor(), (matrix, buffer) -> {
            for (int i = 0; i < segments.size(); i++) prism(matrix, buffer, segments.get(i)[0], segments.get(i)[1], widths.get(i));
        });
    }
    private static List<Vec3> displace(Vec3 a, Vec3 b, int levels, double deflection, Vec3[] basis, Random random) {
        List<Vec3> points = new ArrayList<>(List.of(a, b));
        double amplitude = deflection;
        for (int level = 0; level < levels; level++) {
            List<Vec3> next = new ArrayList<>(points.size() * 2);
            for (int i = 0; i < points.size() - 1; i++) {
                Vec3 p = points.get(i), q = points.get(i + 1);
                next.add(p);
                next.add(p.add(q).scale(.5).add(basis[0].scale((random.nextDouble() - .5) * amplitude))
                        .add(basis[1].scale((random.nextDouble() - .5) * amplitude)));
            }
            next.add(points.getLast());
            points = next;
            amplitude *= .5;
        }
        return points;
    }
    /** Adds consecutive segments of {@code path}, tapering from {@code width} to half of it. */
    private static void addPath(List<Vec3> path, float width, List<Vec3[]> segments, List<Float> widths) {
        int count = path.size() - 1;
        for (int i = 0; i < count; i++) {
            segments.add(new Vec3[]{path.get(i), path.get(i + 1)});
            widths.add(width * (1 - .5F * i / Math.max(1, count - 1)));
        }
    }
    /** Two unit vectors perpendicular to {@code axis} and to each other. */
    private static Vec3[] perpendiculars(Vec3 axis) {
        Vec3 helper = Math.abs(axis.y) < .9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 u = axis.cross(helper).normalize();
        return new Vec3[]{u, axis.cross(u).normalize()};
    }
    /** Three-sided prism around a segment; each side is emitted with both windings so it is visible from anywhere. */
    private static void prism(PoseStack.Pose matrix, VertexConsumer buffer, Vec3 a, Vec3 b, float width) {
        Vec3 axis = b.subtract(a);
        if (axis.lengthSqr() < 1.0E-8) return;
        Vec3[] basis = perpendiculars(axis.normalize());
        Vec3 u = basis[0], w = basis[1];
        Vec3[] ring = new Vec3[3];
        for (int i = 0; i < 3; i++) {
            double angle = i * Math.PI * 2 / 3;
            ring[i] = u.scale(Math.sin(angle) * width).add(w.scale(Math.cos(angle) * width));
        }
        for (int i = 0; i < 3; i++) {
            Vec3 p = ring[i], q = ring[(i + 1) % 3];
            Vec3 a0 = a.add(p), a1 = a.add(q), b0 = b.add(p), b1 = b.add(q);
            line(matrix, buffer, a0, b0, b1, a1);
            line(matrix, buffer, a1, b1, b0, a0);
        }
    }
    private static void line(PoseStack.Pose matrix, VertexConsumer buffer, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3) {
        buffer.addVertex(matrix, (float) p0.x, (float) p0.y, (float) p0.z).setColor(BOLT_COLOUR);
        buffer.addVertex(matrix, (float) p1.x, (float) p1.y, (float) p1.z).setColor(BOLT_COLOUR);
        buffer.addVertex(matrix, (float) p2.x, (float) p2.y, (float) p2.z).setColor(BOLT_COLOUR);
        buffer.addVertex(matrix, (float) p3.x, (float) p3.y, (float) p3.z).setColor(BOLT_COLOUR);
    }

    static void vertex(PoseStack.Pose matrix, VertexConsumer buffer, float x, float y, float z, float u, float v, int colour, float nx, float ny, float nz) {
        buffer.addVertex(matrix, x, y, z).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT).setNormal(matrix, nx, ny, nz);
    }
}
