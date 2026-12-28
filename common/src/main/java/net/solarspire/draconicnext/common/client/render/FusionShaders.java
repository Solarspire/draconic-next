package net.solarspire.draconicnext.common.client.render;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ClientRegistrar;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.mixin.client.RenderTypeInvoker;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.oit.OitPipelineSet;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/**
 * Fusion crafting pipelines. {@link #CRYSTAL} and {@link #ARC} run on vanilla's {@code rendertype_lightning} shaders
 * (position + colour, faded by fog), so the crystal balls, lightning arcs and the collapse burst look the same with
 * {@code useShaders} off. {@link #FLARE} ({@code shaders/core/fusion_flare.fsh} on the shared {@code de_fx} vertex stage)
 * adds the optional halo around the balls and the collapse glow. Every type draws after translucent terrain.
 */
public final class FusionShaders {
    private static final DepthStencilState TEST_NO_WRITE = new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false);
    /** Crystal balls and the collapse burst: alpha blended, depth tested and written, both sides (facets are culled on the CPU). */
    public static final RenderPipeline CRYSTAL = vanilla("fusion_crystal", BlendFunction.TRANSLUCENT, DepthStencilState.DEFAULT);
    /** Lightning arcs: additive, depth tested, no depth write. */
    public static final RenderPipeline ARC = vanilla("fusion_arc", BlendFunction.LIGHTNING, TEST_NO_WRITE);
    public static final RenderPipeline FLARE = DEShaders.translucent(() -> DEShaders.withFog(RenderPipeline.builder()
            .withLocation(DraconicNext.id("pipeline/fusion_flare"))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION).withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withVertexShader(DraconicNext.id("core/de_fx"))
            .withFragmentShader(DraconicNext.id("core/fusion_flare"))
            .withVertexBinding(0, DEShaders.FX3)
            .withShaderDefine("DE_PARAM2")
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withCull(false)), BlendFunction.LIGHTNING, TEST_NO_WRITE);
    public static final RenderType CRYSTAL_TYPE = type("fusion_crystal", CRYSTAL);
    public static final RenderType ARC_TYPE = type("fusion_arc", ARC);
    public static final RenderType FLARE_TYPE = type("fusion_flare", FLARE);

    private FusionShaders() {}

    static void register(ClientRegistrar registrar) {
        for (RenderPipeline pipeline : List.of(CRYSTAL, ARC, FLARE)) {
            registrar.renderPipeline(pipeline);
            OitPipelineSet oit = DEShaders.oit(pipeline);
            if (oit != null) {
                registrar.renderPipeline(oit.depthBoundsPipeline());
                registrar.renderPipeline(oit.transmittancePipeline());
                registrar.renderPipeline(oit.accumulatePipeline());
            }
        }
    }

    private static RenderPipeline vanilla(String name, BlendFunction blend, DepthStencilState depth) {
        return DEShaders.translucent(() -> RenderPipeline.builder()
                .withLocation(DraconicNext.id("pipeline/" + name))
                .withBindGroupLayout(BindGroupLayouts.GLOBALS)
                .withBindGroupLayout(BindGroupLayouts.PROJECTION).withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                .withBindGroupLayout(BindGroupLayouts.FOG)
                .withVertexShader("core/rendertype_lightning")
                .withFragmentShader("core/rendertype_lightning")
                .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withCull(false), blend, depth);
    }

    private static RenderType type(String name, RenderPipeline pipeline) {
        return DERenderTypes.afterTerrain(RenderTypeInvoker.draconicnext$create(DraconicNext.MOD_ID + ":" + name,
                DEShaders.setup(pipeline).sortOnUpload().createRenderSetup()));
    }

    /** A camera-facing core glow of half size {@code radius} at {@code centre} (flare core mode). */
    static void billboard(VertexConsumer buffer, PoseStack.Pose pose, Vec3 centre, org.joml.Quaternionf facing, float radius, int rgb,
            float time, float intensity, float burst) {
        quad(buffer, pose, centre, facing, radius, 0xFF000000 | rgb, time, intensity, burst);
    }

    /**
     * A camera-facing halo around a ball: its limb sits at 0.36 of {@code radius}, so pass the ball radius / 0.36.
     * {@code seed} shifts the phase of its rays.
     */
    static void orbGlow(VertexConsumer buffer, PoseStack.Pose pose, Vec3 centre, org.joml.Quaternionf facing, float radius, int rgb,
            float time, float intensity, float seed) {
        quad(buffer, pose, centre, facing, radius, rgb & 0xFFFFFF, time, intensity, seed);
    }

    /** Camera-facing square; the colour's alpha selects the flare shader mode. */
    private static void quad(VertexConsumer buffer, PoseStack.Pose pose, Vec3 centre, org.joml.Quaternionf facing, float radius, int colour,
            float time, float intensity, float burst) {
        org.joml.Vector3f corner = new org.joml.Vector3f();
        float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (float[] c : uv) {
            corner.set((c[0] * 2 - 1) * radius, (c[1] * 2 - 1) * radius, 0).rotate(facing);
            DEShaders.params(buffer.addVertex(pose, (float) (centre.x + corner.x), (float) (centre.y + corner.y), (float) (centre.z + corner.z))
                    .setColor(colour).setUv(c[0], c[1]), time, intensity, burst);
        }
    }
}
