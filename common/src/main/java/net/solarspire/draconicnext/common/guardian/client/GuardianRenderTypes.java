package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.particle.DEParticleLayers;
import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;

/**
 * Render types for the guardian's additive effects ({@link DERenderTypes}, drawn after translucent terrain):
 * <ul>
 *   <li>{@link #additive(Identifier)}: textured, fullbright, unculled, {@code ONE, ONE} ({@code energy_swirl} pipeline);
 *   colours are pre-multiplied by alpha for {@code SRC_ALPHA, ONE} style beams and glow passes.</li>
 *   <li>{@link #additiveColor()}: untextured position/colour quads, {@code SRC_ALPHA, ONE} ({@code lightning} pipeline);
 *   culled, so callers emit both windings ({@link #quad2}).</li>
 * </ul>
 */
public final class GuardianRenderTypes {
    /** Additive particle pipeline for the DE particle sheet; built from public parts only. */
    private static final RenderPipeline ADDITIVE_PARTICLE_PIPELINE = DEShaders.translucent(() -> RenderPipeline.builder()
            .withLocation(DraconicNext.id("pipeline/guardian_additive_particle"))
            .withBindGroupLayout(BindGroupLayouts.GLOBALS)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION).withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withBindGroupLayout(BindGroupLayouts.FOG)
            .withVertexShader("core/particle")
            .withFragmentShader("core/particle")
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER2)
            .withVertexBinding(0, DefaultVertexFormat.PARTICLE)
            .withPrimitiveTopology(PrimitiveTopology.QUADS), BlendFunction.LIGHTNING,
            new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false));

    public static final SingleQuadParticle.Layer ADDITIVE_PARTICLES = DEParticleLayers.layer(TextureAtlas.LOCATION_PARTICLES,
            ADDITIVE_PARTICLE_PIPELINE);

    private GuardianRenderTypes() {}

    public static RenderType additive(Identifier texture) {
        return DERenderTypes.additive(texture);
    }

    public static RenderType additiveColor() { return DERenderTypes.additiveColor(); }


    /** ARGB with the colour channels multiplied by alpha (for {@code ONE, ONE} blending). */
    public static int premultiplied(float r, float g, float b, float a) {
        a = Math.max(0F, Math.min(1F, a));
        return 0xFF000000 | (int) (Math.max(0F, Math.min(1F, r)) * a * 255F) << 16 | (int) (Math.max(0F, Math.min(1F, g)) * a * 255F) << 8
                | (int) (Math.max(0F, Math.min(1F, b)) * a * 255F);
    }

    public static int argb(float r, float g, float b, float a) {
        return (int) (Math.max(0F, Math.min(1F, a)) * 255F) << 24 | (int) (Math.max(0F, Math.min(1F, r)) * 255F) << 16
                | (int) (Math.max(0F, Math.min(1F, g)) * 255F) << 8 | (int) (Math.max(0F, Math.min(1F, b)) * 255F);
    }

    /** Double sided position/colour quad (for the culled {@link #additiveColor()} type). */
    public static void quad2(VertexConsumer buffer, PoseStack.Pose pose, float ax, float ay, float az, int ca, float bx, float by, float bz, int cb,
            float cx, float cy, float cz, int cc, float dx, float dy, float dz, int cd) {
        buffer.addVertex(pose, ax, ay, az).setColor(ca);
        buffer.addVertex(pose, bx, by, bz).setColor(cb);
        buffer.addVertex(pose, cx, cy, cz).setColor(cc);
        buffer.addVertex(pose, dx, dy, dz).setColor(cd);
        buffer.addVertex(pose, dx, dy, dz).setColor(cd);
        buffer.addVertex(pose, cx, cy, cz).setColor(cc);
        buffer.addVertex(pose, bx, by, bz).setColor(cb);
        buffer.addVertex(pose, ax, ay, az).setColor(ca);
    }

    /** Fullbright entity-format vertex for the textured effect types. */
    public static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, float u, float v, int color) {
        buffer.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT)
                .setNormal(pose, 0F, 1F, 0F);
    }

    /**
     * A ten sided flared tube from {@code (0,0,0)} (radius {@code width * 0.35}) to {@code (0,0,length)} (radius
     * {@code width}), drawn in the pose's local frame with scrolling V.
     */
    public static void tube(VertexConsumer buffer, PoseStack.Pose pose, float width, float length, float vStart, float vEnd, int startColor, int endColor) {
        int sides = 10;
        float near = 0.35F;
        for (int i = 0; i < sides; i++) {
            float a0 = i * (float) Math.PI * 2F / sides, a1 = (i + 1) * (float) Math.PI * 2F / sides;
            float x0 = (float) Math.cos(a0) * width, y0 = (float) Math.sin(a0) * width;
            float x1 = (float) Math.cos(a1) * width, y1 = (float) Math.sin(a1) * width;
            float u0 = i / (float) sides, u1 = (i + 1) / (float) sides;
            vertex(buffer, pose, x0 * near, y0 * near, 0F, u0, vEnd, startColor);
            vertex(buffer, pose, x0, y0, length, u0, vStart, endColor);
            vertex(buffer, pose, x1, y1, length, u1, vStart, endColor);
            vertex(buffer, pose, x1 * near, y1 * near, 0F, u1, vEnd, startColor);
        }
    }
}
