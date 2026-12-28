package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ClientRegistrar;
import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.mixin.client.RenderTypeInvoker;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.oit.OitPipelineSet;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.phys.Vec3;

/**
 * The crystal link ({@code shaders/core/crystal_link.fsh}, docs/next/visuals.md): the slim violet beam a guardian crystal
 * draws to the Chaos Crystal while it recharges or flickers fractured, and to the summoning point while the guardian is
 * summoned. A camera-facing ribbon on the shared {@code de_fx} vertex stage with {@link DEShaders#FX3} parameters;
 * premultiplied emission and coverage, depth tested without writing, world fog ({@link DEShaders#withFog}) and drawn after
 * translucent terrain ({@link DERenderTypes#afterTerrain}).
 */
public final class CrystalLinkShaders {
    public static final RenderPipeline PIPELINE = DEShaders.translucent(() -> DEShaders.withFog(RenderPipeline.builder()
            .withLocation(DraconicNext.id("pipeline/crystal_link"))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION).withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withVertexShader(DraconicNext.id("core/de_fx"))
            .withFragmentShader(DraconicNext.id("core/crystal_link"))
            .withVertexBinding(0, DEShaders.FX3)
            .withShaderDefine("DE_PARAM2")
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withCull(false)), BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA, new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false));
    public static final RenderType TYPE = DERenderTypes.afterTerrain(RenderTypeInvoker.draconicnext$create(DraconicNext.MOD_ID + ":crystal_link",
            DEShaders.setup(PIPELINE).sortOnUpload().createRenderSetup()));
    /** Clock wrap of the shader, seconds (every animated term completes whole cycles on it). */
    public static final double PERIOD = 120D;
    /** Half the ribbon width at full power, blocks; the filament is about a tenth of it. */
    private static final float HALF_WIDTH = 0.3F;
    /** Ribbon segment length, blocks: each segment turns to face the camera on its own. */
    private static final double SEGMENT = 3D;

    private CrystalLinkShaders() {}

    static void register(ClientRegistrar registrar) {
        registrar.renderPipeline(PIPELINE);
        OitPipelineSet oit = DEShaders.oit(PIPELINE);
        registrar.renderPipeline(oit.depthBoundsPipeline());
        registrar.renderPipeline(oit.transmittancePipeline());
        registrar.renderPipeline(oit.accumulatePipeline());
    }

    /**
     * A ribbon from {@code from} (the source; energy runs away from it) to {@code to}, facing {@code eye} along its length
     * (all in the pose's space). UV0 = (across 0..1, blocks from {@code from}); params = (time, length, power).
     */
    static void ribbon(VertexConsumer buffer, PoseStack.Pose pose, Vec3 from, Vec3 to, Vec3 eye, int argb, float time, float power) {
        Vec3 axis = to.subtract(from);
        double length = axis.length();
        if (length < 1.0E-3) return;
        float half = HALF_WIDTH * (0.7F + 0.3F * power);
        int segments = Math.max(1, (int) Math.ceil(length / SEGMENT));
        Vec3 previous = from, previousSide = side(axis, eye, from, half);
        for (int i = 1; i <= segments; i++) {
            double t = i / (double) segments;
            Vec3 point = from.add(axis.scale(t)), side = side(axis, eye, point, half);
            float v0 = (float) (length * (i - 1) / segments), v1 = (float) (length * t);
            vertex(buffer, pose, previous.subtract(previousSide), argb, 0, v0, time, (float) length, power);
            vertex(buffer, pose, previous.add(previousSide), argb, 1, v0, time, (float) length, power);
            vertex(buffer, pose, point.add(side), argb, 1, v1, time, (float) length, power);
            vertex(buffer, pose, point.subtract(side), argb, 0, v1, time, (float) length, power);
            previous = point;
            previousSide = side;
        }
    }

    private static Vec3 side(Vec3 axis, Vec3 eye, Vec3 at, float half) {
        Vec3 side = axis.cross(eye.subtract(at));
        if (side.lengthSqr() < 1.0E-10) side = axis.cross(Math.abs(axis.y) > 0.9 * axis.length() ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0));
        return side.normalize().scale(half);
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, int argb, float u, float v, float p0, float p1, float p2) {
        DEShaders.params(buffer.addVertex(pose, (float) at.x, (float) at.y, (float) at.z).setColor(argb).setUv(u, v), p0, p1, p2);
    }
}
