package net.solarspire.draconicnext.common.machines.client;

import net.solarspire.draconicnext.common.machines.EntityDetectorBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Entity detector renderer: an eye of ender (wither skull when advanced) that turns to watch the nearest target. */
public final class EntityDetectorRenderer implements BlockEntityRenderer<EntityDetectorBlockEntity, EntityDetectorRenderer.State> {
    // Built on first use: renderers are constructed during resource reload, before item components are bound.
    private ItemStack eye, skull;
    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        float yaw, pitch, scale;
    }
    private final ItemModelResolver items;
    public EntityDetectorRenderer(BlockEntityRendererProvider.Context context) { items = context.itemModelResolver(); }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(EntityDetectorBlockEntity detector, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(detector, state, partialTick, camera, overlay);
        boolean advanced = detector.advanced();
        items.updateForTopItem(state.item, advanced ? (skull == null ? skull = new ItemStack(Items.WITHER_SKELETON_SKULL) : skull) : (eye == null ? eye = new ItemStack(Items.ENDER_EYE) : eye), ItemDisplayContext.FIXED, detector.getLevel(), null, detector.getBlockPos().hashCode());
        state.scale = advanced ? .5F : .35F;
        float h = detector.lastHRot + (detector.hRot - detector.lastHRot) * partialTick;
        state.yaw = -h * (180F / (float) Math.PI) - 90;
        state.pitch = -detector.yRot * (180F / (float) Math.PI) + 90;
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        pose.translate(.5, .73, .5);
        pose.scale(state.scale, state.scale, state.scale);
        pose.mulPose(Axis.YP.rotationDegrees(state.yaw));
        pose.mulPose(Axis.XP.rotationDegrees(state.pitch));
        state.item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }
}
