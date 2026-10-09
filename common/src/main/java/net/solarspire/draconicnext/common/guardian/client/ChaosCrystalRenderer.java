package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.obj.ObjModels;
import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import net.solarspire.draconicnext.common.guardian.ChaosCrystalBlockEntity;
import net.solarspire.draconicnext.common.guardian.ChaosCrystalRise;
import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import java.util.List;
import java.util.Random;

import static net.solarspire.draconicnext.api.guardian.GuardianTimeline.*;

/**
 * The Chaos Crystal: the {@code chaos_crystal.obj} mesh (negative scale, matching the mesh winding) turning slowly, a red
 * containment beam while its guardian lives, and its reaction to the guardian's death (faster spin, a throbbing size and
 * a tremor while its death beam holds the guardian). During the Devourer hand-off it strains in its socket, tears loose and climbs to
 * the guardian ({@link ChaosCrystalRise}), spinning up, leaning, shedding chunks and glowing through its cracks, then
 * fades as the shatter takes over.
 */
public final class ChaosCrystalRenderer implements BlockEntityRenderer<ChaosCrystalBlockEntity, ChaosCrystalRenderer.State> {
    private static final Identifier TEXTURE = DraconicNext.id("textures/models/chaos_crystal.png");
    private static final Identifier MODEL = DraconicNext.id("models/obj/chaos_crystal.obj");
    private static final Identifier BEAM = Identifier.withDefaultNamespace("textures/entity/beacon_beam.png");
    private static final Identifier WHITE = DraconicNext.id("textures/models/white.png");
    private static final RenderType CRYSTAL = RenderTypes.entityCutout(TEXTURE);
    private static final RenderType BEAM_TYPE = DERenderTypes.translucentBeam(BEAM);
    private static final float CRYSTAL_SCALE = 1.5F;
    private static final double IDLE_SPIN = 0.02D;
    /** Spin rate the crystal is up to by the time it leaves, radians per tick. */
    private static final double MAX_SPIN = 1.1D;
    /** How many pieces visibly tear off the body on the way up. */
    private static final int CHUNKS = 7;

    public static final class State extends BlockEntityRenderState {
        public double elapsed;
        public boolean defeated;
        public float deathReaction;
        public float transform;
        public long seed;
    }

    private final List<ObjModel.Quad> model;

    public ChaosCrystalRenderer(BlockEntityRendererProvider.Context context) {
        this.model = ObjModels.load(MODEL).quads();
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(ChaosCrystalBlockEntity crystal, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(crystal, state, partialTick, camera, overlay);
        state.elapsed = GuardianClient.clientTicks() + partialTick;
        state.defeated = crystal.isDefeated();
        state.deathReaction = deathReaction(crystal.getLevel(), Vec3.atCenterOf(crystal.getBlockPos()));
        state.transform = crystal.devourerTransform(partialTick);
        state.seed = crystal.getBlockPos().asLong();
    }

    /** Progress of a nearby guardian's death beam (spiral end to suspension end), else zero. */
    private static float deathReaction(Level level, Vec3 centre) {
        if (level == null) return 0F;
        for (DraconicGuardian guardian : level.getEntitiesOfClass(DraconicGuardian.class, new AABB(centre, centre).inflate(256D))) {
            int ticks = guardian.getDeathTicks();
            if (deathBeamAt(ticks)) return progress(ticks, SPIRAL_END, SUSPENSION_END);
        }
        return 0F;
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        float transform = state.transform;
        // Gone: the guardian has landed its final blow and the shatter has taken over (including the beam below).
        if (transform >= ChaosCrystalRise.RENDER_CUTOFF) return;
        double elapsed = state.elapsed;
        float reaction = state.deathReaction;
        double transformTicks = transform * DEVOURER_TRANSFORM_DURATION;
        float ascent = ChaosCrystalRise.ascentAt(transform);
        float strain = Math.max(ChaosCrystalRise.strainAt(transform), reaction);
        float crack = ChaosCrystalRise.crackAt(transform);
        double rise = ChaosCrystalRise.riseAt(transform);
        // Idle spin plus a constant angular acceleration during the transform, integrated so the angle stays continuous.
        double spin = elapsed * IDLE_SPIN + reaction * elapsed * 0.08D;
        if (transform > 0F) spin += 0.5D * ((MAX_SPIN - IDLE_SPIN) / DEVOURER_TRANSFORM_DURATION) * transformTicks * transformTicks;
        // The spin axis tips further from vertical as it climbs while the lean direction sweeps around.
        double lean = ascent * 0.6D;
        double precession = transformTicks * 0.12D;
        Vector3f leanAxis = new Vector3f((float) Math.sin(precession), 0F, (float) Math.cos(precession));
        double shakeX = 0, shakeY = 0, shakeZ = 0;
        if (strain > 0F) {
            Random tremor = new Random(state.seed ^ (long) (elapsed * 2D) * 0x9E3779B97F4A7C15L);
            double amount = 0.14D * strain;
            shakeX = (tremor.nextDouble() - 0.5D) * amount;
            shakeY = (tremor.nextDouble() - 0.5D) * amount;
            shakeZ = (tremor.nextDouble() - 0.5D) * amount;
        }
        float fade = transform <= 0F ? 1F : Mth.clamp((ChaosCrystalRise.RENDER_CUTOFF - transform) / ChaosCrystalRise.FADE_OUT, 0F, 1F);
        Vec3 centre = new Vec3(0.5 + shakeX, 0.5 + rise + shakeY, 0.5 + shakeZ);
        RenderType body = fade < 1F ? RenderTypes.entityTranslucent(TEXTURE) : CRYSTAL;
        int bodyColour = fade < 1F ? GuardianRenderTypes.argb(1F, 1F, 1F, fade) : -1;
        float scale = CRYSTAL_SCALE * (float) (1D + Math.sin(elapsed * 0.65D) * reaction * 0.12D);
        submitCrystal(pose, collector, body, bodyColour, centre, lean, leanAxis, spin, scale);

        // Chunks tearing off the body as it climbs: each appears at its own point in the ascent and drifts away.
        if (crack > 0F) {
            Random chunkRand = new Random(state.seed ^ 0x5DEECE66DL);
            for (int i = 0; i < CHUNKS; i++) {
                float appearAt = (i + 1) / (float) (CHUNKS + 1);
                double dirX = chunkRand.nextGaussian(), dirY = chunkRand.nextGaussian(), dirZ = chunkRand.nextGaussian();
                float chunkScale = CRYSTAL_SCALE * (float) (0.10D + chunkRand.nextDouble() * 0.16D);
                if (crack < appearAt) continue;
                double travel = (crack - appearAt) / Math.max(1F - appearAt, 0.01F);
                double spread = 0.6D + travel * 5.5D;
                Vec3 chunkPos = centre.add(dirX * spread, dirY * spread * 0.6D, dirZ * spread);
                submitCrystal(pose, collector, body, bodyColour, chunkPos, lean + travel * 2.5D, leanAxis, spin * 2.5D, chunkScale);
            }
        }
        // Light bleeding out through the widening cracks: additive passes slightly larger than the body.
        if (crack > 0.02F) {
            for (int i = 0; i < 3; i++) {
                float layerAlpha = crack * fade * (0.30F - i * 0.08F);
                int glow = GuardianRenderTypes.premultiplied(0.72F + i * 0.09F, 0.14F + i * 0.28F, 1F, layerAlpha);
                submitCrystal(pose, collector, GuardianRenderTypes.additive(WHITE), glow, centre, lean, leanAxis, spin,
                        CRYSTAL_SCALE * (1.02F + i * 0.06F + crack * 0.12F));
            }
        }

        if (!state.defeated && transform <= 0F) {
            // Containment beam: a narrow column through the crystal, from 3 below to 8 above the block.
            float time = (float) elapsed;
            float scroll = -time * 0.2F - Mth.floor(-time * 0.1F);
            float v0 = -1.0F + scroll, v1 = 10.0F + v0;
            int color = 70 << 24 | 220 << 16 | 40;
            pose.pushPose();
            pose.translate(0.0F, -3.0F, 0.0F);
            collector.submitCustomGeometry(pose, BEAM_TYPE, (beamPose, buffer) -> {
                float lo = -0.1F, hi = 1.1F, height = 11F;
                beamFace(buffer, beamPose, lo, lo, hi, lo, height, v0, v1, color);
                beamFace(buffer, beamPose, hi, hi, lo, hi, height, v0, v1, color);
                beamFace(buffer, beamPose, hi, lo, hi, hi, height, v0, v1, color);
                beamFace(buffer, beamPose, lo, hi, lo, lo, height, v0, v1, color);
            });
            pose.popPose();
        }
    }

    /** Translate, lean, spin about the (leaned) vertical, then scale negatively. */
    private void submitCrystal(PoseStack pose, SubmitNodeCollector collector, RenderType type, int colour, Vec3 pos, double lean, Vector3f leanAxis,
            double spin, float scale) {
        pose.pushPose();
        pose.translate(pos.x, pos.y, pos.z);
        if (lean != 0) pose.mulPose(Axis.of(leanAxis).rotation((float) lean));
        pose.mulPose(Axis.YP.rotation((float) spin));
        pose.scale(-scale, -scale, -scale);
        ObjModels.submit(pose, collector, model, type, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, colour);
        pose.popPose();
    }

    private static void beamFace(VertexConsumer buffer, PoseStack.Pose pose, float x0, float z0, float x1, float z1, float height, float v0, float v1, int color) {
        beamVertex(buffer, pose, x0, height, z0, 1, v1, color);
        beamVertex(buffer, pose, x0, 0, z0, 1, v0, color);
        beamVertex(buffer, pose, x1, 0, z1, 0, v0, color);
        beamVertex(buffer, pose, x1, height, z1, 0, v1, color);
        // Both windings: visible from inside and outside.
        beamVertex(buffer, pose, x1, height, z1, 0, v1, color);
        beamVertex(buffer, pose, x1, 0, z1, 0, v0, color);
        beamVertex(buffer, pose, x0, 0, z0, 1, v0, color);
        beamVertex(buffer, pose, x0, height, z0, 1, v1, color);
    }

    private static void beamVertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, float u, float v, int color) {
        buffer.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    @Override public boolean shouldRenderOffScreen() { return true; }
    @Override public int getViewDistance() { return 256; }
}
