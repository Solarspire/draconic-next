package net.solarspire.draconicnext.neoforge;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.solarspire.draconicnext.common.armor.client.pose.BendingMesh;
import net.solarspire.draconicnext.common.armor.client.pose.PartPose;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Checks that armor meshes keep their shape at rest, stay closed at a bent joint and are rigid away from it. */
public final class BendingMeshTest {
    private static final float JOINT = 0.25F, FLEX = 1F / 16F;
    public static void main(String[] args) throws Exception {
        for (String tier : List.of("wyvern", "draconic")) for (String part : List.of("left_arm", "right_arm", "left_leg", "right_leg", "left_boot", "right_boot")) {
            String name = tier + "_" + part;
            List<ObjModel.Quad> quads = load(name);
            BendingMesh mesh = new BendingMesh(quads);
            Matrix4f base = new Matrix4f().translate(3, 70, -2).rotateY(0.7F);
            double area = 0;
            for (ObjModel.Quad q : quads) area += area(new Vector3f[]{point(q.a()), point(q.b()), point(q.c()), point(q.d())});
            double rest = 0;
            for (Vector3f[] quad : draw(mesh, new PartPose(List.of(base, base), List.of(JOINT), 1))) rest += area(quad);
            check(Math.abs(rest - area) < 1e-3 * area, name + " changed at rest: " + area + " -> " + rest);

            // A joint hinged at the back of the limb, like an elbow.
            Matrix4f lower = new Matrix4f(base).translate(0, JOINT, 0.125F).rotateX(-1.4F).translate(0, -JOINT, -0.125F);
            List<Vector3f[]> bent = draw(mesh, new PartPose(List.of(base, lower), List.of(JOINT), 1)), still = draw(mesh, new PartPose(List.of(base, base), List.of(JOINT), 1));
            check(bent.size() == still.size(), name + " is cut differently when bent");
            Matrix4f back = new Matrix4f(base).invert();
            Map<String, Vector3f> moved = new HashMap<>();
            for (int i = 0; i < still.size(); i++) for (int corner = 0; corner < 4; corner++) {
                Vector3f at = still.get(i)[corner], to = bent.get(i)[corner], local = back.transformPosition(at, new Vector3f());
                // What touched at rest still touches.
                Vector3f same = moved.putIfAbsent(Float.floatToIntBits(at.x) + "," + Float.floatToIntBits(at.y) + "," + Float.floatToIntBits(at.z), to);
                check(same == null || same.distance(to) < 1e-4F, name + " tears at " + local);
                if (Math.abs(local.y - JOINT) > FLEX + 1e-4F) {
                    Vector3f rigid = (local.y < JOINT ? base : lower).transformPosition(local, new Vector3f());
                    check(rigid.distance(to) < 1e-3F, name + " is not rigid at " + local);
                }
            }
        }
        System.out.println("Bending mesh checks passed");
    }
    private static List<ObjModel.Quad> load(String name) throws Exception {
        try (var in = BendingMeshTest.class.getResourceAsStream("/assets/draconicnext/models/obj/armor/" + name + ".obj")) {
            List<ObjModel.Quad> quads = new ArrayList<>();
            for (ObjModel.Quad q : ObjModel.parse(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))).quads())
                quads.add(new ObjModel.Quad(place(q.a()), place(q.b()), place(q.c()), place(q.d())));
            return quads;
        }
    }
    /** Pixels to blocks and into the part frame, as {@code ArmorRenderer} fits the limb meshes. */
    private static ObjModel.Vertex place(ObjModel.Vertex v) {
        return new ObjModel.Vertex(-v.z() / 14, 0.65F - v.y() / 14, -v.x() / 14, v.u(), v.v(), -v.nz(), -v.ny(), -v.nx());
    }
    private static List<Vector3f[]> draw(BendingMesh mesh, PartPose pose) {
        List<Vector3f> corners = new ArrayList<>();
        VertexConsumer buffer = (VertexConsumer) Proxy.newProxyInstance(BendingMeshTest.class.getClassLoader(), new Class<?>[]{VertexConsumer.class}, (proxy, method, values) -> {
            if (!method.getName().equals("addVertex") || values.length != 11) throw new AssertionError("Unexpected " + method);
            corners.add(new Vector3f((float) values[0], (float) values[1], (float) values[2]));
            return null;
        });
        mesh.emit(pose, buffer, 0, 0, -1);
        check(!corners.isEmpty() && corners.size() % 4 == 0, corners.size() + " corners are not quads");
        List<Vector3f[]> quads = new ArrayList<>();
        for (int i = 0; i < corners.size(); i += 4) quads.add(corners.subList(i, i + 4).toArray(Vector3f[]::new));
        return quads;
    }
    private static Vector3f point(ObjModel.Vertex v) { return new Vector3f(v.x(), v.y(), v.z()); }
    private static double area(Vector3f[] q) { return triangle(q[0], q[1], q[2]) + triangle(q[0], q[2], q[3]); }
    private static double triangle(Vector3f a, Vector3f b, Vector3f c) { return new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a)).length() / 2; }
    private static void check(boolean passed, String message) { if (!passed) throw new AssertionError(message); }
}
