package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.guardian.GuardianProjectile;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;

/**
 * Chaos bolt: a camera facing, additively blended energy ball that pulses slightly, centred a quarter block above the
 * entity. The texture is an eight frame vertical strip; entity textures do not
 * animate, so the frame is selected by UV from the entity age.
 */
public final class GuardianProjectileRenderer extends EntityRenderer<GuardianProjectile, GuardianProjectileRenderer.State> {
    private static final Identifier TEXTURE = DraconicNext.id("textures/entity/projectile_chaos.png");
    private static final int FRAMES = 8;

    public static final class State extends EntityRenderState {
        public int age;
    }

    public GuardianProjectileRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override protected int getBlockLightLevel(GuardianProjectile entity, BlockPos pos) { return 15; }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(GuardianProjectile entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.age = entity.tickCount;
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        float pulse = 1.7F + 0.15F * (float) Math.sin(state.age * 0.9F);
        pose.scale(pulse, pulse, pulse);
        pose.mulPose(camera.orientation);
        int frame = Math.floorMod(state.age / 2, FRAMES);
        float v0 = frame / (float) FRAMES, v1 = (frame + 1) / (float) FRAMES;
        collector.submitCustomGeometry(pose, GuardianRenderTypes.additive(TEXTURE), (quadPose, buffer) -> {
            GuardianRenderTypes.vertex(buffer, quadPose, -0.5F, -0.25F, 0F, 0F, v1, -1);
            GuardianRenderTypes.vertex(buffer, quadPose, 0.5F, -0.25F, 0F, 1F, v1, -1);
            GuardianRenderTypes.vertex(buffer, quadPose, 0.5F, 0.75F, 0F, 1F, v0, -1);
            GuardianRenderTypes.vertex(buffer, quadPose, -0.5F, 0.75F, 0F, 0F, v0, -1);
        });
        pose.popPose();
        super.submit(state, pose, collector, camera);
    }
}
