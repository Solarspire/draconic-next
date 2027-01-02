package net.solarspire.draconicnext.common.client.render.energy;

import net.solarspire.draconicnext.api.crystal.CrystalController;
import net.solarspire.draconicnext.api.crystal.GridPosition;
import net.solarspire.draconicnext.api.crystal.WirelessReceiver;
import net.solarspire.draconicnext.common.block.CrystalBlockEntity;
import net.solarspire.draconicnext.common.block.CrystalRelayBlock;
import net.solarspire.draconicnext.common.client.render.gpu.RenderPath;
import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.ShaderPacks;
import net.solarspire.draconicnext.common.client.shader.ShaderSettings;
import net.solarspire.draconicnext.common.item.CrystalBinderItem;
import net.solarspire.draconicnext.common.wireless.CrystalEffects;
import net.solarspire.draconicnext.common.wireless.WirelessCrystalBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.List;

/**
 * Relay, direct and wireless energy crystals with their effects: link beams whose width follows the synced flow level
 * (docs/next/energy-network.md section 5), the orbiting sparkle rings or a direct crystal's glow, wireless sparks and
 * binder link lines. All effect state is extracted into plain values; submission holds no world references. */
public final class CrystalRenderer<T extends BlockEntity> implements BlockEntityRenderer<T, CrystalRenderer.State> {
    enum Kind { RELAY, DIRECT, WIRELESS }
    record Beam(Vector3f source, Vector3f target, float scale, boolean terminateSource, boolean terminateTarget, int tier, int colour) {}
    public static final class State extends BlockEntityRenderState {
        Kind kind = Kind.RELAY;
        int tier, phase;
        Direction facing = Direction.DOWN;
        float time, shaderMip, ringMip;
        /** {@code energy_crystal} clock: client ticks plus partial tick, wrapped on the shader period. */
        float shaderTicks;
        final List<Beam> beams = new ArrayList<>();
        /** Spark positions (x, y, z triples) relative to the block origin. */
        float[] sparks = new float[0];
        int sparkCount;
        /** False while only links or sparks of the crystal are in view. */
        boolean bodyVisible;
    }
    /** How far the rings and glows reach out of the block, and a link's planes and end glows beyond its ends. */
    private static final double BODY_MARGIN = 0.25, LINK_MARGIN = 0.4;
    private static final int WRENCH_COLOUR = 0xFF0000FF, LINK_COLOUR = 0xFFFF0000, WHITE = 0xFFFFFFFF;
    private final CrystalModels models = new CrystalModels();

    public CrystalRenderer(BlockEntityRendererProvider.Context context) {}
    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(T entity, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partialTick, camera, overlay);
        Level level = entity.getLevel();
        BlockPos pos = entity.getBlockPos();
        state.beams.clear();
        state.sparkCount = 0;
        CrystalController controller;
        CrystalEffects effects;
        List<WirelessReceiver> receivers = List.of();
        boolean output = true;
        if (entity instanceof WirelessCrystalBlockEntity wireless) {
            state.kind = Kind.WIRELESS;
            controller = wireless.controller();
            effects = wireless.effects;
            receivers = wireless.controller().receivers();
            output = !wireless.controller().inputMode();
        } else if (entity instanceof CrystalBlockEntity crystal) {
            state.kind = crystal.direct() ? Kind.DIRECT : Kind.RELAY;
            controller = crystal.controller();
            effects = crystal.effects;
            if (crystal.getBlockState().hasProperty(CrystalRelayBlock.FACING)) state.facing = crystal.getBlockState().getValue(CrystalRelayBlock.FACING);
        } else return;
        state.tier = controller.tier();
        state.phase = effects.phase;
        long gameTime = level == null ? 0 : level.getGameTime();
        state.time = (gameTime % 2_000_000L) + partialTick;
        state.shaderTicks = DEShaders.wrap(DEShaders.ticks() + (double) partialTick, 15_000);
        double dx = pos.getX() - camera.x, dy = pos.getY() - camera.y, dz = pos.getZ() - camera.z;
        state.shaderMip = (float) Math.max(0, Math.min(1, (dx * dx + dy * dy + dz * dz - 5) / 512));
        double cx = dx + 0.5, cy = dy + 0.5, cz = dz + 0.5;
        state.ringMip = (float) Math.max(0, Math.min(1, (cx * cx + cy * cy + cz * cz - 20) / 600));
        Frustum frustum = RenderPath.frustum(camera);
        state.bodyVisible = frustum == null || frustum.isVisible(new AABB(pos).inflate(BODY_MARGIN));
        if (level == null) return;
        boolean binder = binderHeld();

        // Crystal links: each crystal draws a beam toward each linked crystal, sized by its own flow to that crystal.
        List<GridPosition> links = controller.links();
        for (int i = 0; i < links.size(); i++) {
            float power = effects.linkPower(i);
            if (power < 0.02F && !binder) continue;
            BlockPos targetPos = CrystalBlockEntity.blockPos(links.get(i));
            if (!level.isLoaded(targetPos)) continue;
            BlockEntity target = level.getBlockEntity(targetPos);
            Kind targetKind = target instanceof WirelessCrystalBlockEntity ? Kind.WIRELESS
                    : target instanceof CrystalBlockEntity crystal ? (crystal.direct() ? Kind.DIRECT : Kind.RELAY) : null;
            if (targetKind == null) continue;
            int colour = binder ? WRENCH_COLOUR : WHITE;
            Vector3f from = beamPos(state.kind, pos, targetPos, pos), to = beamPos(targetKind, targetPos, pos, pos);
            // Tested over its whole length: a link stays while any part of it is in view.
            if (frustum != null && !frustum.isVisible(new AABB(from.x, from.y, from.z, to.x, to.y, to.z).inflate(LINK_MARGIN).move(pos))) continue;
            state.beams.add(new Beam(from, to,
                    binder ? 0.1F : 0.03F + 0.07F * power, state.kind != Kind.DIRECT, targetKind != Kind.DIRECT, state.tier, colour));
        }

        if (state.kind != Kind.WIRELESS) return;
        // Binder held: red link lines to each device, ending 0.6 out from the linked face.
        if (binder) for (WirelessReceiver receiver : receivers) {
            BlockPos device = CrystalBlockEntity.blockPos(receiver.position());
            Direction side = Direction.from3DDataValue(receiver.side());
            Vector3f end = new Vector3f(device.getX() - pos.getX() + 0.5F + side.getStepX() * 0.6F,
                    device.getY() - pos.getY() + 0.5F + side.getStepY() * 0.6F, device.getZ() - pos.getZ() + 0.5F + side.getStepZ() * 0.6F);
            state.beams.add(new Beam(beamPos(Kind.WIRELESS, pos, device, pos), end, 0.1F, true, true, 0, LINK_COLOUR));
        }
        // Energy sparks travelling from the crystal to a random point of the device (reversed in input mode).
        List<CrystalEffects.Spark> sparks = effects.sparks();
        if (state.sparks.length < sparks.size() * 3) state.sparks = new float[sparks.size() * 3];
        for (CrystalEffects.Spark spark : sparks) {
            if (spark.receiver >= receivers.size()) continue;
            float progress = (spark.age + partialTick) / spark.travel;
            if (!output) progress = 1 - progress;
            if (progress <= 0 || progress >= 1) continue;
            BlockPos device = CrystalBlockEntity.blockPos(receivers.get(spark.receiver).position());
            Vector3f source = beamPos(Kind.WIRELESS, pos, device, pos);
            float tx = device.getX() - pos.getX() + spark.offsetX, ty = device.getY() - pos.getY() + spark.offsetY, tz = device.getZ() - pos.getZ() + spark.offsetZ;
            int index = state.sparkCount++ * 3;
            state.sparks[index] = source.x + (tx - source.x) * progress;
            state.sparks[index + 1] = source.y + (ty - source.y) * progress;
            state.sparks[index + 2] = source.z + (tz - source.z) * progress;
        }
    }

    private static boolean binderHeld() {
        var player = Minecraft.getInstance().player;
        return player != null && (player.getMainHandItem().getItem() instanceof CrystalBinderItem
                || player.getOffhandItem().getItem() instanceof CrystalBinderItem);
    }

    /**
     * Beam anchor: direct crystals beam from their centre; standing crystals from 0.3 blocks toward the other end
     * (horizontally, or vertically when stacked). Relative to {@code origin}.
     */
    static Vector3f beamPos(Kind kind, BlockPos self, BlockPos other, BlockPos origin) {
        float x = self.getX() - origin.getX() + 0.5F, y = self.getY() - origin.getY() + 0.5F, z = self.getZ() - origin.getZ() + 0.5F;
        if (kind == Kind.DIRECT) return new Vector3f(x, y, z);
        double ox = other.getX() - self.getX(), oz = other.getZ() - self.getZ(), distance = Math.sqrt(ox * ox + oz * oz);
        if (distance == 0) return new Vector3f(x, y + (self.getY() > other.getY() ? -0.3F : 0.3F), z);
        return new Vector3f(x + (float) (ox / distance * 0.3), y, z + (float) (oz / distance * 0.3));
    }

    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        // The shader up close (mipmap < 1), the non-shader texture beyond; its overlay only with the shader toggles off.
        boolean shader = ShaderSettings.useCrystalShaders() && state.shaderMip < 1, overlay = !ShaderSettings.useCrystalShaders();
        var orientation = new Quaternionf(camera.orientation);
        if (state.bodyVisible) submitBody(state, pose, collector, orientation, shader, overlay);
        if (state.beams.isEmpty() && state.sparkCount == 0) return;
        var billboard = new EnergyFx.Billboard(orientation);
        for (Beam beam : state.beams) {
            // The chaotic strip is nearly black, and shader packs darken it until it is gone: a dark violet one stands in for it.
            boolean standIn = beam.tier() == 3 && beam.colour() != LINK_COLOUR && ShaderPacks.plain();
            var texture = beam.colour() == LINK_COLOUR ? EnergyFx.BEAM[0] : EnergyFx.BEAM[standIn ? 1 : beam.tier()];
            int colour = standIn ? 0xFF9030E0 : beam.colour();
            collector.submitCustomGeometry(pose, EnergyFx.glow(texture), (matrix, buffer) -> EnergyFx.beam(matrix, buffer, billboard,
                    beam.source(), beam.target(), beam.scale(), beam.terminateSource(), beam.terminateTarget(), state.time, colour));
        }
        if (state.sparkCount > 0) {
            // Wireless sparks: sparkles from the particle sheet's animated row in the tier colour.
            float u0 = (Math.floorMod((int) state.time, 5)) / 8F, v0 = 1 / 8F;
            float[] sparks = state.sparks.clone();
            int count = state.sparkCount;
            int sparkColour = EnergyFx.argb(1, EnergyFx.FX_R[state.tier], EnergyFx.FX_G[state.tier], EnergyFx.FX_B[state.tier]);
            collector.submitCustomGeometry(pose, EnergyFx.glow(EnergyFx.PARTICLE_SHEET), (matrix, buffer) -> {
                for (int i = 0; i < count; i++) billboard.draw(matrix, buffer, sparks[i * 3], sparks[i * 3 + 1], sparks[i * 3 + 2],
                        0.07F, u0, v0, u0 + 1 / 8F, v0 + 1 / 8F, sparkColour);
            });
        }
    }

    /** The crystal itself with its rings, or a direct crystal's glow. */
    private void submitBody(State state, PoseStack pose, SubmitNodeCollector collector, Quaternionf orientation, boolean shader, boolean overlay) {
        pose.pushPose();
        if (state.kind == Kind.DIRECT) {
            pose.translate(0.5, 0.5, 0.5);
            pose.mulPose(state.facing.getOpposite().getRotation());
            pose.translate(0, -0.5, 0);
            pose.scale(0.5F, 0.5F, 0.5F);
            CrystalModels.base(pose, collector, models.base, EnergyFx.light(200));
            CrystalModels.spin(pose, state.time);
            CrystalModels.body(pose, collector, models.half, state.tier, state.shaderTicks, state.shaderMip, shader, overlay, false);
        } else {
            pose.translate(0.5, 0.5, 0.5);
            CrystalModels.spin(pose, state.time);
            pose.scale(0.5F, 0.5F, 0.5F);
            CrystalModels.body(pose, collector, models.full, state.tier, state.shaderTicks, state.shaderMip, shader, overlay, false);
        }
        pose.popPose();

        if (state.kind == Kind.DIRECT) {
            // Direct crystals: a smooth tier-coloured glow with a hot, near-white centre at the crystal tip.
            int colour = EnergyFx.argb(1, EnergyFx.FX_R[state.tier], EnergyFx.FX_G[state.tier], EnergyFx.FX_B[state.tier]);
            int core = EnergyFx.argb(0.9F, 1, 0.5F + 0.5F * EnergyFx.FX_G[state.tier], 0.35F + 0.65F * EnergyFx.FX_B[state.tier]);
            var billboard = new EnergyFx.Billboard(orientation);
            collector.submitCustomGeometry(pose, DERenderTypes.halo(EnergyFx.SOFT_GLOW), (matrix, buffer) -> {
                billboard.draw(matrix, buffer, 0.5F, 0.5F, 0.5F, 0.24F, 0, 0, 1, 1, colour);
                billboard.draw(matrix, buffer, 0.5F, 0.5F, 0.5F, 0.1F, 0, 0, 1, 1, core);
            });
        } else {
            submitRing(state, pose, collector, orientation);
        }
    }

    /**
     * Sparkle rings: a tier-coloured ring of 12 to 40 sprites (fewer and larger with distance) orbiting at radius 0.42
     * and bobbing in a slow wave, and a second, tilted ring of small dots counter-rotating inside it (cyan for relays,
     * red for wireless crystals). {@link CrystalRing} draws the same on the GPU.
     */
    private static void submitRing(State state, PoseStack pose, SubmitNodeCollector collector, Quaternionf orientation) {
        float animTime = state.time + state.phase;
        float mip = state.ringMip;
        int count = 12 + (int) (28 * (1 - mip));
        boolean wireless = state.kind == Kind.WIRELESS;
        int outer = EnergyFx.argb(1, EnergyFx.FX_R[state.tier], EnergyFx.FX_G[state.tier], EnergyFx.FX_B[state.tier]);
        int inner = wireless ? 0xFFFF3020 : 0xFF40E0FF;
        float sparkleU = Math.floorMod((int) (animTime / 2), 5) / 8F;
        if (RenderPath.gpu(collector) && CrystalRing.submit(pose, collector, orientation, animTime, mip, count, sparkleU, outer, wireless)) return;
        var billboard = new EnergyFx.Billboard(orientation);
        collector.submitCustomGeometry(pose, EnergyFx.glow(EnergyFx.PARTICLE_SHEET), (matrix, buffer) -> {
            for (int i = 0; i < count; i++) {
                double slot = i / (double) count * Math.PI * 2;
                double angle = slot + animTime / 90D;
                float bob = (float) Math.sin(slot * 3 + animTime / 25D) * 0.06F;
                float scale = 0.025F + 0.02F * (float) (0.5 + 0.5 * Math.sin(slot * 5 + animTime / 13D)) + mip * 0.12F;
                billboard.draw(matrix, buffer, 0.5F + (float) Math.sin(angle) * 0.42F, 0.5F + bob,
                        0.5F + (float) Math.cos(angle) * 0.42F, scale, sparkleU, 1 / 8F, sparkleU + 1 / 8F, 2 / 8F, outer);
                double back = slot - animTime / 140D;
                float x = (float) Math.sin(back) * 0.3F, z = (float) Math.cos(back) * 0.3F;
                billboard.draw(matrix, buffer, 0.5F + x, 0.5F + z * 0.35F, 0.5F + z * 0.94F,
                        0.015F + mip * 0.04F, 0, 0, 1 / 8F, 1 / 8F, inner);
            }
        });
    }

    /** Beams reach far beyond the block: render from the global list and keep NeoForge's frustum box wide. */
    @Override public boolean shouldRenderOffScreen() { return true; }
    @Override public int getViewDistance() { return 256; }
    /**
     * Skips crystals that are out of view together with all their links and devices. Checked here because Sodium passes
     * no frustum for renderers that draw off screen. A removed crystal can still be listed until its section is rebuilt.
     */
    @Override public boolean shouldRender(T entity, Vec3 camera) {
        if (entity.isRemoved() || !BlockEntityRenderer.super.shouldRender(entity, camera)) return false;
        Frustum frustum = RenderPath.frustum(camera);
        return frustum == null || frustum.isVisible(getRenderBoundingBox(entity));
    }
    /** NeoForge {@code getRenderBoundingBox} (erased signature); vanilla ignores it. Covers every link endpoint. */
    public AABB getRenderBoundingBox(BlockEntity entity) {
        BlockPos pos = entity.getBlockPos();
        CrystalController controller = entity instanceof WirelessCrystalBlockEntity wireless ? wireless.controller()
                : entity instanceof CrystalBlockEntity crystal ? crystal.controller() : null;
        if (controller == null) return new AABB(pos);
        int[] box = {pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ()};
        for (GridPosition link : controller.links()) include(box, link);
        if (controller instanceof net.solarspire.draconicnext.api.crystal.WirelessCrystalController wireless) {
            for (WirelessReceiver receiver : wireless.receivers()) include(box, receiver.position());
        }
        return new AABB(box[0] - 1, box[1] - 1, box[2] - 1, box[3] + 2, box[4] + 2, box[5] + 2);
    }
    private static void include(int[] box, GridPosition block) {
        box[0] = Math.min(box[0], block.x()); box[1] = Math.min(box[1], block.y()); box[2] = Math.min(box[2], block.z());
        box[3] = Math.max(box[3], block.x()); box[4] = Math.max(box[4], block.y()); box[5] = Math.max(box[5], block.z());
    }
}
