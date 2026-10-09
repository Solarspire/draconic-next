package net.solarspire.draconicnext.common.client.render;

import net.solarspire.draconicnext.common.block.DisenchanterBlockEntity;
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
import net.minecraft.world.phys.Vec3;

/** Disenchanter renderer: the enchanted item spins above the top, the books lie flat on it. */
public final class DisenchanterRenderer implements BlockEntityRenderer<DisenchanterBlockEntity, DisenchanterRenderer.State> {
    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState input = new ItemStackRenderState(), books = new ItemStackRenderState();
        float spin;
    }
    private final ItemModelResolver items;
    public DisenchanterRenderer(BlockEntityRendererProvider.Context context) { items = context.itemModelResolver(); }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(DisenchanterBlockEntity machine, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(machine, state, partialTick, camera, overlay);
        int seed = machine.getBlockPos().hashCode();
        items.updateForTopItem(state.input, machine.getItem(0), ItemDisplayContext.FIXED, machine.getLevel(), null, seed);
        items.updateForTopItem(state.books, machine.getItem(1), ItemDisplayContext.FIXED, machine.getLevel(), null, seed + 1);
        long time = machine.getLevel() == null ? 0 : machine.getLevel().getGameTime();
        state.spin = ((time % 3600) + partialTick) * .8F;
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.input.isEmpty()) {
            pose.pushPose();
            pose.translate(.5, 1.05, .5);
            pose.scale(.5F, .5F, .5F);
            pose.mulPose(Axis.YN.rotationDegrees(state.spin));
            state.input.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
        if (!state.books.isEmpty()) {
            pose.pushPose();
            pose.translate(.5, .76, .5);
            pose.scale(.5F, .5F, .5F);
            pose.mulPose(Axis.XP.rotationDegrees(90));
            state.books.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
    }
}
