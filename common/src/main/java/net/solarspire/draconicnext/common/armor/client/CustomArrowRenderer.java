package net.solarspire.draconicnext.common.armor.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.armor.CustomArrow;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.obj.ObjModels;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.ArrowRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;

/**
 * Draws the {@code arrow_common.obj} mesh at 0.3 scale, as the original bow's arrow renderer did. Normal arrows use the
 * arrow palette texture. Energy bolts use the reactor core texture inside a slightly larger translucent red sheath.
 */
public final class CustomArrowRenderer extends EntityRenderer<CustomArrow, CustomArrowRenderer.State> {
    private static final Identifier MESH = DraconicNext.id("models/obj/item/tools/arrow_common.obj");
    private static final Identifier ARROW = DraconicNext.id("textures/items/tools/obj/arrow_common.png");
    private static final Identifier ENERGY = DraconicNext.id("textures/models/reactor_core.png");
    public static final class State extends ArrowRenderState { public boolean energy; }

    private final ObjModel mesh;

    public CustomArrowRenderer(EntityRendererProvider.Context context) {
        super(context);
        // This mesh is authored with V pointing down, so it is used as stored.
        mesh = ObjModels.load(context.getResourceManager(), MESH, false);
    }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(CustomArrow arrow, State state, float partialTicks) {
        super.extractRenderState(arrow, state, partialTicks);
        state.xRot = arrow.getXRot(partialTicks);
        state.yRot = arrow.getYRot(partialTicks);
        state.shake = arrow.shakeTime - partialTicks;
        state.energy = arrow.energyBolt();
    }

    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(state.yRot - 90F));
        pose.mulPose(Axis.ZP.rotationDegrees(state.xRot));
        if (state.shake > 0) pose.mulPose(Axis.ZP.rotationDegrees(-Mth.sin(state.shake * 3F) * state.shake));
        pose.mulPose(Axis.YP.rotationDegrees(-90F));
        pose.scale(0.3F, 0.3F, 0.3F);
        int light = state.lightCoords;
        if (state.energy) {
            ObjModels.submit(pose, collector, mesh, RenderTypes.entityCutout(ENERGY), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);
            pose.translate(0, -0.05, 0);
            pose.scale(1.21F, 1.21F, 1.0404F);
            ObjModels.submit(pose, collector, mesh, RenderTypes.entityTranslucentEmissive(ENERGY), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0x66FF0000);
        } else {
            ObjModels.submit(pose, collector, mesh, RenderTypes.entityCutout(ARROW), light, OverlayTexture.NO_OVERLAY, -1);
        }
        pose.popPose();
        super.submit(state, pose, collector, camera);
    }
}
