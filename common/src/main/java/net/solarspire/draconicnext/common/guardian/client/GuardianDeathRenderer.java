package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.common.client.obj.ObjModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import java.util.List;
import java.util.Random;

import static net.solarspire.draconicnext.api.guardian.GuardianTimeline.*;

/**
 * The guardian's death as drawn by {@link DraconicGuardianRenderer} (docs/next/guardian.md section 1.8), following the
 * original mod's death layer: the failing roll and pitch of the body, the jitter of the buildup and the collapse into
 * the core; red-hot cracks growing out of the chest, fragments shed along the body that drift out and are reeled back
 * into the core, the core swelling through the disintegration and crushed in the collapse; and the fractured magenta
 * shockwave with its curtain and energy lances.
 */
final class GuardianDeathRenderer {
    private static final long EFFECT_SEED = 0xD34DCA05L;
    private static final int CRACK_SEGMENTS = 6;
    private static final int FRAGMENTS = 90;
    private static final float FRAGMENT_SIZE = 0.09F;
    private static final int WAVE_SEGMENTS = 96;
    /** Fixed jagged pattern of the wavefront: a broad rip frequency plus fine chipping, the same for every death. */
    private static final double[] WAVE_FRACTURE = new double[WAVE_SEGMENTS + 1];

    static {
        Random random = new Random(0xC4A05B1A57L);
        for (int i = 0; i < WAVE_SEGMENTS; i++) {
            double rip = Math.sin(i * 0.9D + random.nextDouble() * 6D) * 0.6D;
            WAVE_FRACTURE[i] = rip + random.nextDouble() - 0.5D;
        }
        WAVE_FRACTURE[WAVE_SEGMENTS] = WAVE_FRACTURE[0];
    }

    private GuardianDeathRenderer() {}

    /**
     * Body motion of the death, applied inside the body transform. Returns true once the body has collapsed away (from
     * the shockwave on, nothing of it is drawn).
     */
    static boolean applyBodyTransform(DraconicGuardianRenderer.State state, PoseStack pose) {
        float t = state.deathTicks;
        if (t <= 0F) return false;
        if (t >= SHOCKWAVE_TICK) return true;
        float spiral = progress(t, 0, SPIRAL_END);
        float reaction = progress(t, SPIRAL_END, REACTION_END);
        float suspension = progress(t, REACTION_END, SUSPENSION_END);
        // Rolling on failing wings, with violent lurches when a wing gives out; the suspension steadies it.
        float lurch = Math.max(0F, Mth.sin(spiral * Mth.PI * 4F) - 0.68F);
        float roll = Mth.sin(t * 0.06F) * (18F + reaction * 24F) + lurch * 70F;
        pose.mulPose(Axis.ZP.rotationDegrees(roll * (1F - suspension * 0.7F)));
        pose.mulPose(Axis.XP.rotationDegrees(Mth.sin(t * 0.09F) * (6F + reaction * 15F)));
        if (t >= DISINTEGRATION_END && t < BUILDUP_END) {
            // The remains shake, harder as the buildup goes on (a new offset every other tick).
            Random jitter = new Random(state.entityId * 31L + (long) (t / 2F));
            float buildup = progress(t, DISINTEGRATION_END, BUILDUP_END);
            pose.translate((jitter.nextFloat() - 0.5F) * buildup * 0.7F, (jitter.nextFloat() - 0.5F) * buildup * 0.45F,
                    (jitter.nextFloat() - 0.5F) * buildup * 0.7F);
        } else if (t >= BUILDUP_END) {
            float scale = Math.max(0.025F, 1F - smooth(progress(t, BUILDUP_END, SHOCKWAVE_TICK)));
            pose.scale(scale, scale, scale);
        }
        return false;
    }

    /** The death layer, drawn in the body frame (the caller has moved to the core height). */
    static void submitLayer(DraconicGuardianRenderer.State state, PoseStack pose, SubmitNodeCollector collector, List<ObjModel.Quad> sphere) {
        float t = state.deathTicks;
        // Drawn in the collapsing body's frame, so it shrinks with it; gone with the body at the shockwave.
        if (t <= 0F || t >= SHOCKWAVE_TICK) return;
        submitCracks(state, t, pose, collector);
        submitFragments(t, pose, collector);
        submitCore(t, pose, collector, sphere);
    }

    /** Cracks: jagged red lines growing out of the chest along the body and out to the wings, re-forming every three ticks. */
    private static void submitCracks(DraconicGuardianRenderer.State state, float t, PoseStack pose, SubmitNodeCollector collector) {
        float spread = progress(t, 0, BUILDUP_END);
        int arms = 6 + (int) (spread * 6F);
        float width = 1.5F + spread * 3F;
        long seed = EFFECT_SEED ^ state.entityId * 31L ^ (long) (t / 3F);
        collector.submitCustomGeometry(pose, RenderTypes.lines(), (linePose, buffer) -> {
            Random random = new Random(seed);
            for (int arm = 0; arm < arms; arm++) {
                double dx = (random.nextDouble() - 0.5D) * 2D, dy = (random.nextDouble() - 0.5D) * 0.5D, dz = (random.nextDouble() - 0.5D) * 2D;
                double length = (3D + random.nextDouble() * 6D) * (0.35D + spread);
                float px = 0, py = 0, pz = 0;
                int previous = 0;
                for (int segment = 0; segment <= CRACK_SEGMENTS; segment++) {
                    double along = segment / (double) CRACK_SEGMENTS;
                    double jitter = segment == 0 ? 0D : 0.45D;
                    float x = (float) (dx * length * along + (random.nextDouble() - 0.5D) * jitter);
                    float y = (float) (dy * length * along + (random.nextDouble() - 0.5D) * jitter);
                    float z = (float) (dz * length * along + (random.nextDouble() - 0.5D) * jitter);
                    // White-hot at the root, deep red along the arm, fading toward the tip.
                    int alpha = (int) (235F * (1F - (float) along * 0.55F));
                    int colour = alpha << 24 | 0xFF << 16 | (segment == 0 ? 190 : 30) << 8 | 40;
                    if (segment > 0) line(buffer, linePose, px, py, pz, previous, x, y, z, colour, width);
                    px = x;
                    py = y;
                    pz = z;
                    previous = colour;
                }
            }
        });
    }

    private static void line(VertexConsumer buffer, PoseStack.Pose pose, float ax, float ay, float az, int ca, float bx, float by, float bz, int cb, float width) {
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float length = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 1.0E-4F) return;
        dx /= length;
        dy /= length;
        dz /= length;
        buffer.addVertex(pose, ax, ay, az).setColor(ca).setNormal(pose, dx, dy, dz).setLineWidth(width);
        buffer.addVertex(pose, bx, by, bz).setColor(cb).setNormal(pose, dx, dy, dz).setLineWidth(width);
    }

    /** Fragments: released one after another along the body, drifting outward, then reeled back into the core. */
    private static void submitFragments(float t, PoseStack pose, SubmitNodeCollector collector) {
        float shed = progress(t, SUSPENSION_END, BUILDUP_END);
        if (shed <= 0F || t >= SHOCKWAVE_TICK) return;
        collector.submitCustomGeometry(pose, GuardianRenderTypes.additiveColor(), (fragmentPose, buffer) -> {
            Random random = new Random(EFFECT_SEED);
            float s = FRAGMENT_SIZE;
            for (int i = 0; i < FRAGMENTS; i++) {
                // Where it breaks off the model: wings out along x, tail back along z.
                double ox = (random.nextDouble() - 0.5D) * 16D, oy = (random.nextDouble() - 0.5D) * 3D, oz = (random.nextDouble() - 0.5D) * 22D;
                int green = 60 + random.nextInt(80);
                float release = Mth.clamp((shed - i / (float) FRAGMENTS * 0.6F) / 0.4F, 0F, 1F);
                if (release <= 0F) continue;
                double drift = Math.sin(Math.min(release, 0.5F) * Math.PI) * 3.5D;
                double reel = Math.max(0D, release - 0.45D) / 0.55D;
                double length = Math.max(Math.sqrt(ox * ox + oy * oy + oz * oz), 0.1D);
                double out = (1D + drift / length) * (1D - reel);
                float x = (float) (ox * out), y = (float) (oy * out), z = (float) (oz * out);
                int colour = (int) (255F * (1F - (float) reel * 0.4F)) << 24 | 0xFF << 16 | green << 8 | 40;
                // A small three-plane star so the fragment reads as a glowing point from every side.
                GuardianRenderTypes.quad2(buffer, fragmentPose, x - s, y - s, z, colour, x + s, y - s, z, colour, x + s, y + s, z, colour, x - s, y + s, z, colour);
                GuardianRenderTypes.quad2(buffer, fragmentPose, x, y - s, z - s, colour, x, y - s, z + s, colour, x, y + s, z + s, colour, x, y + s, z - s, colour);
                GuardianRenderTypes.quad2(buffer, fragmentPose, x - s, y, z - s, colour, x + s, y, z - s, colour, x + s, y, z + s, colour, x - s, y, z + s, colour);
            }
        });
    }

    /** The core: a red glow swelling through the disintegration, turning orange as it grows, crushed in the collapse. */
    private static void submitCore(float t, PoseStack pose, SubmitNodeCollector collector, List<ObjModel.Quad> sphere) {
        float swell = progress(t, SUSPENSION_END, BUILDUP_END);
        if (swell <= 0F || t >= SHOCKWAVE_TICK) return;
        float size = 0.35F + swell * swell * 3.8F;
        if (t >= BUILDUP_END) size = Math.max(0.08F, size * (1F - progress(t, BUILDUP_END, SHOCKWAVE_TICK)));
        int colour = GuardianRenderTypes.argb(1F, 0.08F + swell * 0.45F, 0.04F, 0.35F + swell * 0.6F);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotation(t * 0.03F));
        pose.scale(size, size, size);
        collector.submitCustomGeometry(pose, GuardianRenderTypes.additiveColor(), (corePose, buffer) -> {
            for (ObjModel.Quad quad : sphere) {
                ObjModel.Vertex a = quad.a(), b = quad.b(), c = quad.c(), d = quad.d();
                GuardianRenderTypes.quad2(buffer, corePose, a.x(), a.y(), a.z(), colour, b.x(), b.y(), b.z(), colour, c.x(), c.y(), c.z(), colour, d.x(), d.y(), d.z(),
                        colour);
            }
        });
        pose.popPose();
    }

    /**
     * The shockwave, in the entity frame: a flat wavefront racing out from the core whose edge is torn by a fixed jagged
     * pattern (smoothing out as it loses energy), a violet body dragged out behind it, an inner rebound, a short curtain
     * pulled up by the front and energy lances thrown out of the deepest fractures.
     */
    static void submitShockwave(DraconicGuardianRenderer.State state, PoseStack pose, SubmitNodeCollector collector) {
        float t = state.deathTicks;
        if (t < SHOCKWAVE_TICK) return;
        float life = progress(t, SHOCKWAVE_TICK, END_TICK);
        if (life >= 1F) return;
        double radius = SHOCKWAVE_RADIUS * Math.pow(life, 0.55D);
        float fade = 1F - life * life;
        double fracture = (1F - life) * 0.22F;
        double[] offsets = new double[WAVE_SEGMENTS + 1];
        for (int i = 0; i <= WAVE_SEGMENTS; i++) offsets[i] = WAVE_FRACTURE[i] * fracture;
        pose.pushPose();
        pose.translate(0D, CORE_HEIGHT, 0D);
        collector.submitCustomGeometry(pose, GuardianRenderTypes.additiveColor(), (wavePose, buffer) -> {
            band(buffer, wavePose, radius, offsets, -radius * 0.45D - 6D, 0D, -2D, fade * 0.4F, 0.45F, 0.1F, 0.9F);
            band(buffer, wavePose, radius, offsets, -2.5D, 2.5D, -2D, fade * 0.95F, 1F, 0.35F, 0.85F);
            band(buffer, wavePose, radius * 0.58D, offsets, -4D, 2D, -3D, fade * 0.35F, 0.7F, 0.15F, 1F);
            curtain(buffer, wavePose, radius, offsets, fade * 0.3F);
            lances(buffer, wavePose, radius, offsets, fade);
        });
        pose.popPose();
    }

    private static double cos(int segment) { return Math.cos(segment * Math.PI * 2D / WAVE_SEGMENTS); }
    private static double sin(int segment) { return Math.sin(segment * Math.PI * 2D / WAVE_SEGMENTS); }

    /** A flat band, solid at the torn edge and fading to nothing {@code inset} inside and {@code outset} outside it. */
    private static void band(VertexConsumer buffer, PoseStack.Pose pose, double radius, double[] offsets, double inset, double outset, double height,
            float alpha, float r, float g, float b) {
        if (radius <= 0D || alpha <= 0F) return;
        int clear = GuardianRenderTypes.argb(r, g, b, 0F), solid = GuardianRenderTypes.argb(r, g, b, alpha);
        float y = (float) height;
        for (int i = 0; i < WAVE_SEGMENTS; i++) {
            double c0 = cos(i), s0 = sin(i), c1 = cos(i + 1), s1 = sin(i + 1);
            double e0 = radius * (1D + offsets[i]), e1 = radius * (1D + offsets[i + 1]);
            double in0 = Math.max(0D, e0 + inset), in1 = Math.max(0D, e1 + inset);
            double out0 = e0 + Math.max(1D, outset), out1 = e1 + Math.max(1D, outset);
            GuardianRenderTypes.quad2(buffer, pose, (float) (c0 * in0), y, (float) (s0 * in0), clear, (float) (c0 * e0), y, (float) (s0 * e0), solid,
                    (float) (c1 * e1), y, (float) (s1 * e1), solid, (float) (c1 * in1), y, (float) (s1 * in1), clear);
            GuardianRenderTypes.quad2(buffer, pose, (float) (c0 * e0), y, (float) (s0 * e0), solid, (float) (c0 * out0), y, (float) (s0 * out0), clear,
                    (float) (c1 * out1), y, (float) (s1 * out1), clear, (float) (c1 * e1), y, (float) (s1 * e1), solid);
        }
    }

    /** A short wall dragged up by the front, tallest where the front runs furthest ahead, fading out with height. */
    private static void curtain(VertexConsumer buffer, PoseStack.Pose pose, double radius, double[] offsets, float alpha) {
        if (alpha <= 0F) return;
        double height = 5D + radius * 0.06D;
        int bottom = GuardianRenderTypes.argb(0.85F, 0.2F, 1F, alpha), top = GuardianRenderTypes.argb(0.5F, 0.05F, 0.8F, 0F);
        for (int i = 0; i < WAVE_SEGMENTS; i++) {
            double e0 = radius * (1D + offsets[i]), e1 = radius * (1D + offsets[i + 1]);
            float h0 = (float) (-2.5D + height * (1D + offsets[i] * 3D)), h1 = (float) (-2.5D + height * (1D + offsets[i + 1] * 3D));
            float x0 = (float) (cos(i) * e0), z0 = (float) (sin(i) * e0), x1 = (float) (cos(i + 1) * e1), z1 = (float) (sin(i + 1) * e1);
            GuardianRenderTypes.quad2(buffer, pose, x0, -2.5F, z0, bottom, x0, h0, z0, top, x1, h1, z1, top, x1, -2.5F, z1, bottom);
        }
    }

    /** Flat spikes thrown ahead of the front from its deepest fractures: wide at the front, tapering to a point. */
    private static void lances(VertexConsumer buffer, PoseStack.Pose pose, double radius, double[] offsets, float fade) {
        if (fade <= 0F) return;
        int base = GuardianRenderTypes.argb(1F, 0.3F, 0.9F, fade * 0.5F), tip = GuardianRenderTypes.argb(1F, 0.85F, 1F, 0F);
        double spread = radius * 0.012D + 0.6D;
        for (int i = 0; i < WAVE_SEGMENTS; i++) {
            if (offsets[i] <= 0.06D) continue;
            double c = cos(i), s = sin(i);
            double edge = radius * (1D + offsets[i]), reach = edge + radius * (0.05D + offsets[i]);
            float rx = (float) (c * reach), rz = (float) (s * reach);
            GuardianRenderTypes.quad2(buffer, pose, (float) (c * edge - s * spread), -2F, (float) (s * edge + c * spread), base,
                    (float) (c * edge + s * spread), -2F, (float) (s * edge - c * spread), base, rx, -2F, rz, tip, rx, -2F, rz, tip);
        }
    }
}
