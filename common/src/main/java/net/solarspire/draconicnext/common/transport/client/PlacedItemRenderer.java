package net.solarspire.draconicnext.common.transport.client;

import net.solarspire.draconicnext.common.transport.PlacedItemBlockEntity;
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
import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;

/**
 * Placed items lie flat against their support face, each with its own rotation step. Item render states are extracted
 * before submission; no inventory is read while drawing.
 */
public final class PlacedItemRenderer implements BlockEntityRenderer<PlacedItemBlockEntity, PlacedItemRenderer.State> {
    public static final class State extends BlockEntityRenderState {
        public final ItemStackRenderState[] items = {new ItemStackRenderState(), new ItemStackRenderState(), new ItemStackRenderState(), new ItemStackRenderState()};
        public final Vec3[] centres = new Vec3[PlacedItemBlockEntity.SLOTS];
        public final float[] rotation = new float[PlacedItemBlockEntity.SLOTS];
        public final boolean[] block = new boolean[PlacedItemBlockEntity.SLOTS];
        public final boolean[] tool = new boolean[PlacedItemBlockEntity.SLOTS];
        public int count;
        public boolean single;
        public Direction support = Direction.DOWN;
    }
    private final ItemModelResolver items;
    public PlacedItemRenderer(BlockEntityRendererProvider.Context context) { items = context.itemModelResolver(); }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(PlacedItemBlockEntity placed, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(placed, state, partialTick, camera, overlay);
        state.support = placed.support();
        state.count = Math.min(placed.stacks().size(), PlacedItemBlockEntity.SLOTS);
        state.single = state.count == 1;
        for (int i = 0; i < state.count; i++) {
            var stack = placed.stacks().get(i);
            items.updateForTopItem(state.items[i], stack, ItemDisplayContext.FIXED, placed.getLevel(), null, placed.getBlockPos().hashCode() + i);
            state.centres[i] = placed.center(i);
            state.rotation[i] = placed.rotation(i) * (360f / PlacedItemBlockEntity.TURNS);
            state.block[i] = stack.getItem() instanceof BlockItem;
            state.tool[i] = stack.has(net.minecraft.core.component.DataComponents.ENCHANTABLE);
        }
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        for (int i = 0; i < state.count; i++) {
            if (state.items[i].isEmpty()) continue;
            Vec3 centre = state.centres[i];
            pose.pushPose();
            pose.translate(centre.x, centre.y, centre.z);
            // Turn local +Y away from the support face, then lay the item flat on it.
            pose.mulPose(state.support.getOpposite().getRotation());
            pose.mulPose(Axis.YP.rotationDegrees(-state.rotation[i]));
            // Blocks stand on the face at a little over half size (through the fixed display transform); flat items lie
            // on it, a lone enchantable item (tools, weapons) drawn larger.
            if (state.block[i]) {
                pose.translate(0, .15, 0);
                pose.scale(.6f, .6f, .6f);
            } else {
                pose.mulPose(Axis.XP.rotationDegrees(-90));
                float scale = state.single && state.tool[i] ? .75f : state.single ? .55f : .42f;
                pose.scale(scale, scale, scale);
            }
            state.items[i].submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
    }
}
