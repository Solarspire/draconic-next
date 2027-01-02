package net.solarspire.draconicnext.common.reactor.client;

import net.solarspire.draconicnext.api.reactor.ReactorController;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.GuiMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import java.util.List;

/**
 * Geometry helpers for the reactor effects. With shaders on, the reactor shaders ({@code reactor.fsh},
 * {@code reactor_shield.fsh}, {@code reactor_beam_*.fsh}, {@code explosion_*.fsh}, docs/next/visuals.md) run through
 * the {@link DEShaders} pipelines; with shaders off textured fallbacks are drawn instead. The colour helpers remain for
 * the non-shader reactor GUI preview.
 */
public final class ReactorRendering {
    public static final Identifier CORE_MESH = DraconicNext.id("models/obj/block/obj_models/reactor_core.obj");
    /** Flat white, for the explosion haze. */
    public static final Identifier WHITE_TEXTURE = DraconicNext.id("textures/models/white.png");
    public static final RenderType HAZE = DERenderTypes.translucentBeam(WHITE_TEXTURE);
    /** Non-shader looks: the reactor core and shield textures and the particle beam strips. */
    static final RenderType CORE_FALLBACK = RenderTypes.beaconBeam(DraconicNext.id("textures/models/reactor_core_heat.png"), false);
    static final RenderType SHIELD_FALLBACK = DERenderTypes.translucentBeam(DraconicNext.id("textures/models/reactor_shield.png"));
    static final RenderType BEAM_FALLBACK = DERenderTypes.additive(DraconicNext.id("textures/particle/reactor_beam.png"));
    static final Identifier HALO = DraconicNext.id("textures/particle/crystal_glow.png");
    static final RenderType ENERGY_BEAM_FALLBACK = DERenderTypes.additive(DraconicNext.id("textures/particle/reactor_energy_beam.png"));

    /** Shader noise periods (in shader time units) used to wrap the clocks without a seam. */
    static final double CORE_PERIOD = 100, SHIELD_PERIOD = 1500, BEAM_PERIOD = 20, EXPLOSION_PERIOD = 100;
    /** The containment corona's sphere relative to the core ({@code reactor_shield.fsh} assumes this ratio). */
    public static final float SHIELD_SCALE = 1.2F;
    /** Shader beam tube resolution: sides around (u = side / sides exactly) and segments along. */
    private static final int BEAM_SIDES = 32, BEAM_SEGMENTS = 10;

    private ReactorRendering() {}

    /** {@code reactor.fsh} heat: core temperature in thousands of degrees C (blue plasma in normal running, violet then red as it overheats). */
    public static float coreHeat(double temperature) {
        return (float) Math.max(0, temperature / 1000);
    }
    /** {@code reactor.fsh} unrest: stress shakes the plasma up, a lost core churns at full strength. */
    public static float coreUnrest(double stress, boolean critical) {
        return critical ? 1 : (float) Math.clamp(stress, 0, 1) * 0.6F;
    }
    /**
     * Non-shader preview tint level (0 to 1.3) from core heat on the heat gauge scale: a dull ember while priming,
     * orange in normal operation and white-hot as it approaches the top of the gauge.
     */
    public static float heatGlow(double temperature) {
        double share = Math.clamp(temperature / ReactorController.HEAT_DISPLAY_MAX, 0, 1);
        return (float) (1.3 * Math.pow(share, 0.75));
    }
    /**
     * Containment shell shader power: brighter and bluer with a fuller field, fading out as the shell animation stalls
     * (empty or flickering field); a failed field is a faint red haze.
     */
    public static float shellPower(float field, float shellState, boolean failed) {
        if (failed) return 0.05F;
        return 0.15F + 0.6F * Math.clamp(field, 0, 1) - (1 - shellState);
    }
    /** Non-shader core tint on the grey {@link #CORE_FALLBACK}: the colour bands of {@code reactor.fsh}. */
    static int plainCoreColour(float heat, float unrest, float collapse) {
        float awake = smoothstep(0.05F, 1.5F, heat), hot = smoothstep(6, 8.5F, heat), critical = Math.max(smoothstep(8.5F, 11, heat), unrest * unrest);
        float[] colour = {0.14F, 0.2F, 0.32F};
        mix(colour, awake, Mth.lerp(critical, Mth.lerp(hot, 0.12F, 0.66F), 1), Mth.lerp(critical, Mth.lerp(hot, 0.48F, 0.46F), 0.4F), Mth.lerp(critical, 1, 0.08F));
        mix(colour, smoothstep(0.3F, 0.9F, collapse), 0.82F, 0.9F, 1);
        return ARGB.colorFromFloat(1, colour[0], colour[1], colour[2]);
    }
    private static void mix(float[] colour, float share, float r, float g, float b) {
        colour[0] = Mth.lerp(share, colour[0], r); colour[1] = Mth.lerp(share, colour[1], g); colour[2] = Mth.lerp(share, colour[2], b);
    }
    private static float smoothstep(float from, float to, float value) {
        float t = Math.clamp((value - from) / (to - from), 0, 1);
        return t * t * (3 - 2 * t);
    }
    /** Non-shader core preview tint (brightness, brightness^2 * 0.4i, brightness^3 * 0.15i). */
    public static int coreColour(float intensity) {
        float cap = Math.clamp(intensity, 0, 1), b = 0.55F + Math.max(0, intensity);
        return ARGB.colorFromFloat(1, Math.min(1, b), Math.min(1, b * b * 0.4F * cap), Math.min(1, b * b * b * 0.15F * cap));
    }
    /** White-hot spots layered over the core once its glow passes 0.3. */
    public static int coreGlowColour(float intensity) {
        return ARGB.colorFromFloat(Math.clamp((intensity - 0.3F) * 0.6F, 0, 0.7F), 1, 0.85F, 0.55F);
    }
    /** Non-shader shell preview tint: red and faint when weak, opaque cyan at full power. */
    public static int shieldColour(float power) {
        float brightness = 2.2F - Math.min(1, power * 3), po = Math.max(brightness, 0.8F);
        float r = po * (0.5F - power * 2), g = po * po * power, b = po * po * po * power * 2;
        return ARGB.colorFromFloat(Math.clamp(2.3F - brightness, 0.15F, 0.85F), Math.clamp(r, 0, 1), Math.clamp(g, 0, 1), Math.clamp(b, 0, 1));
    }

    /**
     * Emits a mesh for the fallback textures (entity/beacon formats). The core sphere mesh is wound inwards, so
     * each quad is reversed to face out; {@code doubleSided} also emits the original winding.
     */
    public static void mesh(PoseStack.Pose pose, VertexConsumer buffer, List<ObjModel.Quad> quads, float uScale, int colour, boolean doubleSided) {
        for (ObjModel.Quad quad : quads) {
            vertex(pose, buffer, quad.a(), uScale, colour); vertex(pose, buffer, quad.d(), uScale, colour);
            vertex(pose, buffer, quad.c(), uScale, colour); vertex(pose, buffer, quad.b(), uScale, colour);
            if (doubleSided) {
                vertex(pose, buffer, quad.a(), uScale, colour); vertex(pose, buffer, quad.b(), uScale, colour);
                vertex(pose, buffer, quad.c(), uScale, colour); vertex(pose, buffer, quad.d(), uScale, colour);
            }
        }
    }
    private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, ObjModel.Vertex v, float uScale, int colour) {
        buffer.addVertex(pose, v.x(), v.y(), v.z()).setColor(colour).setUv(v.u() * uScale, v.v()).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, -v.nx(), -v.ny(), -v.nz());
    }
    /**
     * A UV sphere of radius 0.5 laid out like {@link #CORE_MESH} (poles on Y, v 0 at the bottom pole to 1 at the top, u
     * round from +Z toward -X) with {@code segments} around and {@code rings} pole to pole. The detonation's flattened
     * shapes are hundreds of blocks wide, where the 22-sided core mesh shows long straight facet edges.
     */
    public static List<ObjModel.Quad> uvSphere(int segments, int rings) {
        List<ObjModel.Quad> quads = new java.util.ArrayList<>(segments * rings);
        for (int ring = 0; ring < rings; ring++) {
            float v0 = ring / (float) rings, v1 = (ring + 1) / (float) rings;
            for (int segment = 0; segment < segments; segment++) {
                float u0 = segment / (float) segments, u1 = (segment + 1) / (float) segments;
                quads.add(new ObjModel.Quad(sphereVertex(u0, v0), sphereVertex(u1, v0), sphereVertex(u1, v1), sphereVertex(u0, v1)));
            }
        }
        return java.util.List.copyOf(quads);
    }
    private static ObjModel.Vertex sphereVertex(float u, float v) {
        double polar = Math.PI * v, around = Math.PI * 2 * u;
        float y = (float) -Math.cos(polar), ring = (float) Math.sin(polar);
        float x = (float) -Math.sin(around) * ring, z = (float) Math.cos(around) * ring;
        return new ObjModel.Vertex(x * 0.5F, y * 0.5F, z * 0.5F, u, v, x, y, z);
    }

    /** Submits the sphere with a fallback texture at the mesh texture coordinates. */
    public static void submitMesh(PoseStack pose, SubmitNodeCollector collector, RenderType type, List<ObjModel.Quad> quads, float uScale, int colour, boolean doubleSided) {
        if (quads.isEmpty() || ARGB.alpha(colour) == 0) return;
        collector.submitCustomGeometry(pose, type, (matrix, buffer) -> mesh(matrix, buffer, quads, uScale, colour, doubleSided));
    }

    /**
     * Submits the sphere through a {@link DEShaders} effect type with the mesh texture coordinates, smooth radial normals
     * (for formats that carry them) and the shader parameters {@code (p0, p1, p2)}; quads face outward, plus the inward winding when
     * {@code doubleSided}.
     */
    public static void submitShaderMesh(PoseStack pose, SubmitNodeCollector collector, RenderType type, List<ObjModel.Quad> quads,
            float p0, float p1, float p2, boolean doubleSided) {
        submitShaderMesh(pose, collector, type, quads, p0, p1, p2, -1, doubleSided);
    }
    /** As above with a vertex colour (the world reactor core reads its collapse from the green channel). */
    public static void submitShaderMesh(PoseStack pose, SubmitNodeCollector collector, RenderType type, List<ObjModel.Quad> quads,
            float p0, float p1, float p2, int colour, boolean doubleSided) {
        if (quads.isEmpty()) return;
        collector.submitCustomGeometry(pose, type, (matrix, buffer) -> {
            for (ObjModel.Quad quad : quads) {
                shaderVertex(matrix, buffer, quad.a(), p0, p1, p2, colour); shaderVertex(matrix, buffer, quad.d(), p0, p1, p2, colour);
                shaderVertex(matrix, buffer, quad.c(), p0, p1, p2, colour); shaderVertex(matrix, buffer, quad.b(), p0, p1, p2, colour);
                if (!doubleSided) continue;
                shaderVertex(matrix, buffer, quad.a(), p0, p1, p2, colour); shaderVertex(matrix, buffer, quad.b(), p0, p1, p2, colour);
                shaderVertex(matrix, buffer, quad.c(), p0, p1, p2, colour); shaderVertex(matrix, buffer, quad.d(), p0, p1, p2, colour);
            }
        });
    }
    /** The mesh's own normals are per face; the radial direction gives the smooth sphere normal the limb terms need. */
    private static void shaderVertex(PoseStack.Pose pose, VertexConsumer buffer, ObjModel.Vertex v, float p0, float p1, float p2, int colour) {
        float length = Mth.sqrt(v.x() * v.x() + v.y() * v.y() + v.z() * v.z()), scale = length > 1.0E-6F ? 1 / length : 0;
        DEShaders.params(buffer.addVertex(pose, v.x(), v.y(), v.z()).setColor(colour).setUv(v.u(), v.v())
                .setNormal(pose, v.x() * scale, v.y() * scale, v.z() * scale), p0, p1, p2);
    }

    /**
     * The sphere drawn into a GUI at {@code (cx, cy)} with the given radius,
     * turned {@code rotation} radians about the vertical axis. Only the hemisphere facing the viewer is emitted, so the
     * flat GUI draw needs no depth buffer. GUI y points down. Vertex red carries how squarely each vertex faces the
     * viewer (the GUI pipelines have no normals; the reactor shaders read it for their limb and corona terms).
     */
    public static void guiSphere(GuiMesh.Builder mesh, List<ObjModel.Quad> quads, float cx, float cy, float radius, float rotation) {
        float cos = Mth.cos(rotation), sin = Mth.sin(rotation), scale = radius * 2;
        for (ObjModel.Quad quad : quads) {
            ObjModel.Vertex[] corners = {quad.a(), quad.d(), quad.c(), quad.b()};
            float depth = 0;
            for (ObjModel.Vertex v : corners) depth += -v.x() * sin + v.z() * cos;
            if (depth <= 0) continue;
            for (ObjModel.Vertex v : corners) {
                float x = v.x() * cos + v.z() * sin, facing = Math.clamp((-v.x() * sin + v.z() * cos) * 2, 0, 1);
                mesh.vertex(cx + x * scale, cy + v.y() * scale, v.u(), v.v(), ARGB.colorFromFloat(1, facing, 1, 1));
            }
        }
    }

    /**
     * A closed cone for the {@code reactor_beam_*} shaders ({@code de_reactor_beam.glsl}): from {@code (sx, sy, sz)} along
     * {@code facing} for {@code length} blocks, its radius growing linearly from {@code startRadius} to {@code endRadius}.
     * {@value #BEAM_SIDES} sides with u = side / sides exactly (the last column shares the first column's positions at
     * u = 1, so periodic shader terms close without a seam) and {@value #BEAM_SEGMENTS} segments along it. v = blocks from
     * the start, vertex red = fraction of the length, vertex green = {@code coreFade} (the fraction of the length at the
     * core end over which the beam dissolves; 0 = none), normal = the cone's outward surface normal. Emitted once; the
     * pipelines draw both faces.
     */
    public static void shaderBeam(PoseStack.Pose pose, VertexConsumer buffer, float sx, float sy, float sz, Direction facing, float startRadius,
            float endRadius, float length, float time, float power, float startup, float coreFade) {
        if (length <= 0) return;
        float fade = Math.clamp(coreFade, 0, 1);
        float[] a = perpendicular(facing.getAxis(), true), b = perpendicular(facing.getAxis(), false);
        float fx = facing.getStepX(), fy = facing.getStepY(), fz = facing.getStepZ();
        float slope = (endRadius - startRadius) / length, normalScale = Mth.invSqrt(1 + slope * slope);
        float[] sin = new float[BEAM_SIDES + 1], cos = new float[BEAM_SIDES + 1];
        for (int i = 0; i <= BEAM_SIDES; i++) {
            float angle = (i % BEAM_SIDES) * Mth.TWO_PI / BEAM_SIDES;
            sin[i] = Mth.sin(angle);
            cos[i] = Mth.cos(angle);
        }
        int[] sideOf = {0, 0, 1, 1}, ringOf = {0, 1, 1, 0};
        for (int k = 0; k < BEAM_SEGMENTS; k++) {
            for (int i = 0; i < BEAM_SIDES; i++) {
                for (int corner = 0; corner < 4; corner++) {
                    int side = i + sideOf[corner];
                    float d = length * (k + ringOf[corner]) / BEAM_SEGMENTS, r = startRadius + slope * d;
                    float rx = sin[side] * a[0] + cos[side] * b[0], ry = sin[side] * a[1] + cos[side] * b[1], rz = sin[side] * a[2] + cos[side] * b[2];
                    buffer.addVertex(pose, sx + fx * d + rx * r, sy + fy * d + ry * r, sz + fz * d + rz * r)
                            .setColor(ARGB.colorFromFloat(1, d / length, fade, 0)).setUv((float) side / BEAM_SIDES, d)
                            .setNormal(pose, (rx - fx * slope) * normalScale, (ry - fy * slope) * normalScale, (rz - fz * slope) * normalScale);
                    DEShaders.params(buffer, time, power, startup);
                }
            }
        }
    }

    /**
     * {@code ReactorBeamFX.renderBeam} (beams without shaders): the same tube with a scrolling particle strip, additive,
     * alpha {@code nearAlpha} at the start and {@code farAlpha} at the end.
     */
    public static void textureBeam(PoseStack.Pose pose, VertexConsumer buffer, float sx, float sy, float sz, Direction facing, float startWidth, float endWidth,
            float length, float vStart, int rgb, float nearAlpha, float farAlpha) {
        int near = premultiplied(rgb, nearAlpha), far = premultiplied(rgb, farAlpha);
        tube(sx, sy, sz, facing, startWidth, endWidth, length, (nearRing, farRing, i, a, b) -> {
            float u0 = i / 16F, u1 = (i + 1) / 16F;
            float[][] quad = {nearRing[i], farRing[i], farRing[i + 1], nearRing[i + 1]};
            float[] u = {u0, u0, u1, u1}, v = {vStart, vStart + 0.1F, vStart + 0.1F, vStart};
            int[] c = {near, far, far, near};
            for (int pass = 0; pass < 2; pass++) for (int k = 0; k < 4; k++) {
                int j = pass == 0 ? k : 3 - k;
                buffer.addVertex(pose, quad[j][0], quad[j][1], quad[j][2]).setColor(c[j]).setUv(u[j], v[j]).setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
            }
        });
    }
    private static int premultiplied(int rgb, float alpha) {
        alpha = Math.clamp(alpha, 0, 1);
        return 0xFF000000 | (int) (ARGB.red(rgb) * alpha) << 16 | (int) (ARGB.green(rgb) * alpha) << 8 | (int) (ARGB.blue(rgb) * alpha);
    }

    @FunctionalInterface private interface Segment { void emit(float[][] near, float[][] far, int i, float[] a, float[] b); }
    /** A closed 16 sided tube; ring index 16 repeats ring 0, so u = i / 16 runs 0..1 around it. */
    private static void tube(float sx, float sy, float sz, Direction facing, float startWidth, float endWidth, float length, Segment segment) {
        float[] a = perpendicular(facing.getAxis(), true), b = perpendicular(facing.getAxis(), false);
        float fx = facing.getStepX() * length, fy = facing.getStepY() * length, fz = facing.getStepZ() * length;
        int sides = 16;
        float[][] near = new float[sides + 1][], far = new float[sides + 1][];
        for (int i = 0; i <= sides; i++) {
            float angle = (i % sides) * Mth.TWO_PI / sides, sin = Mth.sin(angle), cos = Mth.cos(angle);
            near[i] = ring(sx, sy, sz, a, b, sin, cos, startWidth);
            far[i] = ring(sx + fx, sy + fy, sz + fz, a, b, sin, cos, endWidth);
        }
        for (int i = 0; i < sides; i++) segment.emit(near, far, i, a, b);
    }
    private static float[] perpendicular(Direction.Axis axis, boolean first) {
        // Vec3D.radialOffset: the sine and cosine offsets on the two axes other than the beam axis.
        return switch (axis) {
            case X -> first ? new float[]{0, 1, 0} : new float[]{0, 0, 1};
            case Y -> first ? new float[]{1, 0, 0} : new float[]{0, 0, 1};
            case Z -> first ? new float[]{1, 0, 0} : new float[]{0, 1, 0};
        };
    }
    private static float[] ring(float x, float y, float z, float[] a, float[] b, float sin, float cos, float width) {
        return new float[]{x + (sin * a[0] + cos * b[0]) * width, y + (sin * a[1] + cos * b[1]) * width, z + (sin * a[2] + cos * b[2]) * width};
    }
}
