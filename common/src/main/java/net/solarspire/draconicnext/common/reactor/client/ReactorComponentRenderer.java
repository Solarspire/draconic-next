package net.solarspire.draconicnext.common.reactor.client;

import net.solarspire.draconicnext.common.reactor.ReactorComponentBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * Reactor components: stabilizers spin their rotors and focus ring with the core's containment field and glow with it;
 * injectors glow. The models are built facing north and turned to FACING, towards the core.
 */
public final class ReactorComponentRenderer implements BlockEntityRenderer<ReactorComponentBlockEntity, ReactorComponentRenderer.State> {
    public static final class State extends BlockEntityRenderState {
        Direction facing = Direction.UP;
        boolean injector;
        float rotation, speed;
    }
    public ReactorComponentRenderer(BlockEntityRendererProvider.Context context) {}
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(ReactorComponentBlockEntity component, State state, float partialTick, Vec3 camera,
            ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(component, state, partialTick, camera, overlay);
        state.facing = component.facing();
        state.injector = component.injector();
        state.speed = component.animRotationSpeed;
        state.rotation = component.animRotation + partialTick * component.animRotationSpeed;
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        orient(pose, state.facing);
        float brightness = state.speed / ReactorComponentBlockEntity.MAX_SPIN_SPEED;
        if (state.injector) ReactorModels.injector(pose, collector, brightness, state.lightCoords, OverlayTexture.NO_OVERLAY, state.breakProgress);
        else ReactorModels.stabilizer(pose, collector, state.rotation, state.rotation * 0.2F, brightness, state.lightCoords, OverlayTexture.NO_OVERLAY, state.breakProgress);
        pose.popPose();
    }
    /** Turns a north-facing model to {@code facing}. */
    static void orient(PoseStack pose, Direction facing) {
        switch (facing) {
            case SOUTH -> pose.mulPose(Axis.YP.rotationDegrees(180));
            case EAST -> pose.mulPose(Axis.YP.rotationDegrees(-90));
            case WEST -> pose.mulPose(Axis.YP.rotationDegrees(90));
            case UP -> pose.mulPose(Axis.XP.rotationDegrees(90));
            case DOWN -> pose.mulPose(Axis.XP.rotationDegrees(-90));
            case NORTH -> { }
        }
    }
}
