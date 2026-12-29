package net.solarspire.draconicnext.common.client.render.energy;

import net.solarspire.draconicnext.api.energy.EnergyCoreController;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.EnergyCoreBlockEntity;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.obj.ObjModels;
import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import net.solarspire.draconicnext.common.client.render.gpu.GpuDraw;
import net.solarspire.draconicnext.common.client.render.gpu.GpuMesh;
import net.solarspire.draconicnext.common.client.render.gpu.GpuMeshes;
import net.solarspire.draconicnext.common.client.render.gpu.RenderPath;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.ShaderSettings;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Energy storage core (docs/next/energy-core.md section 8): the spinning inner core coloured by charge inside a
 * counter-rotating shell, sized to cover the tier's shell and grown while forming; per stabilizer the beam to the core
 * in the charge colour ({@link EnergyCoreBeams}) and the sphere of single stabilizers (formed large stabilizers draw
 * themselves, {@link LargeStabilizerRenderer}); and the build guide ghost blocks while the core is idle. With shaders on the core is the geodesic {@code energy_core} shader
 * ({@link DEShaders#ENERGY_CORE}) on a generated sphere; otherwise the textured fallback.
 */
public final class EnergyCoreRenderer implements BlockEntityRenderer<EnergyCoreBlockEntity, EnergyCoreRenderer.State> {
    /** Radius of {@code energy_core_model.obj} in model units. */
    private static final float MODEL_RADIUS = 1.0F;
    /** Shader clock wrap in seconds ({@code energy_core.fsh}); a whole number of game-time ticks. */
    private static final int CLOCK_TICKS = 240 * 20;
    /** Unit sphere for the shader: {@code LON} quads around, {@code LAT} pole to pole, UV = (around, polar) / full turn. */
    private static final int LON = 64, LAT = 32;
    /** Unit sphere directions per grid point {@code (i, j)}, {@code 0 <= i <= LON, 0 <= j <= LAT}. */
    private static final float[][] UNIT_SPHERE = new float[(LON + 1) * (LAT + 1)][];
    static {
        for (int j = 0; j <= LAT; j++) for (int i = 0; i <= LON; i++) {
            double around = i * Math.PI * 2 / LON, polar = j * Math.PI / LAT;
            UNIT_SPHERE[j * (LON + 1) + i] = new float[]{(float) (Math.sin(polar) * Math.cos(around)), (float) Math.cos(polar), (float) (Math.sin(polar) * Math.sin(around))};
        }
    }
    private static final GpuDraw.Type STATIC_CORE = new GpuDraw.Type(DEShaders.ENERGY_CORE_STATIC, null, false);
    private static final GpuDraw.Type STATIC_SHELL = new GpuDraw.Type(DEShaders.ENERGY_CORE_SHELL_STATIC, null, true);
    /** The unit sphere of every core and shell. */
    private static @Nullable GpuMesh sphereMesh;
    private static final Identifier CORE_BASE = EnergyFx.texture("models/energy_core_base");
    private static final Identifier CORE_OVERLAY = EnergyFx.texture("models/energy_core_overlay");
    private static final Identifier SPHERE = EnergyFx.texture("blocks/obj_textures/stabilizer_sphere");
    private static final Identifier DRACONIUM = EnergyFx.texture("blocks/draconium_block");
    private static final Identifier AWAKENED = EnergyFx.texture("blocks/draconic_block");
    private static final Identifier REDSTONE = Identifier.withDefaultNamespace("textures/block/redstone_block.png");

    record Stabilizer(int x, int y, int z, Direction towardCore) {}
    /** A missing (or wrongly filled) structure block: offset from the core and the expected block's texture. */
    record Guide(int x, int y, int z, Identifier texture, boolean invalid) {}
    public static final class State extends BlockEntityRenderState {
        /** Only identifies whose persistent conduits to draw; nothing is read from it. */
        EnergyCoreBlockEntity core;
        boolean visible, online, large;
        int tier;
        /** Custom core colour (0xRRGGBB), or -1 for the charge colour. */
        int colour = -1;
        float fill, time, clock, growth, radius, spin, beamPhase, beamActivity;
        /** Camera relative to the core block origin (the beams face it). */
        final Vector3f eye = new Vector3f();
        final List<Stabilizer> stabilizers = new ArrayList<>();
        final List<EnergyCoreBeams.Beam> beams = new ArrayList<>();
        final List<Guide> guide = new ArrayList<>();
    }
    /** Blocks between the outermost shell block centre and the sphere surface. */
    private static final float CORE_MARGIN = 0.6F, MIN_CORE_RADIUS = 1.2F;
    private final List<ObjModel.Quad> core;
    private final StaticObj sphere;

    public EnergyCoreRenderer(BlockEntityRendererProvider.Context context) {
        // Both meshes use unflipped UVs.
        core = ObjModels.load(DraconicNext.id("models/obj/block/energy_core_model.obj"), false).quads();
        sphere = new StaticObj("stabilizer sphere", ObjModels.load(DraconicNext.id("models/obj/block/obj_models/stabilizer_sphere.obj"), false).quads());
    }
    @Override public State createRenderState() { return new State(); }
    private static float fill(EnergyCoreBlockEntity entity) {
        long capacity = entity.energy().limits().capacity();
        return capacity <= 0 ? 0 : (float) Math.min(1, entity.energy().amount() / (double) capacity);
    }

    @Override public void extractRenderState(EnergyCoreBlockEntity entity, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partialTick, camera, overlay);
        var controller = entity.controller();
        state.core = entity;
        state.visible = controller.phase() != EnergyCoreController.Phase.IDLE;
        state.online = controller.active();
        state.tier = controller.tier();
        state.colour = entity.colour();
        state.large = controller.stabilizerRule().large();
        state.fill = fill(entity);
        long gameTime = entity.getLevel() == null ? 0 : entity.getLevel().getGameTime();
        state.time = gameTime % 2_000_000L + partialTick;
        state.clock = (gameTime % CLOCK_TICKS + partialTick) / 20F;
        // Grows with a smoothstep of the forming progress; once online it covers the shell with a margin, so even the
        // shell-less tier 1 core is a ball well larger than its block.
        float progress = (float) Math.clamp(controller.formingProgress() + (controller.phase() == EnergyCoreController.Phase.FORMING
                ? partialTick / EnergyCoreController.FORMING_TICKS : 0), 0, 1);
        state.growth = progress * progress * (3 - 2 * progress);
        state.radius = radius(controller);
        // Degrees per tick of the inner core: 0.4 when empty up to 2.4 when full.
        state.spin = 0.4F + 2.0F * state.fill;
        state.stabilizers.clear();
        state.beams.clear();
        state.guide.clear();
        BlockPos pos = entity.getBlockPos();
        if (state.visible) {
            state.eye.set((float) (camera.x - pos.getX()), (float) (camera.y - pos.getY()), (float) (camera.z - pos.getZ()));
            float[] motion = EnergyCoreBeams.animate(entity, gameTime, partialTick, state.fill, state.large);
            state.beamPhase = motion[0];
            state.beamActivity = motion[1];
            entity.stabilizers().keySet().forEach(stabilizer -> {
                int dx = stabilizer.getX() - pos.getX(), dy = stabilizer.getY() - pos.getY(), dz = stabilizer.getZ() - pos.getZ();
                Direction toward = Direction.getApproximateNearest(-dx, -dy, -dz);
                state.stabilizers.add(new Stabilizer(dx, dy, dz, toward));
                state.beams.add(new EnergyCoreBeams.Beam(dx + 0.5F, dy + 0.5F, dz + 0.5F, state.beams.size()));
            });
        } else if (entity.buildGuide() && entity.getLevel() != null) {
            var level = entity.getLevel();
            Vec3 centre = Vec3.atCenterOf(pos);
            // The screen's layer selector overrides the viewer distance.
            int layer = net.solarspire.draconicnext.common.client.machine.EnergyCoreScreen.layer;
            double viewer = layer != -1 ? layer + 0.5 : camera.distanceTo(centre) - 1.5;
            entity.structureBlocks().forEach((target, expected) -> {
                BlockState current = level.getBlockState(target);
                boolean invalid = !current.isAir() && !current.is(expected.getBlock());
                if (current.is(expected.getBlock())) return;
                // Only shells no farther out than the viewer, so the inner layers stay visible while building. Wrong
                // blocks always show.
                if (Vec3.atCenterOf(target).distanceTo(centre) > viewer && !invalid) return;
                Identifier texture = expected.is(Blocks.REDSTONE_BLOCK) ? REDSTONE
                        : expected.is(DraconicNext.content().blocks.get("draconic_block").get()) ? AWAKENED : DRACONIUM;
                state.guide.add(new Guide(target.getX() - pos.getX(), target.getY() - pos.getY(), target.getZ() - pos.getZ(), texture, invalid));
            });
        }
    }

    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.guide.isEmpty()) submitGuide(state, pose, collector);
        if (!state.visible) return;
        float radius = state.radius * Math.max(0.05F, state.growth);
        float pulse = 0.5F + 0.5F * (float) Math.sin(state.time / 23F);
        // Charge colour: violet when empty, rose at half, amber when full (tier 8 to white-gold); the shader core, the
        // fallback core and the stabilizer beams all use it.
        float f = state.fill;
        int charge = net.solarspire.draconicnext.common.block.EnergyCoreColour.at(f, state.tier, state.colour);
        float angle = state.time * state.spin;
        boolean shaders = ShaderSettings.useShaders();
        // Shader inputs: clock, fill, tier and the forming intensity (vertex alpha). A custom colour comes in the vertex
        // colour, flagged by a negative tier.
        float intensity = state.online ? 1 : 0.35F + 0.65F * state.growth;
        int custom = state.colour;
        int shaderColour = custom < 0 ? EnergyFx.argb(intensity, 1, 1, 1)
                : EnergyFx.argb(intensity, (custom >> 16 & 0xFF) / 255F, (custom >> 8 & 0xFF) / 255F, (custom & 0xFF) / 255F);
        int tier = custom < 0 ? state.tier : -state.tier;
        float clock = state.clock, fill = state.fill;
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(new Quaternionf().rotationAxis((float) Math.toRadians(angle), new Vector3f(1, 3, 1).normalize()));
        float inner = radius * 0.92F / MODEL_RADIUS;
        pose.scale(inner, inner, inner);
        if (shaders) {
            submitSphere(pose, collector, STATIC_CORE, DEShaders.ENERGY_CORE_TYPE, shaderColour, clock, fill, tier);
        } else {
            int innerColour = 0xFF000000 | charge, innerLight = EnergyFx.light(150 + 90 * pulse * (0.3F + 0.7F * f));
            collector.submitCustomGeometry(pose, RenderTypes.entityCutout(CORE_BASE),
                    (matrix, buffer) -> EnergyFx.mesh(matrix, buffer, core, 0, 0, innerColour, innerLight, false));
        }
        pose.popPose();

        submitStabilizers(state, pose, collector);
        EnergyCoreBeams.submit(state.core, pose, collector, state.beams, state.eye, state.large, radius, state.growth, charge,
                intensity, clock, state.beamPhase, state.beamActivity);

        // Shell: counter-rotating at 35 % of the core speed about another tilt; cyan (tier 8 gold), pulsing gently.
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(new Quaternionf().rotationAxis((float) Math.toRadians(-angle * 0.35F), new Vector3f(-1, 2, 0.5F).normalize()));
        float outer = radius / MODEL_RADIUS;
        pose.scale(outer, outer, outer);
        if (shaders) {
            submitSphere(pose, collector, STATIC_SHELL, RenderPath.old() ? DEShaders.ENERGY_CORE_SHELL_SORTED_TYPE : DEShaders.ENERGY_CORE_SHELL_TYPE,
                    shaderColour, clock, fill, tier);
        } else {
            float alpha = 0.55F + 0.3F * pulse;
            int outerColour = custom >= 0 ? EnergyFx.argb(alpha, Math.min(1, (custom >> 16 & 0xFF) / 255F * 0.65F + 0.35F),
                    Math.min(1, (custom >> 8 & 0xFF) / 255F * 0.65F + 0.35F), Math.min(1, (custom & 0xFF) / 255F * 0.65F + 0.35F))
                    : state.tier == 8 ? EnergyFx.argb(alpha, 1, 0.7F, 0.2F) : EnergyFx.argb(alpha, 0.25F, 0.85F, 1);
            collector.submitCustomGeometry(pose, DERenderTypes.translucentEntity(CORE_OVERLAY),
                    (matrix, buffer) -> EnergyFx.mesh(matrix, buffer, core, 0, 0, outerColour, EnergyFx.light(220), false));
        }
        pose.popPose();
    }

    /** The shader sphere: one draw of the shared persistent mesh, or written vertex by vertex into {@code cpuType}. */
    private static void submitSphere(PoseStack pose, SubmitNodeCollector collector, GpuDraw.Type type, RenderType cpuType, int colour, float clock, float fill, int tier) {
        if (RenderPath.gpu(collector)) {
            if (sphereMesh == null || sphereMesh.isClosed()) sphereMesh = GpuMeshes.bake("energy core sphere", DefaultVertexFormat.POSITION_TEX, null, EnergyCoreRenderer::bakeSphere);
            if (sphereMesh != null) {
                new GpuDraw(type, sphereMesh, GpuDraw.values(pose.last().pose(), clock, fill, tier), GpuDraw.colour(colour)).submit(collector);
                return;
            }
        }
        collector.submitCustomGeometry(pose, cpuType, (matrix, buffer) -> shaderSphere(matrix, buffer, colour, clock, fill, tier));
    }
    private static void bakeSphere(VertexConsumer buffer) {
        for (int j = 0; j < LAT; j++) for (int i = 0; i < LON; i++) for (int corner = 0; corner < 4; corner++) {
            int x = corner < 2 ? i : i + 1, y = corner == 0 || corner == 3 ? j : j + 1;
            float[] p = UNIT_SPHERE[y * (LON + 1) + x];
            buffer.addVertex(p[0], p[1], p[2]).setUv(x / (float) LON, y / (float) LAT);
        }
    }

    /**
     * Unit sphere in {@link DEShaders#ENERGY_CORE_FORMAT}: UV0 = (around, polar) / full turn, which the shader turns back
     * into the sphere direction; UV1 = clock (seconds), UV2 = fill, LineWidth = tier; the normal goes through the pose.
     */
    private static void shaderSphere(PoseStack.Pose pose, VertexConsumer buffer, int colour, float clock, float fill, int tier) {
        for (int j = 0; j < LAT; j++) {
            for (int i = 0; i < LON; i++) {
                shaderVertex(pose, buffer, i, j, colour, clock, fill, tier);
                shaderVertex(pose, buffer, i, j + 1, colour, clock, fill, tier);
                shaderVertex(pose, buffer, i + 1, j + 1, colour, clock, fill, tier);
                shaderVertex(pose, buffer, i + 1, j, colour, clock, fill, tier);
            }
        }
    }
    private static void shaderVertex(PoseStack.Pose pose, VertexConsumer buffer, int i, int j, int colour, float clock, float fill, int tier) {
        float[] p = UNIT_SPHERE[j * (LON + 1) + i];
        DEShaders.params(buffer.addVertex(pose, p[0], p[1], p[2]).setColor(colour).setUv(i / (float) LON, j / (float) LAT), clock, fill, tier)
                .setNormal(pose, p[0], p[1], p[2]);
    }

    /**
     * The sphere of each single stabilizer in use: opaque core and translucent shell. Formed large stabilizers draw their
     * own ring and crystal ({@link LargeStabilizerRenderer}); the beams are {@link EnergyCoreBeams}.
     */
    private void submitStabilizers(State state, PoseStack pose, SubmitNodeCollector collector) {
        if (state.large) return;
        float time = state.time;
        for (Stabilizer stabilizer : state.stabilizers) {
            pose.pushPose();
            pose.translate(stabilizer.x() + 0.5, stabilizer.y() + 0.5, stabilizer.z() + 0.5);
            // Local frame: -Y points at the core.
            pose.mulPose(stabilizer.towardCore().getOpposite().getRotation());
            pose.pushPose();
            pose.scale(0.42F, 0.42F, 0.42F);
            pose.pushPose();
            pose.scale(0.9F, 0.9F, 0.9F);
            pose.mulPose(Axis.YN.rotationDegrees(time * 1.4F));
            EnergyFx.submitOpaque(pose, collector, sphere, SPHERE, 0xFFA24DFF);
            pose.popPose();
            pose.mulPose(Axis.YP.rotationDegrees(time * 0.7F));
            pose.scale(1.12F, 1.12F, 1.12F);
            EnergyFx.submitGlow(pose, collector, sphere, SPHERE, 0x58A24DFF, true);
            pose.popPose();
            pose.popPose();
        }
    }

    /** Ghost block size within its block; a wrong block's red ghost wraps just around it. */
    private static final float GHOST_SIZE = 0.7F, WRONG_SIZE = 1.04F;

    /**
     * The build guide: each missing block as a smaller opaque copy of itself (real texture, shaded per face). A wrong
     * block in the way is wrapped in a translucent red ghost of the expected block that breathes slowly.
     */
    private static void submitGuide(State state, PoseStack pose, SubmitNodeCollector collector) {
        float breathe = 0.35F + 0.25F * (float) Math.sin(state.time / 9D);
        int wrong = EnergyFx.argb(breathe, 1, 0.25F, 0.2F), ghost = 0xFFE6E6E6;
        for (Guide guide : state.guide) {
            float size = guide.invalid() ? WRONG_SIZE : GHOST_SIZE, inset = (1 - size) / 2;
            pose.pushPose();
            pose.translate(guide.x() + inset, guide.y() + inset, guide.z() + inset);
            pose.scale(size, size, size);
            var type = guide.invalid() ? RenderTypes.entityTranslucent(guide.texture()) : RenderTypes.entityCutout(guide.texture());
            int colour = guide.invalid() ? wrong : ghost;
            collector.submitCustomGeometry(pose, type, (matrix, buffer) -> cube(matrix, buffer, colour));
            pose.popPose();
        }
    }
    /**
     * A unit cube with per-face normals and the full texture on every face. Each face is wound counter-clockwise seen
     * from outside (checked against its normal), so back-face culling leaves exactly the six outer faces.
     */
    private static void cube(PoseStack.Pose pose, VertexConsumer buffer, int colour) {
        float[][] square = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};
        int light = EnergyFx.light(210);
        for (Direction face : Direction.values()) {
            float fixed = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0;
            Vector3f[] corners = new Vector3f[4];
            for (int i = 0; i < 4; i++) {
                float a = square[i][0], b = square[i][1];
                corners[i] = switch (face.getAxis()) {
                    case X -> new Vector3f(fixed, b, a);
                    case Y -> new Vector3f(a, fixed, b);
                    case Z -> new Vector3f(a, b, fixed);
                };
            }
            Vector3f winding = new Vector3f(corners[1]).sub(corners[0]).cross(new Vector3f(corners[2]).sub(corners[1]));
            boolean outward = winding.dot(face.getStepX(), face.getStepY(), face.getStepZ()) > 0;
            for (int n = 0; n < 4; n++) {
                int i = outward ? n : 3 - n;
                Vector3f p = corners[i];
                EnergyFx.vertex(pose, buffer, p.x, p.y, p.z, square[i][0], 1 - square[i][1], colour, light, face.getStepX(), face.getStepY(), face.getStepZ());
            }
        }
    }
    /** The core and its beams reach far beyond the block (tier 8 stabilizers up to 16 blocks out). */
    @Override public boolean shouldRenderOffScreen() { return true; }
    @Override public int getViewDistance() { return 256; }
    /** Covers the shell with a small margin; the shell-less tier 1 core still gets a ball larger than its block. */
    private static float radius(EnergyCoreController controller) { return Math.max((float) controller.shellRadius() + CORE_MARGIN, MIN_CORE_RADIUS); }
    /**
     * Skips a core that is out of view with its whole sphere and every beam. Checked here because Sodium passes no
     * frustum for renderers that draw off screen. The pulses keep running, so they do not jump when the core comes back
     * into view. A removed core can still be listed until its section is rebuilt.
     */
    @Override public boolean shouldRender(EnergyCoreBlockEntity entity, Vec3 camera) {
        if (entity.isRemoved() || !BlockEntityRenderer.super.shouldRender(entity, camera)) return false;
        Frustum frustum = RenderPath.frustum(camera);
        if (frustum == null || frustum.isVisible(bounds(entity))) return true;
        var controller = entity.controller();
        if (controller.phase() != EnergyCoreController.Phase.IDLE && entity.getLevel() != null) {
            EnergyCoreBeams.animate(entity, entity.getLevel().getGameTime(), DEShaders.partialTick(), fill(entity), controller.stabilizerRule().large());
        }
        return false;
    }
    /** The sphere and the stabilizers with the beams between them; the whole structure for the build guide. */
    private static AABB bounds(EnergyCoreBlockEntity entity) {
        BlockPos pos = entity.getBlockPos();
        if (entity.controller().phase() == EnergyCoreController.Phase.IDLE) return new AABB(pos).inflate(18);
        double reach = radius(entity.controller()) + 0.5;
        double x0 = pos.getX() + 0.5 - reach, y0 = pos.getY() + 0.5 - reach, z0 = pos.getZ() + 0.5 - reach, x1 = x0 + 2 * reach, y1 = y0 + 2 * reach, z1 = z0 + 2 * reach;
        for (BlockPos stabilizer : entity.stabilizers().keySet()) {
            x0 = Math.min(x0, stabilizer.getX() - 1); y0 = Math.min(y0, stabilizer.getY() - 1); z0 = Math.min(z0, stabilizer.getZ() - 1);
            x1 = Math.max(x1, stabilizer.getX() + 2); y1 = Math.max(y1, stabilizer.getY() + 2); z1 = Math.max(z1, stabilizer.getZ() + 2);
        }
        return new AABB(x0, y0, z0, x1, y1, z1);
    }
    /** NeoForge {@code getRenderBoundingBox} (erased signature); vanilla ignores it. */
    public AABB getRenderBoundingBox(BlockEntity entity) { return new AABB(entity.getBlockPos()).inflate(18); }
}
