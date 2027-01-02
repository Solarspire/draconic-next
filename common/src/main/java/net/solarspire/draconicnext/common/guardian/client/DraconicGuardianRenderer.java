package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.obj.ObjModels;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.ShaderPacks;
import net.solarspire.draconicnext.common.client.shader.ShaderSettings;
import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.solarspire.draconicnext.common.guardian.GuardianCrystal;
import net.solarspire.draconicnext.common.guardian.phase.ChargeUpPhase;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EnderDragonRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import java.util.List;

import static net.solarspire.draconicnext.api.guardian.GuardianTimeline.*;

/**
 * The chaos guardian: the guardian texture on the dragon box model with eye glow, the {@code guardian_shield} pass while
 * shielded or immune (tinted by the siphon while it charges), the chaos tether to the crystal feeding it, the chaos
 * siphon column while a charged attack builds, and the death (docs/next/guardian.md section 1.8): the red disintegration
 * pulse, the crystal's death beam and, through {@link GuardianDeathRenderer}, the body's death motion, the cracks, shed
 * fragments, core and shockwave. The laser is drawn by {@link GuardianBeamParticle}s.
 */
public final class DraconicGuardianRenderer extends EntityRenderer<DraconicGuardian, DraconicGuardianRenderer.State> {
    private static final Identifier TEXTURE = DraconicNext.id("textures/entity/chaos_guardian.png");
    private static final Identifier EYES = Identifier.withDefaultNamespace("textures/entity/enderdragon/dragon_eyes.png");
    private static final Identifier BEAM = Identifier.withDefaultNamespace("textures/entity/end_crystal/end_crystal_beam.png");
    private static final Identifier WHITE = DraconicNext.id("textures/models/white.png");
    private static final Identifier SPHERE = DraconicNext.id("models/obj/uvsphere.obj");

    public static final class State extends EnderDragonRenderState {
        public float shield;
        public boolean immune;
        public boolean dying;
        public float deathTicks;
        /** 0..1 over the disintegration: drives parts dropping out of the model. */
        public float disintegration;
        public int entityId;
        public float tickTime;
        /** {@code guardian_shield} clock in seconds, wrapped on the shader period. */
        public float shieldTime;
        /** Tether target (the crystal feeding the guardian) relative to the entity, or null. */
        public @Nullable Vec3 crystalBeam;
        /** Arena origin relative to the entity, or null. */
        public @Nullable Vec3 arenaOrigin;
        /** Camera position relative to the entity, for the camera-facing chaos tether. */
        public Vec3 cameraOffset = Vec3.ZERO;
        /** {@code chaos_tether} clock in seconds, wrapped. */
        public float tetherTime;
        /** Charge progress (0..1) while a charge-up attack builds, or -1. */
        public float siphonCharge = -1F;
        /** 1 right after a charge pulse, falling to 0. */
        public float siphonPulse;
    }

    private static final int TUBE_SIDES = 16, TUBE_SEGMENTS = 24;
    /** Shield colour while charging from the Chaos Crystal: crimson tether + violet siphon. */
    private static final float[] SIPHON_SHIELD_TINT = {0.9F, 0.1F, 0.62F};
    private static final float TETHER_CORE_RADIUS = 0.12F, TETHER_SHEATH_RADIUS = 0.5F;
    private static final float SIPHON_CORE_RADIUS = 0.45F, SIPHON_SHELL_RADIUS = 1.6F;
    /** Wrap period of the tether clock (seconds); long enough that the one seam is rarely seen. */
    private static final double TETHER_PERIOD = 600D;

    private final ChaosGuardianModel model;
    private final List<ObjModel.Quad> sphere;

    public DraconicGuardianRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.5F;
        this.model = new ChaosGuardianModel(context.bakeLayer(ModelLayers.ENDER_DRAGON));
        this.sphere = ObjModels.load(SPHERE).quads();
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(DraconicGuardian entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.flapTime = Mth.lerp(partialTicks, entity.oFlapTime, entity.flapTime);
        state.deathTime = 0;
        state.hasRedOverlay = entity.hurtTime > 0;
        state.beamOffset = null;
        state.isLandingOrTakingOff = false;
        state.isSitting = entity.phases().current().hovering();
        state.distanceToEgg = 0;
        state.partialTicks = partialTicks;
        state.flightHistory.copyFrom(entity.flightHistory);
        state.shield = entity.shieldFraction();
        state.immune = entity.isImmune();
        state.dying = entity.isDeathSequence();
        state.deathTicks = entity.getDeathTicks() > 0 ? entity.getDeathTicks() + partialTicks : 0;
        state.disintegration = state.deathTicks > 0 ? progress(state.deathTicks, SUSPENSION_END, DISINTEGRATION_END) : 0F;
        state.entityId = entity.getId();
        state.tickTime = entity.tickCount + partialTicks;
        state.shieldTime = DEShaders.wrap((GuardianClient.clientTicks() + partialTicks) / 20D, GuardianBossBar.SHIELD_PERIOD);
        Vec3 position = entity.getPosition(partialTicks);
        GuardianCrystal crystal = entity.linkedCrystal();
        if (crystal != null && !crystal.isRemoved() && entity.getDeathTicks() <= 0) {
            float bob = Mth.sin((crystal.time + partialTicks) * 0.15F) * 0.25F;
            state.crystalBeam = new Vec3(crystal.getX(), crystal.getY() + 1.4D + bob, crystal.getZ()).subtract(position);
        } else {
            state.crystalBeam = null;
        }
        BlockPos origin = entity.arenaOrigin();
        state.arenaOrigin = origin == null ? null : Vec3.atCenterOf(origin).subtract(position);
        state.cameraOffset = net.minecraft.client.Minecraft.getInstance().gameRenderer.mainCamera().position().subtract(position);
        state.tetherTime = DEShaders.wrap((GuardianClient.clientTicks() + partialTicks) / 20D, TETHER_PERIOD);
        // The siphon is drawn while a charged attack builds (each storm volley re-charges, so it returns between volleys).
        if (entity.phases().current() instanceof ChargeUpPhase charge && entity.getDeathTicks() <= 0 && !charge.isCharged()) {
            state.siphonCharge = (float) Math.min(1D, charge.getChargeProgress());
            state.siphonPulse = charge.animState();
        } else {
            state.siphonCharge = -1F;
        }
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        float yr = state.getHistoricalPos(7).yRot();
        float tilt = (float) (state.getHistoricalPos(5).y() - state.getHistoricalPos(10).y());
        pose.mulPose(Axis.YP.rotationDegrees(-yr));
        pose.mulPose(Axis.XP.rotationDegrees(tilt * 10.0F));
        pose.translate(0.0F, 0.0F, 1.0F);
        boolean gone = GuardianDeathRenderer.applyBodyTransform(state, pose);
        pose.scale(-1.0F, -1.0F, 1.0F);
        pose.translate(0.0F, -1.501F, 0.0F);

        if (!gone) {
            int overlay = OverlayTexture.pack(0.0F, state.hasRedOverlay);
            collector.submitModel(model, state, pose, TEXTURE, state.lightCoords, overlay, state.outlineColor, null);
            if (state.disintegration > 0F) {
                // The body burns red from within as it comes apart.
                float pulse = 0.35F + 0.15F * Mth.sin((state.deathTicks + state.ageInTicks) * 0.4F);
                collector.submitModel(model, state, pose, GuardianRenderTypes.additive(WHITE), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                        GuardianRenderTypes.premultiplied(1F, 0.04F, 0.02F, pulse * state.disintegration), null, 0, null);
            }
            if (!state.dying && (state.shield > 0 || state.immune)) submitShield(state, pose, collector);
            if (state.deathTicks < BUILDUP_END) {
                collector.submitModel(model, state, pose, RenderTypes.eyes(EYES), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1, null, 0, null);
            }
        }
        if (state.deathTicks > 0F) {
            pose.pushPose();
            pose.translate(0F, (float) CORE_HEIGHT, 0F);
            GuardianDeathRenderer.submitLayer(state, pose, collector, sphere);
            pose.popPose();
        }
        pose.popPose();

        GuardianDeathRenderer.submitShockwave(state, pose, collector);
        if (deathBeamAt(state.deathTicks)) {
            if (state.arenaOrigin != null) {
                float intensity = 0.45F + progress(state.deathTicks, SPIRAL_END, SUSPENSION_END) * 0.8F;
                submitBeam(state, pose, collector, state.arenaOrigin, intensity, true);
            }
        } else if (state.crystalBeam != null && state.deathTicks <= 0) {
            if (ShaderSettings.useShaders()) submitTether(state, pose, collector, state.crystalBeam);
            else submitBeam(state, pose, collector, state.crystalBeam, 0.75F, false);
        }
        if (state.siphonCharge >= 0F && state.arenaOrigin != null && state.deathTicks <= 0 && ShaderSettings.useShaders()) {
            submitSiphon(state, pose, collector);
        }
        super.submit(state, pose, collector, camera);
    }

    /**
     * The model re-drawn through {@code guardian_shield} as a shell standing {@link DEShaders#SHIELD_INFLATE} blocks off the
     * body (front faces only, depth tested against the model, masked to the skin's cutout with the eyes left clear; see
     * {@link DEShaders#GUARDIAN_SHIELD}) with a base colour of cyan while immune, otherwise blue scaled by the shield
     * fraction. The vertex alpha carries half the base alpha; the clock travels in the overlay slot ({@link DEShaders#FXN}).
     * Without shaders: the same shell in a flat tint, or where a shader pack draws it (which cannot draw that shell) an additive
     * tint on the model itself.
     */
    private void submitShield(State state, PoseStack pose, SubmitNodeCollector collector) {
        if (ShaderSettings.useShaders()) {
            int color = siphonTint(state, state.immune ? GuardianRenderTypes.argb(0F, 1F, 1F, 1F) : GuardianRenderTypes.argb(0.1F, 0.5F, 1F, 0.75F * state.shield));
            collector.submitModel(model, state, pose, DEShaders.GUARDIAN_SHIELD_TYPE, DEShaders.bits(1F), DEShaders.bits(state.shieldTime), color, null, 0,
                    null);
        } else if (ShaderPacks.plain()) {
            int color = siphonTint(state, state.immune ? GuardianRenderTypes.argb(0F, 1F, 1F, 0.4F) : GuardianRenderTypes.argb(0.1F, 0.5F, 1F, 0.35F * state.shield));
            int glow = GuardianRenderTypes.premultiplied((color >> 16 & 0xFF) / 255F, (color >> 8 & 0xFF) / 255F, (color & 0xFF) / 255F, (color >>> 24) / 255F);
            collector.submitModel(model, state, pose, GuardianRenderTypes.additive(WHITE), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, glow, null, 0, null);
        } else {
            int color = siphonTint(state, state.immune ? GuardianRenderTypes.argb(0F, 1F, 1F, 0.4F) : GuardianRenderTypes.argb(0.1F, 0.5F, 1F, 0.35F * state.shield));
            collector.submitModel(model, state, pose, DEShaders.GUARDIAN_SHIELD_FLAT_TYPE, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, color,
                    null, 0, null);
        }
    }

    /**
     * While the guardian draws on the Chaos Crystal, its shield colour shifts toward a magenta-crimson blend of the red
     * crystal tether and the violet siphon, deeper as the charge builds. The shield shader takes this as its base colour.
     */
    private static int siphonTint(State state, int argb) {
        if (state.siphonCharge < 0F) return argb;
        float mix = 0.35F + 0.55F * state.siphonCharge;
        float r = ((argb >> 16) & 0xFF) / 255F, g = ((argb >> 8) & 0xFF) / 255F, b = (argb & 0xFF) / 255F;
        float a = (argb >>> 24) / 255F;
        float tr = SIPHON_SHIELD_TINT[0], tg = SIPHON_SHIELD_TINT[1], tb = SIPHON_SHIELD_TINT[2];
        return GuardianRenderTypes.argb(r + (tr - r) * mix, g + (tg - g) * mix, b + (tb - b) * mix, Math.max(a, 0.35F + 0.4F * state.siphonCharge));
    }

    /** A scrolling beam from two blocks above the guardian to {@code target} (entity-relative): the crystal's red death beam or plain tether. */
    private static void submitBeam(State state, PoseStack pose, SubmitNodeCollector collector, Vec3 target, float width, boolean binding) {
        float x = (float) target.x, y = (float) target.y, z = (float) target.z;
        float horizontal = Mth.sqrt(x * x + z * z);
        float length = Mth.sqrt(x * x + y * y + z * z);
        if (length < 0.01F) return;
        float scrollStart = -state.tickTime * (binding ? 0.08F : 0.015F);
        float scrollEnd = length / 24F + scrollStart;
        int start = binding ? 0xFFFF0000 : 0xFF200010;
        int end = binding ? GuardianRenderTypes.argb(1F, 0.05F, 0F, 1F) : 0xFFFF1A40;
        pose.pushPose();
        pose.translate(0F, 2F, 0F);
        pose.mulPose(Axis.YP.rotation((float) -Math.atan2(z, x) - (float) Math.PI / 2F));
        pose.mulPose(Axis.XP.rotation((float) -Math.atan2(horizontal, y) - (float) Math.PI / 2F));
        collector.submitCustomGeometry(pose, GuardianRenderTypes.additive(BEAM),
                (beamPose, buffer) -> GuardianRenderTypes.tube(buffer, beamPose, width, length, scrollStart, scrollEnd, start, end));
        pose.popPose();
    }

    /**
     * Chaos tether from the guardian crystal into the guardian: a thin white-hot core tube inside a plasma sheath tube,
     * shaded by {@code chaos_tether}.
     */
    private static void submitTether(State state, PoseStack pose, SubmitNodeCollector collector, Vec3 crystal) {
        Vec3 guardian = new Vec3(0, 2, 0);
        submitTube(pose, collector, DEShaders.CHAOS_TETHER_TYPE, crystal, guardian, state.cameraOffset, TETHER_CORE_RADIUS, 0,
                state.tetherTime, 1F, 0F);
        submitTube(pose, collector, DEShaders.CHAOS_TETHER_TYPE, crystal, guardian, state.cameraOffset, TETHER_SHEATH_RADIUS, 1,
                state.tetherTime, 1F, 0F);
    }

    /** Chaos siphon from the arena's Chaos Crystal into the charging guardian: a void core tube inside a lightning shell. */
    private static void submitSiphon(State state, PoseStack pose, SubmitNodeCollector collector) {
        Vec3 guardian = new Vec3(0, 2, 0);
        float grow = 0.75F + 0.5F * state.siphonCharge;
        submitTube(pose, collector, DEShaders.CHAOS_SIPHON_TYPE, state.arenaOrigin, guardian, state.cameraOffset, SIPHON_CORE_RADIUS * grow, 0,
                state.tetherTime, state.siphonCharge, state.siphonPulse);
        submitTube(pose, collector, DEShaders.CHAOS_SIPHON_TYPE, state.arenaOrigin, guardian, state.cameraOffset, SIPHON_SHELL_RADIUS * grow, 1,
                state.tetherTime, state.siphonCharge, state.siphonPulse);
    }

    /**
     * A {@link DEShaders#FX3} tube from {@code from} to {@code to} (entity-relative). UV0 is (turns around the tube, blocks
     * from {@code from}); params are (time, length, extra). The vertex colour carries red = {@code pulse}, green = how the
     * surface faces the camera ({@code 0.5 + 0.5 * dot(normal, toCamera)}) and blue = {@code layer}.
     */
    private static void submitTube(PoseStack pose, SubmitNodeCollector collector, net.minecraft.client.renderer.rendertype.RenderType type,
            Vec3 from, Vec3 to, Vec3 camera, float radius, int layer, float time, float extra, float pulse) {
        Vec3 axis = to.subtract(from);
        double length = axis.length();
        if (length < 0.01) return;
        Vec3 direction = axis.scale(1 / length);
        Vec3 reference = Math.abs(direction.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 sideA = direction.cross(reference).normalize();
        Vec3 sideB = direction.cross(sideA);
        float len = (float) length;
        int red = Math.round(Math.max(0F, Math.min(1F, pulse)) * 255F), blue = layer == 0 ? 0 : 255;
        collector.submitCustomGeometry(pose, type, (tubePose, buffer) -> {
            Vec3[] normals = new Vec3[TUBE_SIDES + 1];
            for (int j = 0; j <= TUBE_SIDES; j++) {
                double theta = j * Math.PI * 2 / TUBE_SIDES;
                normals[j] = sideA.scale(Math.cos(theta)).add(sideB.scale(Math.sin(theta)));
            }
            for (int i = 0; i < TUBE_SEGMENTS; i++) {
                double a0 = length * i / TUBE_SEGMENTS, a1 = length * (i + 1) / TUBE_SEGMENTS;
                Vec3 c0 = from.add(direction.scale(a0)), c1 = from.add(direction.scale(a1));
                for (int j = 0; j < TUBE_SIDES; j++) {
                    tubeVertex(buffer, tubePose, c0, normals[j], radius, camera, j / (float) TUBE_SIDES, (float) a0, time, len, extra, red, blue);
                    tubeVertex(buffer, tubePose, c1, normals[j], radius, camera, j / (float) TUBE_SIDES, (float) a1, time, len, extra, red, blue);
                    tubeVertex(buffer, tubePose, c1, normals[j + 1], radius, camera, (j + 1) / (float) TUBE_SIDES, (float) a1, time, len, extra, red, blue);
                    tubeVertex(buffer, tubePose, c0, normals[j + 1], radius, camera, (j + 1) / (float) TUBE_SIDES, (float) a0, time, len, extra, red, blue);
                }
            }
        });
    }

    private static void tubeVertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 centre, Vec3 normal, float radius, Vec3 camera, float u, float v,
            float time, float length, float extra, int red, int blue) {
        Vec3 at = centre.add(normal.scale(radius));
        Vec3 toCamera = camera.subtract(at);
        double distance = toCamera.length();
        double facing = distance < 1.0E-4 ? 1 : normal.dot(toCamera) / distance;
        int green = (int) Math.round((0.5 + 0.5 * facing) * 255);
        int color = 0xFF000000 | red << 16 | green << 8 | blue;
        DEShaders.params(buffer.addVertex(pose, (float) at.x, (float) at.y, (float) at.z).setColor(color).setUv(u, v), time, length, extra);
    }

    @Override protected boolean affectedByCulling(DraconicGuardian entity) { return false; }
}
