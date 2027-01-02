package net.solarspire.draconicnext.common.tools.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.obj.ObjModels;
import net.solarspire.draconicnext.common.client.render.FusionShaders;
import net.solarspire.draconicnext.common.client.shader.ShaderPacks;
import net.solarspire.draconicnext.common.tools.ArrowShockwave;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import java.util.List;

/**
 * Arrow shockwave: three nested shells of the unit-diameter core sphere mesh, centred half a block above the impact.
 * Progress {@code t} runs from 0 to 1 as the wave reaches its full radius (twice {@code maxSize}). A white-violet flash
 * core shrinks away in the first third; a violet shell expands with an ease-out to 60% of the radius; a thin crimson disc
 * races out to the full radius. Shells spin in alternating directions and fade with {@code (1 - t)^2}. Untextured,
 * unlit, translucent and two-sided ({@code debug_quads}).
 */
public final class ArrowShockwaveRenderer extends EntityRenderer<ArrowShockwave, ArrowShockwaveRenderer.State> {
    private static final Identifier SPHERE = DraconicNext.id("models/obj/reactor_core_model.obj");

    public static final class State extends EntityRenderState {
        public float size;
        public float maxSize;
        public float spin;
        public boolean expired;
    }

    private final List<ObjModel.Quad> sphere;

    public ArrowShockwaveRenderer(EntityRendererProvider.Context context) {
        super(context);
        sphere = ObjModels.load(context.getResourceManager(), SPHERE).quads();
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(ArrowShockwave entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.size = entity.size() + partialTicks;
        state.maxSize = entity.maxSize();
        state.spin = (entity.level().getGameTime() + partialTicks) / 15F;
        state.expired = entity.expired();
    }

    @Override public boolean shouldRender(ArrowShockwave entity, Frustum frustum, double x, double y, double z, float partialTicks) { return true; }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.expired && state.maxSize > 0) {
            float t = Math.min(1F, state.size / (state.maxSize * 1.15F)), diameter = state.maxSize * 4F, fade = (1F - t) * (1F - t);
            float eased = 1F - (1F - t) * (1F - t) * (1F - t);
            pose.pushPose();
            pose.translate(0.5F, 0.5F, 0.5F);
            if (t < 0.33F) {
                float core = diameter * 0.3F * (1F - t * 3F);
                shell(pose, collector, state.spin, core, core, argb(1F, 0.85F, 1F, 0.8F * (1F - t * 3F)));
            }
            float mid = diameter * 0.6F * eased;
            shell(pose, collector, -state.spin * 0.7F, mid, mid * 0.55F, argb(0.6F, 0.15F, 1F, 0.55F * fade));
            float outer = diameter * t;
            shell(pose, collector, state.spin * 1.3F, outer, Math.max(0.05F, outer * 0.08F), argb(1F, 0.1F, 0.25F, 0.7F * fade));
            pose.popPose();
        }
        super.submit(state, pose, collector, camera);
    }

    private void shell(PoseStack pose, SubmitNodeCollector collector, float spin, float width, float height, int colour) {
        if (width <= 0F || (colour >>> 24) == 0) return;
        pose.pushPose();
        pose.rotate(Axis.YP.rotation(spin));
        pose.scale(width, height, width);
        collector.submitCustomGeometry(pose, (ShaderPacks.inUse() ? FusionShaders.CRYSTAL_TYPE : RenderTypes.debugQuads()), (shellPose, buffer) -> {
            for (ObjModel.Quad quad : sphere) {
                for (ObjModel.Vertex v : new ObjModel.Vertex[]{quad.a(), quad.b(), quad.c(), quad.d()}) {
                    buffer.addVertex(shellPose, v.x(), v.y(), v.z()).setColor(colour);
                }
            }
        });
        pose.popPose();
    }

    private static int argb(float r, float g, float b, float a) {
        return channel(a) << 24 | channel(r) << 16 | channel(g) << 8 | channel(b);
    }
    private static int channel(float value) { return (int) (Math.max(0F, Math.min(1F, value)) * 255F + 0.5F); }
}
