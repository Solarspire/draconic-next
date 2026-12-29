package net.solarspire.draconicnext.common.client.render.energy;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import net.solarspire.draconicnext.common.client.render.gpu.GpuDraw;
import net.solarspire.draconicnext.common.client.render.gpu.GpuMesh;
import net.solarspire.draconicnext.common.client.render.gpu.RenderPath;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared geometry for the energy network visuals, drawn as plain textured geometry:
 * {@link #opaque} (unlit, fullbright, depth-writing) and {@link #glow} (unlit, translucent, no depth write) use the
 * beacon beam pipelines, which apply no lighting, so vertex colours give fullbright colours. The crystal
 * body shader is {@code DEShaders.ENERGY_CRYSTAL} ({@link CrystalModels}).
 */
final class EnergyFx {
    static final int FULL_BRIGHT = 0xF000F0;
    static final String[] TIERS = {"basic", "wyvern", "draconic", "chaotic"};
    /** Beam textures per tier: termination glow in the left half, beam strip in the right half. */
    static final Identifier[] BEAM = new Identifier[4];
    static final Identifier CRYSTAL_BASE = texture("models/crystal_purple_transparent");
    static final Identifier PARTICLE_SHEET = texture("particle/particles");
    /** A smooth 128 px radial glow (white, alpha falloff), tinted per use. */
    static final Identifier SOFT_GLOW = texture("particle/crystal_glow");
    static final Identifier WHITE = texture("models/white");
    static {
        for (int tier = 0; tier < 4; tier++) {
            BEAM[tier] = texture("particle/energy_beam_" + TIERS[tier]);
        }
    }
    /** Crystal effect colours per tier: ice blue, wyvern violet, draconic amber, chaotic crimson. */
    static final float[] FX_R = {0.25F, 0.72F, 1.0F, 0.62F}, FX_G = {0.85F, 0.28F, 0.62F, 0.05F}, FX_B = {1F, 1F, 0.18F, 0.22F};

    private EnergyFx() {}
    static Identifier texture(String path) { return DraconicNext.id("textures/" + path + ".png"); }
    static RenderType opaque(Identifier texture) { return RenderTypes.beaconBeam(texture, false); }
    /** Not sorted: additive without depth writes, so the order of the faces does not show. */
    static RenderType glow(Identifier texture) { return RenderPath.old() ? DERenderTypes.glow(texture) : DERenderTypes.glowUnsorted(texture); }

    private static final Map<Identifier, GpuDraw.Type> STATIC_OPAQUE = new HashMap<>(), STATIC_GLOW = new HashMap<>();

    /** A full-bright opaque mesh in one tint, seen from both sides ({@link #opaque}). */
    static void submitOpaque(PoseStack pose, SubmitNodeCollector collector, StaticObj obj, Identifier texture, int colour) {
        GpuMesh mesh = RenderPath.gpu(collector) ? obj.mesh(false) : null;
        if (mesh != null) {
            new GpuDraw(STATIC_OPAQUE.computeIfAbsent(texture, id -> new GpuDraw.Type(DEShaders.TEXTURED_STATIC, id, false)), mesh,
                    new Matrix4f(pose.last().pose()), GpuDraw.colour(colour)).submit(collector);
        } else collector.submitCustomGeometry(pose, opaque(texture), (matrix, buffer) -> mesh(matrix, buffer, obj.quads, 0, 0, colour, FULL_BRIGHT, true));
    }
    /** An additive mesh in one tint ({@link #glow}). {@code doubleSided} draws every face twice, so twice as bright. */
    static void submitGlow(PoseStack pose, SubmitNodeCollector collector, StaticObj obj, Identifier texture, int colour, boolean doubleSided) {
        GpuMesh mesh = RenderPath.gpu(collector) ? obj.mesh(doubleSided) : null;
        if (mesh != null) {
            new GpuDraw(STATIC_GLOW.computeIfAbsent(texture, id -> new GpuDraw.Type(DEShaders.GLOW_STATIC, id, true)), mesh,
                    new Matrix4f(pose.last().pose()), GpuDraw.colour(colour)).submit(collector);
        } else collector.submitCustomGeometry(pose, glow(texture), (matrix, buffer) -> mesh(matrix, buffer, obj.quads, 0, 0, colour, FULL_BRIGHT, doubleSided));
    }
    /** Both lightmap coordinates set to {@code value} (0..240). */
    static int light(float value) { int v = Math.max(0, Math.min(240, (int) value)); return v | v << 16; }
    static int argb(float a, float r, float g, float b) {
        return channel(a) << 24 | channel(r) << 16 | channel(g) << 8 | channel(b);
    }
    private static int channel(float value) { return Math.max(0, Math.min(255, (int) (value * 255F + 0.5F))); }

    /** Reused between vertices; geometry is only written on the render thread. */
    private static final Vector3f POSITION = new Vector3f(), NORMAL = new Vector3f();
    static void vertex(PoseStack.Pose pose, VertexConsumer buffer, float x, float y, float z, float u, float v, int colour, int light, float nx, float ny, float nz) {
        Vector3f p = pose.pose().transformPosition(x, y, z, POSITION), n = pose.transformNormal(nx, ny, nz, NORMAL);
        buffer.addVertex(p.x, p.y, p.z, colour, u, v, OverlayTexture.NO_OVERLAY, light, n.x, n.y, n.z);
    }
    /** A vertex of the glow types, whose format has no normal. */
    private static void glowVertex(PoseStack.Pose pose, VertexConsumer buffer, float x, float y, float z, float u, float v, int colour) {
        Vector3f p = pose.pose().transformPosition(x, y, z, POSITION);
        buffer.addVertex(p.x, p.y, p.z, colour, u, v, OverlayTexture.NO_OVERLAY, FULL_BRIGHT, 0, 1, 0);
    }

    /** OBJ quads with a UV scroll; double-sided so asset winding and mirrored transforms never cull the mesh away. */
    static void mesh(PoseStack.Pose pose, VertexConsumer buffer, List<ObjModel.Quad> quads, float du, float dv, int colour, int light, boolean doubleSided) {
        for (ObjModel.Quad quad : quads) {
            corner(pose, buffer, quad.a(), du, dv, colour, light, 1);
            corner(pose, buffer, quad.b(), du, dv, colour, light, 1);
            corner(pose, buffer, quad.c(), du, dv, colour, light, 1);
            corner(pose, buffer, quad.d(), du, dv, colour, light, 1);
            if (!doubleSided) continue;
            corner(pose, buffer, quad.d(), du, dv, colour, light, -1);
            corner(pose, buffer, quad.c(), du, dv, colour, light, -1);
            corner(pose, buffer, quad.b(), du, dv, colour, light, -1);
            corner(pose, buffer, quad.a(), du, dv, colour, light, -1);
        }
    }
    private static void corner(PoseStack.Pose pose, VertexConsumer buffer, ObjModel.Vertex v, float du, float dv, int colour, int light, int side) {
        vertex(pose, buffer, v.x(), v.y(), v.z(), v.u() + du, v.v() + dv, colour, light, v.nx() * side, v.ny() * side, v.nz() * side);
    }

    /** The corners of a camera-facing sprite of half size 1, the same for every sprite of a frame. */
    static final class Billboard {
        private final float[] corners = new float[12];
        Billboard(Quaternionf camera) {
            Vector3f corner = new Vector3f();
            for (int i = 0; i < 4; i++) {
                corner.set(i < 2 ? 1 : -1, i == 1 || i == 2 ? 1 : -1, 0).rotate(camera);
                corners[i * 3] = corner.x;
                corners[i * 3 + 1] = corner.y;
                corners[i * 3 + 2] = corner.z;
            }
        }
        /**
         * The sprite centred at (x, y, z) in pose space. The back side comes too, so a flipped camera basis (mirrored
         * views) still shows the sprite; the glow types do not cull, so both sides add up and set its brightness.
         */
        void draw(PoseStack.Pose pose, VertexConsumer buffer, float x, float y, float z, float size, float u0, float v0, float u1, float v1, int colour) {
            for (int n = 0; n < 8; n++) {
                int i = n < 4 ? n : 7 - n;
                glowVertex(pose, buffer, corners[i * 3] * size + x, corners[i * 3 + 1] * size + y, corners[i * 3 + 2] * size + z,
                        i < 2 ? u1 : u0, i == 1 || i == 2 ? v0 : v1, colour);
            }
        }
    }

    private static final float[] BEAM_COS = new float[3], BEAM_SIN = new float[3];
    static {
        for (int i = 0; i < 3; i++) {
            BEAM_COS[i] = (float) Math.cos(i * Math.PI / 3);
            BEAM_SIN[i] = (float) Math.sin(i * Math.PI / 3);
        }
    }
    private static final Vector3f DIRECTION = new Vector3f(), PLANE_A = new Vector3f(), PLANE_B = new Vector3f();

    /**
     * Energy beam: three planes at 60 degree steps around the source-target axis using the beam strip (u 0.5..1,
     * v scrolling at {@code -time / 12}, repeating every 4 blocks), with optional camera-facing glows at either end.
     * Every plane is drawn twice (both windings), which sets its brightness.
     */
    static void beam(PoseStack.Pose pose, VertexConsumer buffer, Billboard billboard, Vector3f source, Vector3f target, float scale,
                     boolean terminateSource, boolean terminateTarget, float time, int colour) {
        Vector3f dir = DIRECTION.set(source).sub(target);
        float length = dir.length();
        if (length < 1.0E-4F) return;
        dir.div(length);
        Vector3f planeA = (Math.abs(dir.y) < 0.99F ? PLANE_A.set(dir).cross(0, 1, 0) : PLANE_A.set(dir).cross(1, 0, 0)).normalize();
        Vector3f planeB = PLANE_B.set(dir).cross(planeA).normalize();
        float scroll = time / -12F, end = 0.25F * length + scroll;
        for (int i = 0; i < 3; i++) {
            float c = BEAM_COS[i], s = BEAM_SIN[i];
            float ox = (planeA.x * c + planeB.x * s) * scale, oy = (planeA.y * c + planeB.y * s) * scale, oz = (planeA.z * c + planeB.z * s) * scale;
            for (int n = 0; n < 8; n++) {
                int corner = n < 4 ? n : 7 - n;
                boolean far = corner == 1 || corner == 2;
                int side = corner < 2 ? 1 : -1;
                Vector3f at = far ? target : source;
                glowVertex(pose, buffer, at.x + ox * side, at.y + oy * side, at.z + oz * side, corner < 2 ? 0.5F : 1, far ? end : scroll, colour);
            }
        }
        if (terminateSource) billboard.draw(pose, buffer, source.x, source.y, source.z, scale * 2.4F, 0, 0, 0.5F, 0.5F, colour);
        if (terminateTarget) billboard.draw(pose, buffer, target.x, target.y, target.z, scale * 2.4F, 0, 0, 0.5F, 0.5F, colour);
    }
}
