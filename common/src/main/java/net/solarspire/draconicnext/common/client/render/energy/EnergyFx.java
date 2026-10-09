package net.solarspire.draconicnext.common.client.render.energy;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.List;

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
    static RenderType glow(Identifier texture) { return DERenderTypes.glow(texture); }
    /** Both lightmap coordinates set to {@code value} (0..240). */
    static int light(float value) { int v = Math.max(0, Math.min(240, (int) value)); return v | v << 16; }
    static int argb(float a, float r, float g, float b) {
        return channel(a) << 24 | channel(r) << 16 | channel(g) << 8 | channel(b);
    }
    private static int channel(float value) { return Math.max(0, Math.min(255, (int) (value * 255F + 0.5F))); }

    static void vertex(PoseStack.Pose pose, VertexConsumer buffer, float x, float y, float z, float u, float v, int colour, int light, float nx, float ny, float nz) {
        buffer.addVertex(pose, x, y, z).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }

    /** OBJ quads with a UV scroll; double-sided so asset winding and mirrored transforms never cull the mesh away. */
    static void mesh(PoseStack.Pose pose, VertexConsumer buffer, List<ObjModel.Quad> quads, float du, float dv, int colour, int light, boolean doubleSided) {
        for (ObjModel.Quad quad : quads) {
            ObjModel.Vertex[] corners = {quad.a(), quad.b(), quad.c(), quad.d()};
            for (ObjModel.Vertex v : corners) vertex(pose, buffer, v.x(), v.y(), v.z(), v.u() + du, v.v() + dv, colour, light, v.nx(), v.ny(), v.nz());
            if (!doubleSided) continue;
            for (int i = 3; i >= 0; i--) {
                ObjModel.Vertex v = corners[i];
                vertex(pose, buffer, v.x(), v.y(), v.z(), v.u() + du, v.v() + dv, colour, light, -v.nx(), -v.ny(), -v.nz());
            }
        }
    }

    /** A double-sided quad from four corners in pose space. */
    static void quad(PoseStack.Pose pose, VertexConsumer buffer, Vector3f a, Vector3f b, Vector3f c, Vector3f d,
                     float u0, float v0, float u1, float v1, int colour, int light) {
        vertex(pose, buffer, a.x, a.y, a.z, u0, v0, colour, light, 0, 1, 0);
        vertex(pose, buffer, b.x, b.y, b.z, u0, v1, colour, light, 0, 1, 0);
        vertex(pose, buffer, c.x, c.y, c.z, u1, v1, colour, light, 0, 1, 0);
        vertex(pose, buffer, d.x, d.y, d.z, u1, v0, colour, light, 0, 1, 0);
        vertex(pose, buffer, d.x, d.y, d.z, u1, v0, colour, light, 0, 1, 0);
        vertex(pose, buffer, c.x, c.y, c.z, u1, v1, colour, light, 0, 1, 0);
        vertex(pose, buffer, b.x, b.y, b.z, u0, v1, colour, light, 0, 1, 0);
        vertex(pose, buffer, a.x, a.y, a.z, u0, v0, colour, light, 0, 1, 0);
    }

    /** Camera-facing sprite centred at (x, y, z) in pose space. */
    static void billboard(PoseStack.Pose pose, VertexConsumer buffer, Quaternionf camera, float x, float y, float z, float size,
                          float u0, float v0, float u1, float v1, int colour) {
        Vector3f[] corners = {new Vector3f(1, -1, 0), new Vector3f(1, 1, 0), new Vector3f(-1, 1, 0), new Vector3f(-1, -1, 0)};
        for (Vector3f corner : corners) corner.rotate(camera).mul(size).add(x, y, z);
        vertex(pose, buffer, corners[0].x, corners[0].y, corners[0].z, u1, v1, colour, FULL_BRIGHT, 0, 1, 0);
        vertex(pose, buffer, corners[1].x, corners[1].y, corners[1].z, u1, v0, colour, FULL_BRIGHT, 0, 1, 0);
        vertex(pose, buffer, corners[2].x, corners[2].y, corners[2].z, u0, v0, colour, FULL_BRIGHT, 0, 1, 0);
        vertex(pose, buffer, corners[3].x, corners[3].y, corners[3].z, u0, v1, colour, FULL_BRIGHT, 0, 1, 0);
        // Back side, so a flipped camera basis (mirrored views) still shows the sprite.
        vertex(pose, buffer, corners[3].x, corners[3].y, corners[3].z, u0, v1, colour, FULL_BRIGHT, 0, 1, 0);
        vertex(pose, buffer, corners[2].x, corners[2].y, corners[2].z, u0, v0, colour, FULL_BRIGHT, 0, 1, 0);
        vertex(pose, buffer, corners[1].x, corners[1].y, corners[1].z, u1, v0, colour, FULL_BRIGHT, 0, 1, 0);
        vertex(pose, buffer, corners[0].x, corners[0].y, corners[0].z, u1, v1, colour, FULL_BRIGHT, 0, 1, 0);
    }

    /**
     * Energy beam: three planes at 60 degree steps around the source-target axis using the beam strip (u 0.5..1,
     * v scrolling at {@code -time / 12}, repeating every 4 blocks), with optional camera-facing glows at either end.
     */
    static void beam(PoseStack.Pose pose, VertexConsumer buffer, Quaternionf camera, Vector3f source, Vector3f target, float scale,
                     boolean terminateSource, boolean terminateTarget, float time, int colour) {
        Vector3f dir = new Vector3f(source).sub(target);
        float length = dir.length();
        if (length < 1.0E-4F) return;
        dir.div(length);
        Vector3f planeA = Math.abs(dir.y) < 0.99F ? new Vector3f(dir).cross(0, 1, 0).normalize() : new Vector3f(dir).cross(1, 0, 0).normalize();
        Vector3f planeB = new Vector3f(dir).cross(planeA).normalize();
        float repeat = 0.25F * length, scroll = time / -12F;
        for (int i = 0; i < 3; i++) {
            double angle = i * Math.PI / 3;
            Vector3f offset = new Vector3f(planeA).mul((float) Math.cos(angle)).add(new Vector3f(planeB).mul((float) Math.sin(angle))).mul(scale);
            quad(pose, buffer, new Vector3f(source).add(offset), new Vector3f(target).add(offset),
                    new Vector3f(target).sub(offset), new Vector3f(source).sub(offset), 0.5F, scroll, 1.0F, repeat + scroll, colour, FULL_BRIGHT);
        }
        if (terminateSource) billboard(pose, buffer, camera, source.x, source.y, source.z, scale * 2.4F, 0, 0, 0.5F, 0.5F, colour);
        if (terminateTarget) billboard(pose, buffer, camera, target.x, target.y, target.z, scale * 2.4F, 0, 0, 0.5F, 0.5F, colour);
    }
}
