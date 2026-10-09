package net.solarspire.draconicnext.common.client.render;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.EnergyInfuserBlockEntity;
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
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import java.util.Random;

/**
 * Energy infuser renderer: four rotating decoration wings and a cap plate around the charging item, which spins
 * above the infuser, plus the ParticleInfuser streams while an item charges.
 */
public final class EnergyInfuserRenderer implements BlockEntityRenderer<EnergyInfuserBlockEntity, EnergyInfuserRenderer.State> {
    private static final Identifier DECORATION = DraconicNext.id("textures/blocks/energy_infuser/energy_infuser_decoration.png");
    private static final float PIXEL = 1F / 128F;

    /** Client state: wing rotation (its speed follows the synced spin-up) and the charging particles. */
    public static final class Effects {
        float rotation;
        final DEEffects.SparkList sparks = new DEEffects.SparkList();
        final Random random = new Random();
    }
    public static void tick(EnergyInfuserBlockEntity infuser) {
        Effects effects = infuser.clientEffects() instanceof Effects existing ? existing : new Effects();
        infuser.clientEffects(effects);
        effects.sparks.tick();
        if (!infuser.charging()) return;
        effects.rotation += .5F + 1.5F * infuser.spin() / DraconicNext.core().machineRules().infuserMaxSpin();
        var pos = infuser.getBlockPos();
        Vec3 target = Vec3.atLowerCornerOf(pos).add(.5, .7, .5);
        for (int i = 0; i < 4; i++) {
            double angle = effects.rotation / 180 * Math.PI + i * (Math.PI / 2);
            effects.sparks.add(new InfuserParticle(effects.random, Vec3.atLowerCornerOf(pos).add(.5 + Math.sin(angle) * .33, .8, .5 + Math.cos(angle) * .33), target, false));
            double radius = .4 + effects.random.nextDouble() * .7, height = effects.random.nextDouble() * .45;
            effects.sparks.add(new InfuserParticle(effects.random, Vec3.atLowerCornerOf(pos).add(.5 + Math.sin(angle) * radius, .45 + height, .5 + Math.cos(angle) * radius), target, true));
        }
    }

    /** Charging particles: orange glow and cyan sparks drifting into the item. */
    private static final class InfuserParticle extends DEEffects.Spark {
        private final Vec3 target;
        private final boolean spark;
        InfuserParticle(Random random, Vec3 pos, Vec3 target, boolean spark) {
            super(random, pos);
            this.target = target;
            this.spark = spark;
            maxAge = 60;
            scale = .5F;
            if (spark) { red = 0; green = 1; blue = 1; } else { red = 1; green = .2F; blue = 0; texY = 0; texX = 0; randomFrame = false; }
        }
        @Override protected void update() {
            Vec3 here = new Vec3(x, y, z), dir = target.subtract(here);
            double distance = dir.length();
            if (distance > 0) { dir = dir.scale(.01 / distance); x += dir.x; y += dir.y; z += dir.z; }
            if (!spark) {
                scale -= .01F;
                if (distance < .01 || scale <= 0) removed = true;
                return;
            }
            if (age < 1) { scale = 2; alpha = .2F; texY = 0; texX = 0; }
            else if (age == 3) { texY = 1; scale = .5F; alpha = 1; }
            scale -= .01F;
            if (distance < .01) { scale = 2; alpha = .2F; texY = 0; texX = 0; }
            if (scale <= 0) removed = true;
        }
    }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        float rotation;
        float[] sparks = new float[0];
    }
    private final ItemModelResolver items;
    public EnergyInfuserRenderer(BlockEntityRendererProvider.Context context) { items = context.itemModelResolver(); }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(EnergyInfuserBlockEntity infuser, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(infuser, state, partialTick, camera, overlay);
        items.updateForTopItem(state.item, infuser.getItem(0), ItemDisplayContext.FIXED, infuser.getLevel(), null, infuser.getBlockPos().hashCode());
        if (infuser.clientEffects() instanceof Effects effects) {
            state.rotation = effects.rotation + (infuser.charging() ? partialTick : 0);
            state.sparks = effects.sparks.extract(infuser.getBlockPos(), partialTick);
        } else {
            state.rotation = 0;
            state.sparks = new float[0];
        }
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        submitWings(state, pose, collector);
        if (!state.item.isEmpty()) {
            pose.pushPose();
            pose.translate(.5, .7, .5);
            pose.scale(.5F, .5F, .5F);
            pose.mulPose(Axis.YN.rotationDegrees(state.rotation));
            state.item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
        DEEffects.submitSparks(pose, collector, camera, state.sparks);
    }

    /** The first wing turns with the infuser, the rest follow at 90 degree steps, then the cap plate. */
    private static void submitWings(State state, PoseStack pose, SubmitNodeCollector collector) {
        var type = RenderTypes.entityCutout(DECORATION);
        int light = state.lightCoords;
        pose.pushPose();
        pose.translate(-.64F, .365F, .51F);
        pose.scale(.7F, .7F, .7F);
        float shift = .025F;
        for (int wing = 0; wing < 4; wing++) {
            pose.translate(1.62F, 0, -shift);
            pose.mulPose(Axis.YP.rotationDegrees(wing == 0 ? state.rotation : 90));
            pose.translate(-1.62F, 0, shift);
            collector.submitCustomGeometry(pose, type, (matrix, buffer) -> sprite(matrix, buffer, 92 * PIXEL, 0, 0, 51 * PIXEL, 92, 51, .0625F, light));
        }
        pose.translate(1.26F, 0, .31F);
        pose.mulPose(Axis.YP.rotationDegrees(90));
        pose.mulPose(Axis.XP.rotationDegrees(90));
        pose.scale(1.4F, 1.4F, 1.4F);
        collector.submitCustomGeometry(pose, type, (matrix, buffer) -> sprite(matrix, buffer, 33 * PIXEL, 51 * PIXEL, 0, 83 * PIXEL, 32, 32, .0625F, light));
        pose.popPose();
    }

    /** An extruded sprite (front, back and one edge strip per texel column and row). */
    private static void sprite(PoseStack.Pose m, VertexConsumer b, float maxU, float minV, float minU, float maxV, int width, int height, float thickness, int light) {
        float pix = 1F / 64F, w = width * pix, h = height * pix, back = -thickness;
        quad(m, b, light, 0, 0, 1, new float[][]{{0, 0, 0, maxU, maxV}, {w, 0, 0, minU, maxV}, {w, h, 0, minU, minV}, {0, h, 0, maxU, minV}});
        quad(m, b, light, 0, 0, -1, new float[][]{{0, h, back, maxU, minV}, {w, h, back, minU, minV}, {w, 0, back, minU, maxV}, {0, 0, back, maxU, maxV}});
        float halfU = .5F * (maxU - minU) / width, halfV = .5F * (maxV - minV) / height;
        for (int k = 0; k < width; k++) {
            float u = maxU + (minU - maxU) * k / width - halfU, d = k * pix, d1 = (k + 1) * pix;
            quad(m, b, light, -1, 0, 0, new float[][]{{d, 0, back, u, maxV}, {d, 0, 0, u, maxV}, {d, h, 0, u, minV}, {d, h, back, u, minV}});
            quad(m, b, light, 1, 0, 0, new float[][]{{d1, h, back, u, minV}, {d1, h, 0, u, minV}, {d1, 0, 0, u, maxV}, {d1, 0, back, u, maxV}});
        }
        for (int k = 0; k < height; k++) {
            float v = maxV + (minV - maxV) * k / height - halfV, d = k * pix, d1 = (k + 1) * pix;
            quad(m, b, light, 0, 1, 0, new float[][]{{0, d1, 0, maxU, v}, {w, d1, 0, minU, v}, {w, d1, back, minU, v}, {0, d1, back, maxU, v}});
            quad(m, b, light, 0, -1, 0, new float[][]{{w, d, 0, minU, v}, {0, d, 0, maxU, v}, {0, d, back, maxU, v}, {w, d, back, minU, v}});
        }
    }
    private static void quad(PoseStack.Pose m, VertexConsumer b, int light, float nx, float ny, float nz, float[][] vertices) {
        for (float[] v : vertices) b.addVertex(m, v[0], v[1], v[2]).setColor(-1).setUv(v[3], v[4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(m, nx, ny, nz);
    }
}
