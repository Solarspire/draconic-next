package net.solarspire.draconicnext.common.client.render;

import net.solarspire.draconicnext.common.block.FusionBlock;
import net.solarspire.draconicnext.common.block.FusionInjectorBlockEntity;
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
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** Fusion injector: the ingredient hovers and turns over the injector face, hidden while it orbits a fusing core. */
public final class FusionInjectorRenderer implements BlockEntityRenderer<FusionInjectorBlockEntity, FusionInjectorRenderer.State> {
    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        Direction facing = Direction.UP;
        float spin, bob;
    }
    private final ItemModelResolver items;
    public FusionInjectorRenderer(BlockEntityRendererProvider.Context context) { items = context.itemModelResolver(); }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(FusionInjectorBlockEntity injector, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(injector, state, partialTick, camera, overlay);
        state.facing = injector.getBlockState().getValue(FusionBlock.FACING);
        var stack = FusionCraftingEffects.lifted(injector.getLevel(), injector.getBlockPos()) ? net.minecraft.world.item.ItemStack.EMPTY : injector.getItem(0);
        items.updateForTopItem(state.item, stack, ItemDisplayContext.FIXED, injector.getLevel(), null, injector.getBlockPos().hashCode());
        long time = injector.getLevel() == null ? 0 : injector.getLevel().getGameTime();
        float clock = (time % 3600) + partialTick + (injector.getBlockPos().hashCode() & 63);
        state.spin = clock * 2.2F;
        state.bob = .04F * net.minecraft.util.Mth.sin(clock * .12F);
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.item.isEmpty()) return;
        Direction facing = state.facing;
        pose.pushPose();
        float lift = .5F + state.bob;
        pose.translate(.5 + facing.getStepX() * lift, .5 + facing.getStepY() * lift, .5 + facing.getStepZ() * lift);
        pose.scale(.45F, .45F, .45F);
        if (facing == Direction.DOWN) pose.mulPose(Axis.XP.rotationDegrees(180));
        else if (facing.getAxis() != Direction.Axis.Y) pose.mulPose(new Quaternionf().rotationAxis((float) Math.toRadians(90), facing.getStepZ(), 0, -facing.getStepX()));
        pose.mulPose(Axis.YN.rotationDegrees(state.spin));
        state.item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }
}
