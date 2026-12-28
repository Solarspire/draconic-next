package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.ShaderSettings;
import net.solarspire.draconicnext.common.guardian.GuardianCrystal;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Guardian crystal: base plate, a counter-rotating pair of ring segments and nested glass shells tumbling around the
 * core, bobbing above the obelisk. A fractured ward flickers red; a crystal recharging its ward (or beaming during the
 * summoning) draws the slim violet crystal link ({@link CrystalLinkShaders}) to its target.
 */
public final class GuardianCrystalRenderer extends EntityRenderer<GuardianCrystal, GuardianCrystalRenderer.State> {
    static final Identifier TEXTURE = DraconicNext.id("textures/entity/guardian_crystal.png");
    private static final Identifier BEAM = Identifier.withDefaultNamespace("textures/entity/end_crystal/end_crystal_beam.png");
    private static final RenderType MODEL_TYPE = RenderTypes.entityCutout(TEXTURE);
    /** Crystal link tint: violet, full brightness. */
    private static final int LINK_COLOUR = 0xFF9933FF;
    private static final Vector3f TUMBLE_AXIS = new Vector3f(1F, 1F, 0.3F).normalize();

    public static final class State extends EntityRenderState {
        public float time;
        public boolean fractured;
        public float ward;
        public float beamPower;
        public @Nullable Vec3 beamOffset;
        /** {@code crystal_link} clock in seconds, wrapped on {@link CrystalLinkShaders#PERIOD}. */
        public float linkTime;
    }

    /** Crystal model parts, baked once; shared with the boss bar icon. */
    static final class Parts {
        final ModelPart base, glass, cube, rings;

        Parts() {
            ModelPart root = createLayer().bakeRoot();
            base = root.getChild("base");
            glass = root.getChild("glass");
            cube = root.getChild("cube");
            rings = root.getChild("ring_base_1");
        }
    }

    private final Parts parts = new Parts();

    public GuardianCrystalRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.5F;
    }

    /** The guardian crystal model geometry (the 64x64 layout of {@code guardian_crystal.png}). */
    static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("base", CubeListBuilder.create().texOffs(0, 16).addBox(-6F, 0F, -6F, 12, 4, 12), PartPose.ZERO);
        root.addOrReplaceChild("glass", CubeListBuilder.create().texOffs(0, 0).addBox(-4F, -4F, -4F, 8, 8, 8), PartPose.ZERO);
        root.addOrReplaceChild("cube", CubeListBuilder.create().texOffs(32, 0).addBox(-4F, -4F, -4F, 8, 8, 8), PartPose.ZERO);
        PartDefinition ring1 = root.addOrReplaceChild("ring_base_1", CubeListBuilder.create().texOffs(0, 0).addBox(-0.5F, -0.5F, -0.5F, 1, 1, 1), PartPose.ZERO);
        segments(ring1, 0, 32, "");
        PartDefinition ring2 = ring1.addOrReplaceChild("ring_base_2", CubeListBuilder.create().texOffs(0, 0).addBox(-0.5F, -0.5F, -0.5F, 1, 1, 1),
                PartPose.rotation(0F, (float) Math.PI / 4F, 0F));
        segments(ring2, 0, 38, "_1");
        return LayerDefinition.create(mesh, 64, 64);
    }

    private static void segments(PartDefinition ring, int u, int v, String suffix) {
        float quarter = (float) Math.PI / 2F;
        ring.addOrReplaceChild("segment1" + suffix, CubeListBuilder.create().texOffs(u, v).addBox(-1F, -1F, -2F, 2, 2, 4), PartPose.offset(10F, 0F, 0F));
        ring.addOrReplaceChild("segment2" + suffix, CubeListBuilder.create().texOffs(u + 24, v).addBox(-1F, -1F, -2F, 2, 2, 4), PartPose.offset(-10F, 0F, 0F));
        ring.addOrReplaceChild("segment3" + suffix, CubeListBuilder.create().texOffs(u + 12, v).addBox(-1F, -1F, -2F, 2, 2, 4),
                PartPose.offsetAndRotation(0F, 0F, -10F, 0F, quarter, 0F));
        ring.addOrReplaceChild("segment4" + suffix, CubeListBuilder.create().texOffs(u + 36, v).addBox(-1F, -1F, -2F, 2, 2, 4),
                PartPose.offsetAndRotation(0F, 0F, 10F, 0F, quarter, 0F));
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(GuardianCrystal entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.time = entity.time + partialTicks;
        state.fractured = entity.fractured();
        state.ward = entity.wardFraction();
        state.beamPower = entity.beamPower();
        BlockPos target = entity.beamTarget();
        state.beamOffset = target == null ? null : Vec3.atCenterOf(target).subtract(entity.getPosition(partialTicks).add(0, 1.4, 0));
        state.linkTime = DEShaders.wrap((GuardianClient.clientTicks() + partialTicks) / 20D, CrystalLinkShaders.PERIOD);
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        int color = -1;
        if (state.fractured) {
            // Flickering between red and pale while the ward is cracked open.
            float flicker = 0.5F + 0.5F * Mth.sin(state.time * 1.9F);
            int gb = (int) (90 + 120 * flicker);
            color = 0xFFFF0000 | gb << 8 | gb;
        } else if (state.ward <= 0F) {
            color = 0xFFFFA0A0;
        }
        pose.pushPose();
        submitModel(parts, state.time, pose, collector, MODEL_TYPE, state.lightCoords, color);
        pose.popPose();
        if (state.beamOffset != null && state.beamPower > 0) {
            if (ShaderSettings.useShaders()) submitLink(state, pose, collector, camera);
            else submitBeam(state, pose, collector);
        }
        super.submit(state, pose, collector, camera);
    }

    /** The animated crystal at {@code time} ticks. */
    static void submitModel(Parts parts, float time, PoseStack pose, SubmitNodeCollector collector, RenderType type, int light, int color) {
        pose.scale(2.0F, 2.0F, 2.0F);
        pose.translate(0.0F, -0.5F, 0.0F);
        collector.submitModelPart(parts.base, pose, type, light, OverlayTexture.NO_OVERLAY, null, color, 0);

        pose.pushPose();
        float breathe = 1.05F + Mth.sin(time * 0.06F) * 0.08F;
        pose.translate(0.0F, 1.0F, 0.0F);
        pose.rotate(Axis.YP.rotationDegrees(-time * 2.4F));
        pose.rotate(Axis.XP.rotationDegrees(8F + Mth.sin(time * 0.04F) * 6F));
        pose.scale(breathe, breathe, breathe);
        collector.submitModelPart(parts.rings, pose, type, light, OverlayTexture.NO_OVERLAY, null, color, 0);
        pose.popPose();

        float bob = Mth.sin(time * 0.12F) * 0.12F;
        pose.translate(0.0F, 0.85F + bob, 0.0F);
        pose.rotate(new Quaternionf().rotateAxis(time * 1.1F * Mth.DEG_TO_RAD, TUMBLE_AXIS));
        collector.submitModelPart(parts.glass, pose, type, light, OverlayTexture.NO_OVERLAY, null, color, 0);
        pose.scale(0.82F, 0.82F, 0.82F);
        pose.rotate(new Quaternionf().rotateAxis(-time * 2.2F * Mth.DEG_TO_RAD, TUMBLE_AXIS));
        collector.submitModelPart(parts.glass, pose, type, light, OverlayTexture.NO_OVERLAY, null, color, 0);
        pose.scale(0.8F, 0.8F, 0.8F);
        pose.rotate(Axis.YP.rotationDegrees(time * 3F));
        collector.submitModelPart(parts.cube, pose, type, light, OverlayTexture.NO_OVERLAY, null, color, 0);
    }

    /**
     * The crystal link ({@link CrystalLinkShaders}) between the crystal core and its target. Energy runs from the Chaos
     * Crystal into a recharging crystal (target below it), and out of the crystal into the summoning point (above it) or,
     * fractured, out toward the Chaos Crystal.
     */
    private static void submitLink(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        Vec3 core = new Vec3(0, 1.4, 0), target = core.add(state.beamOffset);
        Vec3 eye = camera.pos.subtract(state.x, state.y, state.z);
        boolean inflow = !state.fractured && state.beamOffset.y < 0;
        Vec3 from = inflow ? target : core, to = inflow ? core : target;
        float power = Math.clamp(state.beamPower, 0F, 1F), time = state.linkTime;
        collector.submitCustomGeometry(pose, CrystalLinkShaders.TYPE,
                (linkPose, buffer) -> CrystalLinkShaders.ribbon(buffer, linkPose, from, to, eye, LINK_COLOUR, time, power));
    }

    /** Without shaders: a violet textured beam from the crystal core to its target, width scaled by beam power. */
    private static void submitBeam(State state, PoseStack pose, SubmitNodeCollector collector) {
        Vec3 beam = state.beamOffset;
        float x = (float) beam.x, y = (float) beam.y, z = (float) beam.z;
        float xzDist = Mth.sqrt(x * x + z * z);
        float length = Mth.sqrt(x * x + y * y + z * z);
        if (length < 0.01F) return;
        float vStart = -state.time * 0.02F;
        float vEnd = length / 24.0F + vStart;
        float width = 0.45F * state.beamPower;
        int start = GuardianRenderTypes.argb(0.75F, 0.1F, 1F, 1F), end = GuardianRenderTypes.argb(1F, 0.35F, 0.9F, 1F);
        pose.pushPose();
        pose.translate(0.0F, 1.4F, 0.0F);
        pose.rotate(Axis.YP.rotation((float) -Math.atan2(z, x) - (float) Math.PI / 2F));
        pose.rotate(Axis.XP.rotation((float) -Math.atan2(xzDist, y) - (float) Math.PI / 2F));
        collector.submitCustomGeometry(pose, RenderTypes.endCrystalBeam(BEAM),
                (beamPose, buffer) -> GuardianRenderTypes.tube(buffer, beamPose, width, length, vStart, vEnd, start, end));
        pose.popPose();
    }

    @Override
    public boolean shouldRender(GuardianCrystal entity, Frustum frustum, double x, double y, double z, float partialTicks) {
        return super.shouldRender(entity, frustum, x, y, z, partialTicks) || entity.beamTarget() != null;
    }
}
