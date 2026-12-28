package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.obj.ObjModels;
import net.solarspire.draconicnext.common.guardian.ChaosImplosionEffect;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/**
 * The island implosion's wind-up (docs/next/guardian.md section 1.9), drawn from the effect's age as in the original
 * mod: every five ticks of the first second a burst of four shock spheres races outward and fades, at five seconds
 * another set of bursts closes back in on the crystal, and the boom is forty nested spheres growing for most of a minute.
 * Spheres are the reactor core mesh squashed to half height, drawn white and additive. The inward energy tracers are
 * {@link Tracer} particles.
 */
public final class ChaosImplosionRenderer extends EntityRenderer<ChaosImplosionEffect, ChaosImplosionRenderer.State> {
    private static final Identifier SPHERE = DraconicNext.id("models/obj/reactor_core_model.obj");
    /** Ticks a shock sphere lives; it grows (or shrinks) {@link #WAVE_GROWTH} blocks of scale per tick. */
    private static final int WAVE_LIFE = 50;
    private static final float WAVE_GROWTH = 8F;
    /** Each burst throws a sphere this many ticks apart, {@link #WAVES_PER_BURST} times. */
    private static final int WAVE_SPACING = 5, WAVES_PER_BURST = 4;
    private static final int BOOM_SHELLS = 40;
    private static final float BOOM_ALPHA = 0.4F;
    /** The boom holds its brightness until this age and has faded out by {@link #BOOM_GONE}. */
    private static final float BOOM_FADE_FROM = 500F, BOOM_GONE = 800F;
    private static final float SQUASH = 0.5F;

    public static final class State extends EntityRenderState {
        public float time;
        public float spin;
    }

    private final List<ObjModel.Quad> sphere;

    public ChaosImplosionRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.sphere = ObjModels.load(SPHERE).quads();
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(ChaosImplosionEffect entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.time = entity.tickCount + partialTicks;
        state.spin = (GuardianClient.clientTicks() + partialTicks) / 40F;
    }

    @Override
    public boolean shouldRender(ChaosImplosionEffect entity, Frustum frustum, double x, double y, double z, float partialTicks) { return true; }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        float time = state.time;
        pose.pushPose();
        pose.rotate(Axis.YP.rotation(state.spin));
        bursts(pose, collector, time, 0, ChaosImplosionEffect.EXPAND_UNTIL, false);
        bursts(pose, collector, time, ChaosImplosionEffect.CONTRACT_FROM, ChaosImplosionEffect.CONTRACT_UNTIL, true);
        float boom = time - ChaosImplosionEffect.BOOM_TICK;
        if (boom >= 0 && boom <= ChaosImplosionEffect.BOOM_LIFE) {
            float alpha = BOOM_ALPHA * Mth.clamp((BOOM_GONE - boom) / (BOOM_GONE - BOOM_FADE_FROM), 0F, 1F);
            if (alpha > 0F) {
                // Nested spheres all growing from the crystal at different rates: a bright core inside a huge faint shell.
                for (int i = BOOM_SHELLS; i > 0; i--) shell(pose, collector, boom / i * 4F, alpha);
            }
        }
        pose.popPose();
        super.submit(state, pose, collector, camera);
    }

    /** Bursts started every {@link #WAVE_SPACING} ticks from {@code from} until {@code until}, each throwing its spheres. */
    private void bursts(PoseStack pose, SubmitNodeCollector collector, float time, int from, int until, boolean contract) {
        for (int burst = from; burst < until; burst += WAVE_SPACING) {
            for (int k = 1; k <= WAVES_PER_BURST; k++) {
                float age = time - burst - k * WAVE_SPACING;
                if (age < 0F || age > WAVE_LIFE) continue;
                float life = age / WAVE_LIFE;
                float alpha = contract ? life * 0.5F : 0.5F - life * 0.5F;
                float scale = (contract ? WAVE_LIFE - age : age) * WAVE_GROWTH;
                shell(pose, collector, scale, alpha);
            }
        }
    }

    private void shell(PoseStack pose, SubmitNodeCollector collector, float scale, float alpha) {
        if (scale <= 0.01F || alpha <= 0.002F) return;
        int colour = GuardianRenderTypes.argb(1F, 1F, 1F, alpha);
        pose.pushPose();
        pose.scale(-scale, -scale * SQUASH, -scale);
        collector.submitCustomGeometry(pose, GuardianRenderTypes.additiveColor(), (spherePose, buffer) -> {
            for (ObjModel.Quad quad : sphere) {
                ObjModel.Vertex a = quad.a(), b = quad.b(), c = quad.c(), d = quad.d();
                GuardianRenderTypes.quad2(buffer, spherePose, a.x(), a.y(), a.z(), colour, b.x(), b.y(), b.z(), colour, c.x(), c.y(), c.z(), colour,
                        d.x(), d.y(), d.z(), colour);
            }
        });
        pose.popPose();
    }

    /** One client tick of tracers: ten glows from a 36 x 16 x 36 box round the crystal, flying straight into it. */
    static void spawnTracers(Entity vortex) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        RandomSource random = mc.level.getRandom();
        TextureAtlasSprite sprite = GuardianBeamParticle.sheet();
        Vec3 target = vortex.position();
        for (int i = 0; i < 10; i++) {
            double x = target.x + (random.nextDouble() - 0.5D) * 36D;
            double y = target.y + (random.nextDouble() - 0.5D) * 16D;
            double z = target.z + (random.nextDouble() - 0.5D) * 36D;
            mc.particleEngine.add(new Tracer(mc.level, x, y, z, target, 0.5D, sprite));
        }
    }

    /** A white glow flying straight into the crystal. */
    static final class Tracer extends SingleQuadParticle {
        private final Vec3 target;
        private final double speed;

        Tracer(ClientLevel level, double x, double y, double z, Vec3 target, double speed, TextureAtlasSprite sprite) {
            super(level, x, y, z, sprite);
            this.target = target;
            this.speed = speed;
            hasPhysics = false;
            gravity = 0;
            lifetime = 200;
            quadSize = 0.1F + random.nextFloat() * 0.1F;
        }

        @Override
        public void tick() {
            xo = x;
            yo = y;
            zo = z;
            Vec3 to = target.subtract(x, y, z);
            double dist = to.length();
            if (age++ > lifetime || dist < speed) {
                remove();
                return;
            }
            Vec3 motion = to.scale(speed / dist);
            setPos(x + motion.x, y + motion.y, z + motion.z);
        }

        @Override protected Layer getLayer() { return GuardianRenderTypes.ADDITIVE_PARTICLES; }
        @Override protected int getLightCoords(float partialTick) { return LightCoordsUtil.FULL_BRIGHT; }
        @Override protected float getU0() { return sprite.getU0(); }
        @Override protected float getU1() { return sprite.getU0() + (sprite.getU1() - sprite.getU0()) / 8F; }
        @Override protected float getV0() { return sprite.getV0(); }
        @Override protected float getV1() { return sprite.getV0() + (sprite.getV1() - sprite.getV0()) / 8F; }
    }
}
