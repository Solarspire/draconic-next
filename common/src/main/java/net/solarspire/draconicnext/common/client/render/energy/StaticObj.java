package net.solarspire.draconicnext.common.client.render.energy;

import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.render.gpu.GpuMesh;
import net.solarspire.draconicnext.common.client.render.gpu.GpuMeshes;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.jspecify.annotations.Nullable;
import java.util.List;

/** OBJ quads that also exist as persistent GPU meshes, baked on first use: position and UV only. */
final class StaticObj {
    final List<ObjModel.Quad> quads;
    private final String label;
    private @Nullable GpuMesh single, doubled;

    StaticObj(String label, List<ObjModel.Quad> quads) {
        this.label = label;
        this.quads = quads;
    }

    /** Null when the mesh is empty or cannot be uploaded; {@code twice} holds every quad in both windings. */
    @Nullable GpuMesh mesh(boolean twice) {
        GpuMesh mesh = twice ? doubled : single;
        if (quads.isEmpty() || mesh != null && !mesh.isClosed()) return mesh;
        mesh = GpuMeshes.bake(label, DefaultVertexFormat.POSITION_TEX, null, buffer -> {
            for (ObjModel.Quad quad : quads) {
                vertex(buffer, quad.a()); vertex(buffer, quad.b()); vertex(buffer, quad.c()); vertex(buffer, quad.d());
                if (!twice) continue;
                vertex(buffer, quad.d()); vertex(buffer, quad.c()); vertex(buffer, quad.b()); vertex(buffer, quad.a());
            }
        });
        if (twice) doubled = mesh; else single = mesh;
        return mesh;
    }
    private static void vertex(VertexConsumer buffer, ObjModel.Vertex v) { buffer.addVertex(v.x(), v.y(), v.z()).setUv(v.u(), v.v()); }
}
