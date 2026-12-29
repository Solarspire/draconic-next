package net.solarspire.draconicnext.common.armor.client.pose;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.ARGB;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.render.BulkVertices;
import org.joml.Matrix3f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A mesh in the space of a resting vanilla part that can be drawn on a bent limb. Its quads are cut around each joint:
 * everything further than {@link #FLEX} from a joint is rigid and follows one segment, and the narrow band in between
 * blends the two segments, so a bent elbow or knee neither tears open nor stretches the plates around it.
 * <p>
 * Neighbouring quads share most of their corners. Each place is posed once and then written wherever it is used, which
 * gives the same floats as posing every corner: glint is only drawn where its depth equals that of the armor.
 */
public final class BendingMesh {
    /** Half the length of the band that flexes at a joint, in blocks. */
    private static final float FLEX = 1F / 16F;
    private static final int MAX_CACHED = 8;
    private record Joints(List<Float> starts, int axis) {}
    /** A corner and how far it has moved on from the segment of its quad to the next one. */
    private record Corner(ObjModel.Vertex vertex, float blend) {}
    private record Piece(int segment, Corner[] corners) {}

    private final List<ObjModel.Quad> quads;
    /** The quads cut for the joints seen so far; they only depend on the model of the animation mod, not on the pose. */
    private final Map<Joints, Corners> cut = new HashMap<>();
    /** The quads as they are, for a limb without a pose of its own. */
    private Corners whole;
    public BendingMesh(List<ObjModel.Quad> quads) { this.quads = List.copyOf(quads); }
    /** The mesh as it rests. */
    public List<ObjModel.Quad> quads() { return quads; }

    /** Draws the mesh on a posed limb, straight into the space the segments map to. */
    public void emit(PartPose pose, VertexConsumer buffer, int light, int overlay, int colour) {
        if (cut.size() >= MAX_CACHED) cut.clear();
        Corners corners = cut.computeIfAbsent(new Joints(pose.joints(), pose.axis()), joints -> new Corners(cut(joints)));
        List<Matrix4fc> segments = pose.segments();
        Matrix3f[] normals = new Matrix3f[segments.size()];
        for (int i = 0; i < normals.length; i++) normals[i] = segments.get(i).normal(new Matrix3f());
        Vector3f position = new Vector3f(), normal = new Vector3f(), next = new Vector3f();
        float[] posed = corners.posed();
        for (int i = 0; i < corners.places.length; i++) {
            Place place = corners.places[i];
            int segment = place.segment;
            segments.get(segment).transformPosition(place.x, place.y, place.z, position);
            normals[segment].transform(place.nx, place.ny, place.nz, normal);
            if (place.blend > 0) {
                position.lerp(segments.get(segment + 1).transformPosition(place.x, place.y, place.z, next), place.blend);
                normal.lerp(normals[segment + 1].transform(place.nx, place.ny, place.nz, next), place.blend);
            }
            if (normal.lengthSquared() > 0) normal.normalize();
            Corners.put(posed, i, position, normal);
        }
        corners.write(posed, buffer, light, overlay, colour);
    }
    /** Draws the mesh on a limb that only has the pose of its vanilla part. */
    public void emit(PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int colour) {
        if (whole == null) {
            List<Piece> pieces = new ArrayList<>(quads.size());
            for (ObjModel.Quad q : quads) pieces.add(new Piece(0, new Corner[]{new Corner(q.a(), 0), new Corner(q.b(), 0), new Corner(q.c(), 0), new Corner(q.d(), 0)}));
            whole = new Corners(pieces);
        }
        Vector3f position = new Vector3f(), normal = new Vector3f();
        float[] posed = whole.posed();
        for (int i = 0; i < whole.places.length; i++) {
            Place place = whole.places[i];
            pose.pose().transformPosition(place.x, place.y, place.z, position);
            pose.transformNormal(place.nx, place.ny, place.nz, normal);
            Corners.put(posed, i, position, normal);
        }
        whole.write(posed, buffer, light, overlay, colour);
    }

    /** What the pose of a corner depends on. Records compare floats by their bits. */
    private record Place(int segment, float blend, float x, float y, float z, float nx, float ny, float nz) {}
    /** The corners of all quads in drawing order, each with the number of its place. */
    private static final class Corners {
        private static final int BATCH = 1024;
        private static final ThreadLocal<float[]> POSED = ThreadLocal.withInitial(() -> new float[0]);
        /** One batch of finished vertices per drawing thread; there is only the render thread, so it is never freed. */
        private static final ThreadLocal<Long> MEMORY = ThreadLocal.withInitial(() -> MemoryUtil.nmemAllocChecked((long) BATCH * BulkVertices.STRIDE));
        final Place[] places;
        final int[] at;
        final float[] uv;
        Corners(List<Piece> pieces) {
            int size = 0;
            for (Piece piece : pieces) size += piece.corners.length;
            at = new int[size];
            uv = new float[size * 2];
            Map<Place, Integer> known = new HashMap<>();
            List<Place> order = new ArrayList<>();
            int i = 0;
            for (Piece piece : pieces) for (Corner corner : piece.corners) {
                ObjModel.Vertex v = corner.vertex;
                Place place = new Place(piece.segment, corner.blend, v.x(), v.y(), v.z(), v.nx(), v.ny(), v.nz());
                Integer number = known.putIfAbsent(place, order.size());
                if (number == null) { number = order.size(); order.add(place); }
                at[i] = number;
                uv[2 * i] = v.u();
                uv[2 * i++ + 1] = v.v();
            }
            places = order.toArray(Place[]::new);
        }
        float[] posed() {
            float[] posed = POSED.get();
            if (posed.length < places.length * 6) POSED.set(posed = Arrays.copyOf(posed, places.length * 6));
            return posed;
        }
        static void put(float[] posed, int i, Vector3f position, Vector3f normal) {
            int o = i * 6;
            posed[o] = position.x; posed[o + 1] = position.y; posed[o + 2] = position.z;
            posed[o + 3] = normal.x; posed[o + 4] = normal.y; posed[o + 5] = normal.z;
        }
        void write(float[] posed, VertexConsumer buffer, int light, int overlay, int colour) {
            Object writer = BulkVertices.of(buffer);
            if (writer == null) {
                for (int i = 0; i < at.length; i++) {
                    int o = at[i] * 6;
                    buffer.addVertex(posed[o], posed[o + 1], posed[o + 2], colour, uv[2 * i], uv[2 * i + 1], overlay, light, posed[o + 3], posed[o + 4], posed[o + 5]);
                }
                return;
            }
            long memory = MEMORY.get();
            for (int from = 0; from < at.length; from += BATCH) {
                int count = Math.min(BATCH, at.length - from);
                pack(memory, posed, from, count, light, overlay, colour);
                BulkVertices.push(writer, memory, count);
            }
        }
        void pack(long to, float[] posed, int from, int count, int light, int overlay, int colour) {
            int abgr = ARGB.toABGR(colour);
            for (int i = from; i < from + count; i++, to += BulkVertices.STRIDE) {
                int o = at[i] * 6;
                MemoryUtil.memPutFloat(to, posed[o]);
                MemoryUtil.memPutFloat(to + 4, posed[o + 1]);
                MemoryUtil.memPutFloat(to + 8, posed[o + 2]);
                MemoryUtil.memPutInt(to + 12, abgr);
                MemoryUtil.memPutFloat(to + 16, uv[2 * i]);
                MemoryUtil.memPutFloat(to + 20, uv[2 * i + 1]);
                MemoryUtil.memPutInt(to + 24, overlay);
                MemoryUtil.memPutInt(to + 28, light);
                MemoryUtil.memPutInt(to + 32, BulkVertices.normal(posed[o + 3], posed[o + 4], posed[o + 5]));
            }
        }
    }
    /** For the checks: the bytes {@link #emit} would hand to a bulk writer. */
    byte[] packed(PartPose pose, PoseStack.Pose rest, int light, int overlay, int colour) {
        VertexConsumer nowhere = (VertexConsumer) java.lang.reflect.Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(), new Class<?>[]{VertexConsumer.class}, (proxy, method, values) -> null);
        if (pose != null) emit(pose, nowhere, light, overlay, colour); else emit(rest, nowhere, light, overlay, colour);
        Corners corners = pose != null ? cut.get(new Joints(pose.joints(), pose.axis())) : whole;
        byte[] bytes = new byte[corners.at.length * BulkVertices.STRIDE];
        long memory = MemoryUtil.nmemAllocChecked(bytes.length);
        corners.pack(memory, corners.posed(), 0, corners.at.length, light, overlay, colour);
        MemoryUtil.memByteBuffer(memory, bytes.length).get(bytes);
        MemoryUtil.nmemFree(memory);
        return bytes;
    }

    private List<Piece> cut(Joints joints) {
        List<Piece> pieces = new ArrayList<>(quads.size());
        int count = joints.starts.size();
        for (ObjModel.Quad quad : quads) {
            List<ObjModel.Vertex> whole = List.of(quad.a(), quad.b(), quad.c(), quad.d());
            float from = Float.NEGATIVE_INFINITY;
            for (int joint = 0; joint < count; joint++) {
                float at = joints.starts.get(joint), flex = FLEX;
                // Bands of neighbouring joints must not meet.
                if (joint > 0) flex = Math.min(flex, (at - joints.starts.get(joint - 1)) / 2);
                if (joint + 1 < count) flex = Math.min(flex, (joints.starts.get(joint + 1) - at) / 2);
                add(pieces, joint, whole, joints.axis, from, at - flex, at, 0);
                // Two rows of quads, so the outside of the bend is rounded off instead of flat.
                add(pieces, joint, whole, joints.axis, at - flex, at, at, flex);
                add(pieces, joint, whole, joints.axis, at, at + flex, at, flex);
                from = at + flex;
            }
            add(pieces, count, whole, joints.axis, from, Float.POSITIVE_INFINITY, 0, 0);
        }
        return List.copyOf(pieces);
    }
    /** Adds what lies between two planes of a quad, blending across {@code flex} on both sides of {@code joint} (rigid if 0). */
    private static void add(List<Piece> pieces, int segment, List<ObjModel.Vertex> quad, int axis, float from, float to, float joint, float flex) {
        float low = Float.POSITIVE_INFINITY, high = Float.NEGATIVE_INFINITY;
        for (ObjModel.Vertex v : quad) { low = Math.min(low, along(v, axis)); high = Math.max(high, along(v, axis)); }
        // A quad lying in a plane belongs to the side past it only.
        if (low >= to || high < from || high == from && low < from) return;
        List<ObjModel.Vertex> polygon = clip(clip(quad, axis, from, 1), axis, to, -1);
        int size = polygon.size();
        if (size < 3) return;
        Corner[] corners = new Corner[size];
        for (int i = 0; i < size; i++) {
            ObjModel.Vertex v = polygon.get(i);
            corners[i] = new Corner(v, flex == 0 ? 0 : Math.clamp((along(v, axis) - joint + flex) / (2 * flex), 0F, 1F));
        }
        for (int i = 1; i + 1 < size; i += 2) pieces.add(new Piece(segment, new Corner[]{corners[0], corners[i], corners[i + 1], corners[Math.min(i + 2, size - 1)]}));
    }
    /** Keeps the side of a convex polygon past the plane ({@code side} 1) or before it (-1). */
    private static List<ObjModel.Vertex> clip(List<ObjModel.Vertex> polygon, int axis, float plane, int side) {
        if (Float.isInfinite(plane)) return polygon;
        List<ObjModel.Vertex> kept = new ArrayList<>(polygon.size() + 1);
        for (int i = 0; i < polygon.size(); i++) {
            ObjModel.Vertex a = polygon.get(i), b = polygon.get((i + 1) % polygon.size());
            float da = side * (along(a, axis) - plane), db = side * (along(b, axis) - plane);
            if (da >= 0) kept.add(a);
            // Always measured from the inner corner, so quads sharing an edge are cut at the very same point.
            if (da > 0 && db < 0) kept.add(between(a, b, da / (da - db)));
            else if (da < 0 && db > 0) kept.add(between(b, a, db / (db - da)));
        }
        return kept;
    }
    private static float along(ObjModel.Vertex v, int axis) { return axis == 0 ? v.x() : axis == 1 ? v.y() : v.z(); }
    private static ObjModel.Vertex between(ObjModel.Vertex a, ObjModel.Vertex b, float t) {
        return new ObjModel.Vertex(mix(a.x(), b.x(), t), mix(a.y(), b.y(), t), mix(a.z(), b.z(), t), mix(a.u(), b.u(), t), mix(a.v(), b.v(), t),
                mix(a.nx(), b.nx(), t), mix(a.ny(), b.ny(), t), mix(a.nz(), b.nz(), t));
    }
    private static float mix(float a, float b, float t) { return a + (b - a) * t; }
}
