package net.solarspire.draconicnext.common.armor.client.pose;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import org.joml.Matrix3f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A mesh in the space of a resting vanilla part that can be drawn on a bent limb. Its quads are cut around each joint:
 * everything further than {@link #FLEX} from a joint is rigid and follows one segment, and the narrow band in between
 * blends the two segments, so a bent elbow or knee neither tears open nor stretches the plates around it.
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
    private final Map<Joints, List<Piece>> cut = new HashMap<>();
    public BendingMesh(List<ObjModel.Quad> quads) { this.quads = List.copyOf(quads); }
    /** The mesh as it rests. */
    public List<ObjModel.Quad> quads() { return quads; }

    /** Draws the mesh on a posed limb, straight into the space the segments map to. */
    public void emit(PartPose pose, VertexConsumer buffer, int light, int overlay, int colour) {
        if (cut.size() >= MAX_CACHED) cut.clear();
        List<Piece> pieces = cut.computeIfAbsent(new Joints(pose.joints(), pose.axis()), this::cut);
        List<Matrix4fc> segments = pose.segments();
        Matrix3f[] normals = new Matrix3f[segments.size()];
        for (int i = 0; i < normals.length; i++) normals[i] = segments.get(i).normal(new Matrix3f());
        Vector3f position = new Vector3f(), normal = new Vector3f(), next = new Vector3f();
        for (Piece piece : pieces) for (Corner corner : piece.corners) {
            ObjModel.Vertex v = corner.vertex;
            int segment = piece.segment;
            segments.get(segment).transformPosition(v.x(), v.y(), v.z(), position);
            normals[segment].transform(v.nx(), v.ny(), v.nz(), normal);
            if (corner.blend > 0) {
                position.lerp(segments.get(segment + 1).transformPosition(v.x(), v.y(), v.z(), next), corner.blend);
                normal.lerp(normals[segment + 1].transform(v.nx(), v.ny(), v.nz(), next), corner.blend);
            }
            if (normal.lengthSquared() > 0) normal.normalize();
            buffer.addVertex(position.x, position.y, position.z, colour, v.u(), v.v(), overlay, light, normal.x, normal.y, normal.z);
        }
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
