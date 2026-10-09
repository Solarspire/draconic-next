package net.solarspire.draconicnext.common.client.render.energy;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.EnergyCoreBlockEntity;
import net.solarspire.draconicnext.common.block.EnergyStabilizerBlockEntity;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.obj.ObjModels;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/**
 * Formed large stabilizer (docs/next/energy-core.md section 8), drawn on the ring centre whether or not a core uses
 * it: the golden 3x3 ring lying across its axis, slowly turning (faster while it holds an online core), with the cyan
 * stabilizer crystal in the middle. Plain stabilizer blocks draw nothing here; the core draws beams to the
 * stabilizers it claims.
 */
public final class LargeStabilizerRenderer implements BlockEntityRenderer<EnergyStabilizerBlockEntity, LargeStabilizerRenderer.State> {
    private static final Identifier RING = EnergyFx.texture("blocks/particle_gen/stabilizer_large");
    private static final Identifier SPHERE = EnergyFx.texture("blocks/obj_textures/stabilizer_sphere");
    public static final class State extends BlockEntityRenderState {
        Direction.Axis axis;
        boolean powered;
        float time;
    }
    private final ModelPart ring = LargeStabilizerModel.create();
    private final List<ObjModel.Quad> sphere;
    public LargeStabilizerRenderer(BlockEntityRendererProvider.Context context) {
        sphere = ObjModels.load(DraconicNext.id("models/obj/block/obj_models/stabilizer_sphere.obj"), false).quads();
    }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(EnergyStabilizerBlockEntity entity, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partialTick, camera, overlay);
        var level = entity.getLevel();
        state.axis = entity.ringAxis();
        var core = entity.claimant();
        state.powered = level != null && core != null && level.getBlockEntity(core) instanceof EnergyCoreBlockEntity owner && owner.controller().active();
        state.time = (level == null ? 0 : level.getGameTime() % 2_000_000L) + partialTick;
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.axis == null) return;
        float time = state.time;
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        // The model ring lies around its Z axis: turn that onto the ring axis.
        switch (state.axis) {
            case X -> pose.mulPose(Axis.YP.rotationDegrees(90));
            case Y -> pose.mulPose(Axis.XP.rotationDegrees(90));
            case Z -> { }
        }
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotationDegrees(time * (state.powered ? 0.75F : 0.2F)));
        collector.submitModelPart(ring, pose, RenderTypes.entityCutout(RING), EnergyFx.light(state.powered ? 230 : 190), OverlayTexture.NO_OVERLAY, null);
        pose.popPose();
        // Crystal: an opaque violet core inside a translucent shell, turning about the ring axis.
        pose.mulPose(Axis.XP.rotationDegrees(90));
        pose.scale(0.55F, 0.55F, 0.55F);
        pose.pushPose();
        pose.scale(0.9F, 0.9F, 0.9F);
        pose.mulPose(Axis.YN.rotationDegrees(time * 1.4F));
        collector.submitCustomGeometry(pose, EnergyFx.opaque(SPHERE),
                (matrix, buffer) -> EnergyFx.mesh(matrix, buffer, sphere, 0, 0, 0xFFA24DFF, EnergyFx.FULL_BRIGHT, true));
        pose.popPose();
        pose.mulPose(Axis.YP.rotationDegrees(time * 0.7F));
        pose.scale(1.12F, 1.12F, 1.12F);
        int shell = state.powered ? 0x70A24DFF : 0x58A24DFF;
        collector.submitCustomGeometry(pose, EnergyFx.glow(SPHERE),
                (matrix, buffer) -> EnergyFx.mesh(matrix, buffer, sphere, 0, 0, shell, EnergyFx.FULL_BRIGHT, true));
        pose.popPose();
    }
    /** NeoForge {@code getRenderBoundingBox} (erased signature): the ring covers the 3x3 around the centre. */
    public AABB getRenderBoundingBox(BlockEntity entity) { return new AABB(entity.getBlockPos()).inflate(1.5); }
}
