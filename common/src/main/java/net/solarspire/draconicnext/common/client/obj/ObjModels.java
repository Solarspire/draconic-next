package net.solarspire.draconicnext.common.client.obj;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;
import java.io.BufferedReader;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads and submits OBJ meshes. The cache is cleared on every client resource reload (registered in
 * {@code DEClientSetup}); renderers built during a reload should call {@link #load} directly.
 */
public final class ObjModels {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<Identifier, ObjModel> CACHE = new ConcurrentHashMap<>();
    private ObjModels() {}
    /** Cached mesh, e.g. {@code draconicnext:models/armor/draconic_body.obj}. */
    public static ObjModel get(Identifier location) { return CACHE.computeIfAbsent(location, id -> load(Minecraft.getInstance().getResourceManager(), id)); }
    public static void clear() { CACHE.clear(); }
    public static ObjModel load(ResourceManager resources, Identifier location) { return load(resources, location, true); }
    /** @param flipV true for meshes authored with V pointing up (block and effect meshes), false for item and armor meshes. */
    public static ObjModel load(ResourceManager resources, Identifier location, boolean flipV) {
        var resource = resources.getResource(location);
        if (resource.isEmpty()) { LOGGER.warn("Missing OBJ model {}", location); return ObjModel.EMPTY; }
        try (BufferedReader reader = resource.get().openAsReader()) { return ObjModel.parse(reader, flipV); }
        catch (Exception e) { LOGGER.error("Could not load OBJ model {}", location, e); return ObjModel.EMPTY; }
    }
    public static ObjModel load(Identifier location) { return load(Minecraft.getInstance().getResourceManager(), location); }
    public static ObjModel load(Identifier location, boolean flipV) { return load(Minecraft.getInstance().getResourceManager(), location, flipV); }

    public static void submit(PoseStack pose, OrderedSubmitNodeCollector collector, List<ObjModel.Quad> quads, RenderType type, int light, int overlay, int colour) {
        if (quads.isEmpty()) return;
        collector.submitCustomGeometry(pose, type, (matrix, buffer) -> emit(matrix, buffer, quads, light, overlay, colour));
    }
    public static void submit(PoseStack pose, OrderedSubmitNodeCollector collector, ObjModel model, RenderType type, int light, int overlay, int colour) {
        submit(pose, collector, model.quads(), type, light, overlay, colour);
    }
    public static void emit(PoseStack.Pose pose, VertexConsumer buffer, List<ObjModel.Quad> quads, int light, int overlay, int colour) {
        for (ObjModel.Quad quad : quads) {
            vertex(pose, buffer, quad.a(), light, overlay, colour); vertex(pose, buffer, quad.b(), light, overlay, colour);
            vertex(pose, buffer, quad.c(), light, overlay, colour); vertex(pose, buffer, quad.d(), light, overlay, colour);
        }
    }
    private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, ObjModel.Vertex v, int light, int overlay, int colour) {
        buffer.addVertex(pose, v.x(), v.y(), v.z()).setColor(colour).setUv(v.u(), v.v()).setOverlay(overlay).setLight(light).setNormal(pose, v.nx(), v.ny(), v.nz());
    }
}
