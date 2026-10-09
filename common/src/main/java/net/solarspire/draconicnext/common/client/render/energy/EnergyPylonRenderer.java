package net.solarspire.draconicnext.common.client.render.energy;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.EnergyPylonBlockEntity;
import net.solarspire.draconicnext.common.block.EnergyStructureBlock;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.obj.ObjModels;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.List;

/**
 * Energy pylon sphere: with a lens (glass) on exactly one side, a rotating sphere sits in
 * the lens block and a translucent halo pulses outward every 24 ticks for input pylons and inward for output pylons,
 * fading at both ends of the cycle.
 */
public final class EnergyPylonRenderer implements BlockEntityRenderer<EnergyPylonBlockEntity, EnergyPylonRenderer.State> {
    private static final Identifier TEXTURE = EnergyFx.texture("models/pylon_sphere_texture");
    public static final class State extends BlockEntityRenderState {
        boolean valid, onTop, output;
        float time;
    }
    private final List<ObjModel.Quad> sphere;
    public EnergyPylonRenderer(BlockEntityRendererProvider.Context context) {
        sphere = ObjModels.load(DraconicNext.id("models/obj/pylon_sphere.obj"), true).quads();
    }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(EnergyPylonBlockEntity entity, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partialTick, camera, overlay);
        var level = entity.getLevel();
        boolean above = level != null && EnergyPylonBlockEntity.isLens(level.getBlockState(entity.getBlockPos().above()));
        boolean below = level != null && EnergyPylonBlockEntity.isLens(level.getBlockState(entity.getBlockPos().below()));
        state.valid = above != below;
        state.onTop = above;
        state.output = entity.getBlockState().getValue(EnergyStructureBlock.OUTPUT);
        state.time = (level == null ? 0 : level.getGameTime() % 2_000_000L) + partialTick;
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.valid) return;
        int light = EnergyFx.light(200);
        pose.pushPose();
        pose.translate(0.5, state.onTop ? 1.5 : -0.5, 0.5);
        pose.scale(0.35F, 0.35F, 0.35F);
        pose.pushPose();
        pose.mulPose(new Quaternionf().rotationAxis((float) Math.toRadians(state.time * 1.5F), new Vector3f(0.3F, 1, -0.4F).normalize()));
        collector.submitCustomGeometry(pose, RenderTypes.entityCutout(TEXTURE),
                (matrix, buffer) -> EnergyFx.mesh(matrix, buffer, sphere, 0, 0, -1, light, true));
        pose.popPose();
        // Input pylons send the halo outward, output pylons draw it inward (as the original did). It fades in and out at
        // both ends of its 24 tick cycle, so the restart never shows as a jump.
        float cycle = (state.time % 24F) / 24F;
        float f = state.output ? 1 - cycle : cycle;
        float alpha = 0.75F * (1 - f) * Math.min(1, cycle * 5) * Math.min(1, (1 - cycle) * 5);
        pose.scale(1 + f, 1 + f, 1 + f);
        // Output pylons pulse warm, input pylons cool.
        int colour = state.output ? EnergyFx.argb(alpha, 1, 0.62F, 0.3F) : EnergyFx.argb(alpha, 1, 1, 1);
        // Additive glow with no depth write: a translucent type that writes depth would cut a hole in whatever lies behind
        // the halo (the energy core's sphere showed a dark disc around the ball).
        collector.submitCustomGeometry(pose, EnergyFx.glow(TEXTURE),
                (matrix, buffer) -> EnergyFx.mesh(matrix, buffer, sphere, 0, 0, colour, light, false));
        pose.popPose();
    }
}
