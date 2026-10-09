package net.solarspire.draconicnext.common.world.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import net.solarspire.draconicnext.common.world.DragonHeartEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * The dragon heart item, spinning and bobbing, wrapped in two translucent copies of its sprite that pulse in a
 * heartbeat rhythm (a strong beat followed by a softer one). While forming the item grows from a third of its size and
 * the beat quickens; once it seeks a player it beats fastest and spins fastest.
 */
public final class DragonHeartRenderer extends EntityRenderer<DragonHeartEntity, DragonHeartRenderer.State> {
    private static final Identifier GLOW = DraconicNext.id("textures/items/components/dragon_heart.png");
    // Built on first use: renderers are constructed during resource reload, before item components are bound.
    private ItemStack heart;
    public static final class State extends EntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        float formed, beat, spin;
    }
    private final ItemModelResolver items;
    public DragonHeartRenderer(EntityRendererProvider.Context context) {
        super(context);
        items = context.getItemModelResolver();
    }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(DragonHeartEntity entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        if (heart == null) heart = new ItemStack(DraconicNext.content().items.get("dragon_heart").get());
        items.updateForNonLiving(state.item, heart, ItemDisplayContext.NONE, entity);
        state.formed = entity.formed(partialTicks);
        float time = entity.age() + partialTicks;
        // Beat period shrinks from 40 ticks to 16 while forming, 10 while seeking.
        float period = entity.seeking() ? 10F : 40F - 24F * state.formed;
        state.beat = heartbeat((time % period) / period);
        state.spin = time * (entity.seeking() ? 9F : 1.5F + 4F * state.formed);
    }
    /** Two-pulse envelope over one beat cycle: a sharp peak at 0.1 and a softer one at 0.35, quiet otherwise. */
    static float heartbeat(float phase) {
        float first = (float) Math.exp(-Math.pow((phase - 0.1F) / 0.06F, 2));
        float second = 0.6F * (float) Math.exp(-Math.pow((phase - 0.35F) / 0.08F, 2));
        return Math.min(1F, first + second);
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        float size = 0.35F + 0.65F * state.formed;
        pose.translate(0, 0.55 + Math.sin(state.ageInTicks / 13D) * 0.08, 0);
        pose.mulPose(Axis.YP.rotationDegrees(state.spin));
        pose.scale(size, size, size);
        state.item.submit(pose, collector, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
        float swell = 1F + 0.12F * state.beat;
        pose.scale(swell, swell, swell);
        int alpha = Mth.clamp((int) ((0.25F + 0.6F * state.beat) * 255), 0, 255);
        int green = Mth.clamp((int) ((0.35F + 0.4F * state.beat) * 255), 0, 255);
        int colour = alpha << 24 | 255 << 16 | green << 8 | green;
        collector.submitCustomGeometry(pose, DERenderTypes.emissive(GLOW), (matrix, buffer) -> {
            for (float z : new float[]{0.07F, -0.07F}) quad(matrix, buffer, z, colour);
        });
        pose.popPose();
        super.submit(state, pose, collector, camera);
    }
    private static void quad(PoseStack.Pose pose, VertexConsumer buffer, float z, int colour) {
        float[][] corners = {{-0.55F, 0.55F, 0, 0}, {-0.55F, -0.55F, 0, 1}, {0.55F, -0.55F, 1, 1}, {0.55F, 0.55F, 1, 0}};
        for (float[] c : corners) buffer.addVertex(pose, c[0], c[1], z).setColor(colour).setUv(c[2], c[3]).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, 0, 0, 1);
    }
}
