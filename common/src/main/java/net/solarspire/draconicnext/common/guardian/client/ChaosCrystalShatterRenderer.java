package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.obj.ObjModels;
import net.solarspire.draconicnext.common.guardian.ChaosCrystalShatter;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import java.util.List;
import java.util.Random;

/**
 * The chaos crystal bursting at the end of the Devourer hand-off, driven only by
 * the entity's age so every client sees the identical burst: a short white flash, a few hundred tumbling fragments and
 * an expanding shockwave shell with a brighter flattened ring riding its equator. There is no crack wind-up: the burst
 * coincides with the guardian's end.
 */
public final class ChaosCrystalShatterRenderer extends EntityRenderer<ChaosCrystalShatter, ChaosCrystalShatterRenderer.State> {
    private static final Identifier SPHERE = DraconicNext.id("models/obj/uvsphere.obj");
    private static final int SHARD_COUNT = 220;
    private static final long SHARD_SEED = 0xC4A05L;
    /** How long the fragments stay visible after the burst. */
    private static final float SHARD_LIFE = 90F;

    public static final class State extends EntityRenderState {
        public float age;
        public double radius;
    }

    private final List<ObjModel.Quad> sphere;

    public ChaosCrystalShatterRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.sphere = ObjModels.load(SPHERE).quads();
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(ChaosCrystalShatter entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.age = entity.tickCount + partialTicks;
        state.radius = entity.shockwaveRadius(partialTicks);
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        float burstAge = state.age - ChaosCrystalShatter.CRACK_TICKS;
        if (burstAge >= 0F) {
            submitFlash(burstAge, pose, collector);
            submitShards(burstAge, pose, collector);
            submitShockwave(state.radius, burstAge, pose, collector);
        }
        super.submit(state, pose, collector, camera);
    }

    /** A short, very bright flash filling the burst point at the moment the crystal lets go. */
    private void submitFlash(float burstAge, PoseStack pose, SubmitNodeCollector collector) {
        if (burstAge > 8F) return;
        float fade = 1F - burstAge / 8F;
        submitSphere(pose, collector, 4F + burstAge * 2.5F, 1F, 0F, GuardianRenderTypes.argb(1F, 0.9F, 1F, fade));
    }

    /** Every shard's direction, size, spin and colour come off one seeded random, so the burst needs no networking. */
    private static void submitShards(float burstAge, PoseStack pose, SubmitNodeCollector collector) {
        if (burstAge > SHARD_LIFE) return;
        float fade = Mth.clamp((SHARD_LIFE - burstAge) / 25F, 0F, 1F);
        int alpha = (int) (255F * fade);
        if (alpha <= 0) return;
        Random random = new Random(SHARD_SEED);
        for (int i = 0; i < SHARD_COUNT; i++) {
            double theta = random.nextDouble() * Math.PI * 2D;
            double phi = Math.acos(1D - 2D * random.nextDouble());
            double speed = 0.35D + random.nextDouble() * 1.15D;
            double vx = Math.sin(phi) * Math.cos(theta) * speed, vy = Math.cos(phi) * speed, vz = Math.sin(phi) * Math.sin(theta) * speed;
            // Exponential drag so the shards punch out fast then coast, plus gravity so the burst arcs over.
            double drag = 1D - Math.exp(-burstAge * 0.06D);
            double px = vx * drag / 0.06D, py = (vy * drag / 0.06D) - 0.008D * burstAge * burstAge, pz = vz * drag / 0.06D;
            float size = 0.2F + random.nextFloat() * 0.85F;
            float spinX = (random.nextFloat() - 0.5F) * 34F, spinY = (random.nextFloat() - 0.5F) * 42F, spinZ = (random.nextFloat() - 0.5F) * 34F;
            boolean pale = random.nextInt(3) == 0;
            float stretch = 1.3F + random.nextFloat();
            pose.pushPose();
            pose.translate(px, py, pz);
            pose.mulPose(Axis.XP.rotationDegrees(burstAge * spinX));
            pose.mulPose(Axis.YP.rotationDegrees(burstAge * spinY));
            pose.mulPose(Axis.ZP.rotationDegrees(burstAge * spinZ));
            pose.scale(size, size * stretch, size);
            int r = pale ? 235 : 125, g = pale ? 210 : 20, b = 255;
            int side = alpha << 24 | r << 16 | g << 8 | b;
            int base = alpha << 24 | (r / 2) << 16 | (g / 2) << 8 | (b / 2);
            int tip = alpha << 24 | 255 << 16 | 210 << 8 | 255;
            collector.submitCustomGeometry(pose, GuardianRenderTypes.additiveColor(), (shardPose, buffer) -> {
                triangle(buffer, shardPose, 0, 0.9F, 0, tip, -0.42F, -0.4F, -0.3F, side, 0.42F, -0.4F, -0.3F, side);
                triangle(buffer, shardPose, 0, 0.9F, 0, tip, 0.42F, -0.4F, -0.3F, side, 0, -0.4F, 0.52F, side);
                triangle(buffer, shardPose, 0, 0.9F, 0, tip, 0, -0.4F, 0.52F, side, -0.42F, -0.4F, -0.3F, side);
                triangle(buffer, shardPose, -0.42F, -0.4F, -0.3F, tip, 0, -0.4F, 0.52F, base, 0.42F, -0.4F, -0.3F, base);
            });
            pose.popPose();
        }
    }

    /** A triangle as a degenerate double sided quad (the additive colour type draws quads). */
    private static void triangle(VertexConsumer buffer, PoseStack.Pose pose, float ax, float ay, float az, int ca, float bx, float by, float bz, int cb,
            float cx, float cy, float cz, int cc) {
        GuardianRenderTypes.quad2(buffer, pose, ax, ay, az, ca, bx, by, bz, cb, cx, cy, cz, cc, cx, cy, cz, cc);
    }

    /** The shockwave: nested shells for some visible thickness, and a brighter flattened ring slightly ahead of them. */
    private void submitShockwave(double radius, float burstAge, PoseStack pose, SubmitNodeCollector collector) {
        if (radius <= 0D || radius >= ChaosCrystalShatter.SHOCKWAVE_MAX_RADIUS) return;
        float progress = (float) (radius / ChaosCrystalShatter.SHOCKWAVE_MAX_RADIUS);
        float alpha = (1F - progress) * (1F - progress);
        for (int i = 0; i < 4; i++) {
            double shell = radius - i * 1.6D;
            if (shell <= 0) break;
            submitSphere(pose, collector, (float) shell, 1F, burstAge / 30F, GuardianRenderTypes.argb(0.55F + i * 0.12F, 0.15F + i * 0.2F, 1F, alpha * (0.28F - i * 0.05F)));
        }
        for (int i = 0; i < 3; i++) {
            double ring = radius + 1.5D - i * 1.2D;
            if (ring <= 0) break;
            submitSphere(pose, collector, (float) ring, 0.06F, -burstAge / 25F, GuardianRenderTypes.argb(0.9F, 0.55F + i * 0.15F, 1F, alpha * (0.7F - i * 0.18F)));
        }
    }

    private void submitSphere(PoseStack pose, SubmitNodeCollector collector, float scale, float yScale, float rotation, int colour) {
        if ((colour >>> 24) == 0) return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotation(rotation));
        pose.scale(scale, scale * yScale, scale);
        collector.submitCustomGeometry(pose, GuardianRenderTypes.additiveColor(), (spherePose, buffer) -> {
            for (ObjModel.Quad quad : sphere) {
                ObjModel.Vertex a = quad.a(), b = quad.b(), c = quad.c(), d = quad.d();
                GuardianRenderTypes.quad2(buffer, spherePose, a.x(), a.y(), a.z(), colour, b.x(), b.y(), b.z(), colour, c.x(), c.y(), c.z(), colour,
                        d.x(), d.y(), d.z(), colour);
            }
        });
        pose.popPose();
    }

    @Override protected boolean affectedByCulling(ChaosCrystalShatter entity) { return false; }
}
