package net.solarspire.draconicnext.common.client.render;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.FusionCoreBlockEntity;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.ShaderSettings;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

/**
 * Fusion core renderer: the catalyst (or finished output) turning in the core and everything {@link FusionCraftingEffects}
 * animates: the crystal balls, lightning arcs, the collapse star and its aftermath ({@link FusionCrystals}, plain
 * geometry, so the same with shaders off), sparks, and with shaders a soft halo around the glowing balls and the
 * collapse glow. All values are copied into the render state during extraction; submission touches no world objects.
 */
public final class FusionCoreRenderer implements BlockEntityRenderer<FusionCoreBlockEntity, FusionCoreRenderer.State> {
    private static final Vec3 CENTRE = new Vec3(.5, .5, .5);
    /** Smooth radial glow, for the halos without shaders. */
    private static final Identifier HALO = DraconicNext.id("textures/particle/crystal_glow.png");
    /** Furthest an effect reaches from the core: the longest injector reach plus the ball over it. */
    private static final double REACH = 17;

    record Ball(Vec3 pos, float radius, float spin, float tilt, int tint, float dark, float red, float alpha) {}
    record Arc(Vec3 from, Vec3 to, long seed, float width, float jag, float alpha) {}

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        float spin, time;
        boolean hideItem;
        Vec3 eye = Vec3.ZERO;
        List<Ball> balls = List.of();
        List<Arc> arcs = List.of();
        /** Collapse star (or aftermath) radius, opacity, spin and seed; collapse glow and completion flash for the halo shader. */
        float burstRadius, burstAlpha, burstSpin, glow, flash;
        long burstSeed;
        float[] sparks = new float[0];
    }

    private final ItemModelResolver items;
    public FusionCoreRenderer(BlockEntityRendererProvider.Context context) { items = context.itemModelResolver(); }
    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(FusionCoreBlockEntity core, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(core, state, partialTick, camera, overlay);
        var origin = core.getBlockPos();
        state.eye = camera.subtract(origin.getX(), origin.getY(), origin.getZ());
        state.time = DEShaders.wrap(DEShaders.time() / 20D, 1000);
        ItemStack stack = !core.getItem(1).isEmpty() ? core.getItem(1) : core.getItem(0);
        items.updateForTopItem(state.item, stack, ItemDisplayContext.FIXED, core.getLevel(), null, origin.hashCode());
        state.balls = new ArrayList<>();
        state.arcs = new ArrayList<>();
        state.burstRadius = state.burstAlpha = state.glow = state.flash = 0;
        state.hideItem = false;
        if (!(core.clientEffects() instanceof FusionCraftingEffects effects)) {
            long time = core.getLevel() == null ? 0 : core.getLevel().getGameTime();
            state.spin = ((time % 3600) + partialTick) * .8F;
            state.sparks = new float[0];
            return;
        }
        state.spin = (float) (Mth.lerp(partialTick, effects.prevItemSpin, effects.itemSpin) % 360);
        Vec3 offset = new Vec3(origin.getX(), origin.getY(), origin.getZ());
        List<Vec3> ballPositions = new ArrayList<>(effects.balls.size());
        for (FusionCraftingEffects.Ball ball : effects.balls) {
            Vec3 pos = lerp(partialTick, ball.prevPos, ball.pos).subtract(offset);
            ballPositions.add(pos);
            float radius = Mth.lerp(partialTick, ball.prevRadius, ball.radius);
            if (radius <= .005F) continue;
            state.balls.add(new Ball(pos, radius, Mth.lerp(partialTick, ball.prevSpin, ball.spin), .35F + .2F * Mth.sin(ball.index * 1.7F),
                    effects.tint, Mth.lerp(partialTick, ball.prevDark, ball.dark), Mth.lerp(partialTick, ball.prevRed, ball.red),
                    Mth.lerp(partialTick, ball.prevAlpha, ball.alpha)));
        }
        for (FusionCraftingEffects.Arc arc : effects.arcs) {
            Vec3 from = arc.fromBall >= 0 ? (arc.fromBall < ballPositions.size() ? ballPositions.get(arc.fromBall) : null) : arc.from.subtract(offset);
            Vec3 to = arc.toBall >= 0 ? (arc.toBall < ballPositions.size() ? ballPositions.get(arc.toBall) : null) : arc.to.subtract(offset);
            if (from == null || to == null) continue;
            state.arcs.add(new Arc(from, to, arc.seed, arc.width, arc.jag, 1 - (float) arc.age / arc.life * .6F));
        }
        float collapse = Mth.lerp(partialTick, effects.prevCollapse, effects.collapse);
        state.burstSeed = effects.burstSeed;
        state.burstSpin = state.spin * .02F;
        if (effects.aftermath >= 0) {
            // The star bursts: it swells and fades while the result appears.
            float t = Math.min(1, (effects.aftermath + partialTick) / FusionCraftingEffects.AFTERMATH_TICKS);
            state.burstRadius = .5F + .6F * (1 - (1 - t) * (1 - t));
            state.burstAlpha = (1 - t) * (1 - t);
            state.flash = (1 - t) * (1 - t);
            state.hideItem = t < .3F;
        } else if (collapse > 0) {
            state.burstRadius = .15F + .35F * (float) FusionCraftingEffects.ease(collapse);
            state.burstAlpha = Math.min(1, collapse * 3);
            state.glow = collapse;
            state.hideItem = collapse > .5F;
        }
        state.sparks = effects.sparks.extract(origin, partialTick);
    }

    private static Vec3 lerp(float t, Vec3 a, Vec3 b) { return new Vec3(Mth.lerp(t, a.x, b.x), Mth.lerp(t, a.y, b.y), Mth.lerp(t, a.z, b.z)); }

    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.item.isEmpty() && !state.hideItem) {
            pose.pushPose();
            pose.translate(.5, .5, .5);
            pose.scale(.5F, .5F, .5F);
            pose.mulPose(Axis.YN.rotationDegrees(state.spin));
            state.item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
        if (!state.balls.isEmpty() || state.burstAlpha > 0) {
            collector.submitCustomGeometry(pose, FusionShaders.CRYSTAL_TYPE, (matrix, buffer) -> {
                for (Ball ball : state.balls) {
                    FusionCrystals.ball(buffer, matrix, ball.pos(), ball.radius(), ball.spin(), ball.tilt(), state.eye, ball.tint(), ball.dark(),
                            ball.red(), ball.alpha());
                }
                if (state.burstAlpha > 0) FusionCrystals.burst(buffer, matrix, CENTRE, state.burstRadius, state.burstSpin, state.eye, state.burstSeed, state.burstAlpha);
            });
        }
        if (!state.arcs.isEmpty()) {
            collector.submitCustomGeometry(pose, FusionShaders.ARC_TYPE, (matrix, buffer) -> {
                for (Arc arc : state.arcs) {
                    FusionCrystals.arc(buffer, matrix, arc.from(), arc.to(), state.eye, arc.seed(), arc.width(), arc.jag(), arc.alpha(),
                            FusionCraftingEffects.ARC_GLOW);
                }
            });
        }
        if (ShaderSettings.useShaders() && (!state.balls.isEmpty() || state.glow > 0 || state.flash > 0)) {
            collector.submitCustomGeometry(pose, FusionShaders.FLARE_TYPE, (matrix, buffer) -> {
                // A soft halo around each glowing ball, gone once it has darkened.
                for (Ball ball : state.balls) {
                    float halo = .45F * ball.alpha() * (1 - ball.dark());
                    if (halo > .01F) FusionShaders.orbGlow(buffer, matrix, ball.pos(), camera.orientation, ball.radius() * 1.15F / .36F, ball.tint(),
                            state.time, halo, ball.spin());
                }
                if (state.glow > 0) {
                    FusionShaders.billboard(buffer, matrix, CENTRE, camera.orientation, .5F + .5F * state.glow, 0x9A0E14, state.time, .8F * state.glow, 0);
                }
                if (state.flash > 0) {
                    FusionShaders.billboard(buffer, matrix, CENTRE, camera.orientation, 1.4F, FusionCraftingEffects.ARC_GLOW, state.time, 1.3F * state.flash, state.flash);
                }
            });
        }
        if (!ShaderSettings.useShaders() && (!state.balls.isEmpty() || state.glow > 0 || state.flash > 0)) {
            // The same halos as plain soft sprites.
            collector.submitCustomGeometry(pose, DERenderTypes.halo(HALO), (matrix, buffer) -> {
                for (Ball ball : state.balls) {
                    float halo = .5F * ball.alpha() * (1 - ball.dark());
                    if (halo > .01F) halo(buffer, matrix, ball.pos(), camera.orientation, ball.radius() * 2.4F, ball.tint(), halo);
                }
                if (state.glow > 0) halo(buffer, matrix, CENTRE, camera.orientation, .5F + .5F * state.glow, 0x9A0E14, .8F * state.glow);
                if (state.flash > 0) halo(buffer, matrix, CENTRE, camera.orientation, 1.4F, FusionCraftingEffects.ARC_GLOW, state.flash);
            });
        }
        DEEffects.submitSparks(pose, collector, camera, state.sparks);
    }

    /** A soft camera-facing disc of half size {@code size} (glow vertex format), both windings. */
    private static void halo(VertexConsumer buffer, PoseStack.Pose pose, Vec3 centre, org.joml.Quaternionf facing, float size, int rgb, float alpha) {
        int colour = Math.clamp((int) (alpha * 255), 0, 255) << 24 | rgb & 0xFFFFFF;
        for (int corner : new int[]{0, 1, 2, 3, 3, 2, 1, 0}) {
            float u = corner == 1 || corner == 2 ? 1 : 0, v = corner > 1 ? 1 : 0;
            org.joml.Vector3f at = new org.joml.Vector3f((u * 2 - 1) * size, (v * 2 - 1) * size, 0).rotate(facing);
            buffer.addVertex(pose, (float) centre.x + at.x, (float) centre.y + at.y, (float) centre.z + at.z).setColor(colour).setUv(u, v)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
        }
    }

    @Override public boolean shouldRenderOffScreen() { return true; }
    @Override public int getViewDistance() { return 128; }
    /** NeoForge {@code getRenderBoundingBox} (erased signature); vanilla ignores it. Covers every injector in reach, so the balls and arcs stay drawn while the core itself is off screen. */
    public AABB getRenderBoundingBox(BlockEntity entity) { return new AABB(entity.getBlockPos()).inflate(REACH); }
}
