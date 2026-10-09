package net.solarspire.draconicnext.common.client;

import net.solarspire.draconicnext.common.block.DislocatorPedestalBlock;
import net.solarspire.draconicnext.common.block.DislocatorPedestalBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.*;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The dislocator rests on the pedestal's tilted plate (the pose below is fitted to the block model, which turns in the
 * same 22.5 degree steps). While the pedestal is looked at, a label floats above it: the dislocator's custom name, or
 * the advanced dislocator's selected destination. Values are extracted before submission.
 */
public final class DislocatorPedestalRenderer implements BlockEntityRenderer<DislocatorPedestalBlockEntity, DislocatorPedestalRenderer.State> {
    public static final class State extends BlockEntityRenderState {
        public final ItemStackRenderState item = new ItemStackRenderState();
        public float rotation;
        public Component name;
    }
    private final ItemModelResolver items;
    public DislocatorPedestalRenderer(BlockEntityRendererProvider.Context context) { items = context.itemModelResolver(); }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(DislocatorPedestalBlockEntity pedestal, State state, float partialTick, Vec3 camera,
            ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(pedestal, state, partialTick, camera, overlay);
        state.rotation = pedestal.getBlockState().getValue(DislocatorPedestalBlock.ROTATION) * 22.5f;
        var stack = pedestal.getItem(0);
        items.updateForTopItem(state.item, stack, ItemDisplayContext.FIXED, pedestal.getLevel(), null, pedestal.getBlockPos().hashCode());
        state.name = null;
        if (!stack.isEmpty() && Minecraft.getInstance().hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && hit.getBlockPos().equals(pedestal.getBlockPos())) state.name = label(stack);
    }
    private static Component label(net.minecraft.world.item.ItemStack stack) {
        if (stack.has(DataComponents.CUSTOM_NAME)) return stack.getHoverName();
        if (stack.getItem() instanceof net.solarspire.draconicnext.common.transport.AdvancedDislocatorItem) {
            var entry = net.solarspire.draconicnext.common.transport.AdvancedDislocatorItem.data(stack).selectedEntry();
            if (entry != null) return Component.literal(entry.name());
        }
        return null;
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.item.isEmpty()) return;
        if (state.name != null) collector.submitNameTag(pose, new Vec3(.5, 1.15, .5), 0, state.name, false, state.lightCoords, camera);
        pose.pushPose();
        pose.translate(.5, 0, .5);
        pose.mulPose(Axis.YP.rotationDegrees(-state.rotation));
        pose.translate(0, .79, .02);
        pose.mulPose(Axis.XP.rotationDegrees(-67.5f));
        pose.scale(.5f, .5f, .5f);
        state.item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }
}
