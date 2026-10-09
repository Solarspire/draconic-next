package net.solarspire.draconicnext.common.transport.client;

import net.solarspire.draconicnext.common.transport.EnderEnergyManipulatorEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * The floating ritual skull: drawn through the manipulator's own item model ({@link EnderEnergyManipulatorItemRenderer}:
 * wither skeleton skull plus the {@code reactor_shield} shimmer) in the fixed display context. It hovers on a slow sine,
 * turns steadily, and throbs while it harvests souls or drains the dragon.
 */
public final class EnderEnergyManipulatorRenderer extends EntityRenderer<EnderEnergyManipulatorEntity, EnderEnergyManipulatorRenderer.State> {
    // Built on first use: renderers are constructed during resource reload, before item components are bound.
    private ItemStack skull;
    public static final class State extends EntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        boolean feeding;
    }
    private final ItemModelResolver items;
    public EnderEnergyManipulatorRenderer(EntityRendererProvider.Context context) {
        super(context);
        items = context.getItemModelResolver();
    }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(EnderEnergyManipulatorEntity entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        if (skull == null) skull = new ItemStack(net.solarspire.draconicnext.common.transport.TransportContent.get().manipulator.get());
        items.updateForNonLiving(state.item, skull, ItemDisplayContext.FIXED, entity);
        var stage = entity.stage();
        state.feeding = stage == net.solarspire.draconicnext.api.transport.ManipulatorRitual.Stage.HARVEST
                || stage == net.solarspire.draconicnext.api.transport.ManipulatorRitual.Stage.SUMMON;
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        pose.translate(0, Math.sin(state.ageInTicks / 14D) * .12, 0);
        pose.mulPose(Axis.YP.rotationDegrees(state.ageInTicks * 1.6f));
        if (state.feeding) {
            float throb = 1 + .08f * (float) Math.sin(state.ageInTicks / 4D);
            pose.scale(throb, throb, throb);
        }
        state.item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        pose.popPose();
        super.submit(state, pose, collector, camera);
    }
}
