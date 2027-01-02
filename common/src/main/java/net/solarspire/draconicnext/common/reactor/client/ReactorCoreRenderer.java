package net.solarspire.draconicnext.common.reactor.client;

import net.solarspire.draconicnext.api.reactor.ReactorPhase;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.obj.ObjModels;
import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.ShaderPacks;
import net.solarspire.draconicnext.common.client.shader.ShaderSettings;
import net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.List;

/**
 * Reactor core, beams and detonation. The core sphere is drawn at the fuel- and heat-dependent diameter through the
 * {@code reactor} shader, the containment corona on a copy {@link ReactorRendering#SHIELD_SCALE} times larger through
 * {@code reactor_shield}, and the stabilizer and injector beams as cones through {@code reactor_beam_e/i/o} (all
 * {@link DEShaders}). In the stellar collapse (the last twenty seconds of the fuse, {@link ReactorCollapse}) the
 * core contracts with irregular convulsions and burns blue-white, and a corona ({@code reactor_corona}, camera-facing) and an
 * accretion ring ({@code reactor_accretion}, in the stabilizer plane) form around it. During detonation only the
 * explosion effect is drawn ({@code explosion_*}). With the shader toggles off, textured fallbacks are used (the core still
 * contracts).
 */
public final class ReactorCoreRenderer implements BlockEntityRenderer<ReactorCoreBlockEntity, ReactorCoreRenderer.State> {
    public static final class State extends BlockEntityRenderState {
        float diameter, heat, unrest, shieldPower, shieldState, extractState, animation, shieldTime, time, power, collapse, collapseTime;
        boolean critical, beams;
        Direction.Axis ringAxis = Direction.Axis.Y;
        float detonation = -1;
        /** Camera position relative to the core centre (the haze thins out around a viewer inside it). */
        float camX, camY, camZ;
        int radius, beamCount;
        final float[][] beamOffsets = new float[6][3];
        final Direction[] beamFacing = new Direction[6];
        final boolean[] beamInjector = new boolean[6];
    }
    /** Non-shader beam colours: containment field, extraction and injector energy. */
    private static final int FIELD_BEAM = 0x3CC8FF, EXTRACT_BEAM = 0xFF8C1E, ENERGY_BEAM = 0xFF2A48;
    /** Beam tube widths (blocks) at the component end: field, extraction, energy. */
    private static final float FIELD_WIDTH = 0.34F, EXTRACT_WIDTH = 0.24F, ENERGY_WIDTH = 0.12F;
    /**
     * Shader cone mouths as fractions of the core radius: {depth of the mouth's centre from the core centre, mouth radius}.
     * Every mouth ring lies about 0.95 core radii from the centre, inside the opaque core, so no cone shows an end edge.
     */
    /** Core radii before the field beam's end over which it dissolves into the core. */
    private static final float FIELD_DISSOLVE = 1.1F;
    /** Strength of the non-shader beams under a shader pack. */
    private static final float PACK_BEAM = 0.35F;
    private static final float[] FIELD_MOUTH = {0.62F, 0.72F}, EXTRACT_MOUTH = {0.85F, 0.4F}, INJECTOR_MOUTH = {0.82F, 0.45F};
    private final List<ObjModel.Quad> sphere;
    /** The detonation's flattened shapes are hundreds of blocks wide: a fine sphere keeps their edges round. */
    private static final List<ObjModel.Quad> BLAST_SPHERE = ReactorRendering.uvSphere(128, 48);
    public ReactorCoreRenderer(BlockEntityRendererProvider.Context context) { sphere = ObjModels.load(ReactorRendering.CORE_MESH).quads(); }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(ReactorCoreBlockEntity core, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(core, state, partialTick, camera, overlay);
        var reactor = core.controller().snapshot();
        state.diameter = (float) core.controller().coreDiameter();
        state.heat = ReactorRendering.coreHeat(reactor.temperature());
        state.shieldPower = reactor.maxContainment() > 0 ? (float) (reactor.containment() / reactor.maxContainment()) : 0;
        state.shieldState = core.shieldAnimationState;
        state.extractState = core.extractAnimationState;
        state.animation = (core.coreAnimation + partialTick * core.shaderAnimationState) / 20F;
        state.shieldTime = (core.shieldAnimation + partialTick * core.shieldAnimationState) / 20F;
        state.time = core.clientTicks + partialTick;
        state.critical = reactor.phase() == ReactorPhase.BEYOND_HOPE;
        state.unrest = ReactorRendering.coreUnrest(reactor.stress(), state.critical);
        state.power = ReactorRendering.shellPower(state.shieldPower, state.shieldState, state.critical);
        state.collapse = ReactorCollapse.progress(core, partialTick);
        state.diameter *= ReactorCollapse.contraction(state.collapse, state.time, ReactorCollapse.seed(core.getBlockPos()));
        state.ringAxis = core.stabilizerAxis();
        // The collapse shaders' own clock: seconds, wrapped at 1000 s (a collapse lasts twenty).
        state.collapseTime = (state.time / 20F) % 1000F;
        state.detonation = core.detonationAge() < 0 ? -1 : core.detonationAge() + partialTick;
        state.radius = state.detonation >= 0 ? core.explosionRadius() : 0;
        state.camX = (float) (camera.x - core.getBlockPos().getX() - 0.5);
        state.camY = (float) (camera.y - core.getBlockPos().getY() - 0.5);
        state.camZ = (float) (camera.z - core.getBlockPos().getZ() - 0.5);
        state.beams = reactor.phase() != ReactorPhase.INVALID && core.shieldAnimationState > 0;
        state.beamCount = 0;
        if (!state.beams) return;
        for (Direction direction : Direction.values()) {
            var component = core.componentAt(direction);
            if (component == null) continue;
            int i = state.beamCount++;
            var offset = component.getBlockPos().subtract(core.getBlockPos());
            state.beamOffsets[i][0] = offset.getX(); state.beamOffsets[i][1] = offset.getY(); state.beamOffsets[i][2] = offset.getZ();
            state.beamFacing[i] = component.facing();
            state.beamInjector[i] = component.injector();
        }
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        if (state.detonation >= 0) {
            explosion(state, pose, collector);
            pose.popPose();
            return;
        }
        if (state.beams && state.beamCount > 0) beams(state, pose, collector);
        pose.pushPose();
        pose.rotate(Axis.YP.rotation(state.time / 300F));
        pose.scale(state.diameter, state.diameter, state.diameter);
        core(pose, collector, sphere, state.animation, state.heat, state.unrest, state.collapse);
        if (state.shieldState > 0) shield(pose, collector, sphere, state.shieldTime, state.power);
        pose.popPose();
        if (state.collapse > 0) collapse(state, pose, collector, camera.orientation);
        pose.popPose();
    }

    /** Corona half-size and accretion ring half-size in (contracted) core radii; the shaders assume these. */
    private static final float CORONA_EXTENT = 4, ACCRETION_EXTENT = 3.4F;

    /**
     * The collapse's corona (a camera-facing square of {@link #CORONA_EXTENT} core radii) and accretion ring (a square in
     * the stabilizer plane). Texture coordinates carry the position in core radii; params = (clock in seconds, collapse, 1).
     */
    private static void collapse(State state, PoseStack pose, SubmitNodeCollector collector, Quaternionf orientation) {
        float radius = state.diameter / 2;
        if (!ShaderSettings.useShaders()) {
            float glow = Math.clamp(state.collapse, 0, 1);
            halo(pose, collector, orientation, radius * CORONA_EXTENT, ARGB.colorFromFloat(0.75F * glow, 0.45F, 0.65F, 1));
            halo(pose, collector, orientation, radius * 2, ARGB.colorFromFloat(0.9F * glow, 0.9F, 0.95F, 1));
            return;
        }
        Vector3f right = orientation.transform(new Vector3f(1, 0, 0)), up = orientation.transform(new Vector3f(0, 1, 0));
        square(pose, collector, DEShaders.REACTOR_ACCRETION_TYPE, axisVector(state.ringAxis, true), axisVector(state.ringAxis, false), radius,
                ACCRETION_EXTENT, state.collapseTime, state.collapse);
        square(pose, collector, DEShaders.REACTOR_CORONA_TYPE, right, up, radius, CORONA_EXTENT, state.collapseTime, state.collapse);
    }
    /** Non-shader glow: a soft camera-facing disc, both windings. */
    private static void halo(PoseStack pose, SubmitNodeCollector collector, Quaternionf orientation, float size, int colour) {
        Vector3f right = orientation.transform(new Vector3f(size, 0, 0)), up = orientation.transform(new Vector3f(0, size, 0));
        collector.submitCustomGeometry(pose, DERenderTypes.halo(ReactorRendering.HALO), (matrix, buffer) -> {
            int[] order = {0, 1, 2, 3, 3, 2, 1, 0};
            for (int corner : order) {
                float u = corner == 1 || corner == 2 ? 1 : 0, v = corner > 1 ? 1 : 0, a = u * 2 - 1, b = v * 2 - 1;
                buffer.addVertex(matrix, right.x * a + up.x * b, right.y * a + up.y * b, right.z * a + up.z * b).setColor(colour).setUv(u, v)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(matrix, 0, 1, 0);
            }
        });
    }
    /** The two in-plane unit vectors of the plane perpendicular to {@code axis}. */
    private static Vector3f axisVector(Direction.Axis axis, boolean first) {
        return switch (axis) {
            case X -> first ? new Vector3f(0, 0, 1) : new Vector3f(0, 1, 0);
            case Y -> first ? new Vector3f(1, 0, 0) : new Vector3f(0, 0, 1);
            case Z -> first ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
        };
    }
    private static void square(PoseStack pose, SubmitNodeCollector collector, RenderType type, Vector3f a, Vector3f b, float radius, float extent,
            float time, float collapse) {
        float size = radius * extent;
        collector.submitCustomGeometry(pose, type, (matrix, buffer) -> {
            float[] su = {-1, 1, 1, -1}, sv = {-1, -1, 1, 1};
            for (int i = 0; i < 4; i++) {
                float x = (a.x * su[i] + b.x * sv[i]) * size, y = (a.y * su[i] + b.y * sv[i]) * size, z = (a.z * su[i] + b.z * sv[i]) * size;
                DEShaders.params(buffer.addVertex(matrix, x, y, z).setColor(-1).setUv(su[i] * extent, sv[i] * extent), time, collapse, 1);
            }
        });
    }

    /**
     * Unit-diameter core: the {@code reactor.fsh} plasma ({@code time} = animation clock in seconds, {@code heat} =
     * {@link ReactorRendering#coreHeat}, {@code unrest} = {@link ReactorRendering#coreUnrest}).
     */
    static void core(PoseStack pose, SubmitNodeCollector collector, List<ObjModel.Quad> sphere, float time, float heat, float unrest) {
        core(pose, collector, sphere, time, heat, unrest, 0);
    }
    /** As above for a collapsing core: vertex green = 1 - collapse (the world shader turns it blue-white, then white-hot). */
    static void core(PoseStack pose, SubmitNodeCollector collector, List<ObjModel.Quad> sphere, float time, float heat, float unrest, float collapse) {
        if (ShaderSettings.useItemShaders()) {
            ReactorRendering.submitShaderMesh(pose, collector, DEShaders.REACTOR_CORE_TYPE, sphere, DEShaders.wrap(time, ReactorRendering.CORE_PERIOD),
                    heat, unrest, ARGB.colorFromFloat(1, 1, 1 - Math.clamp(collapse, 0, 1), 1), false);
        } else {
            ReactorRendering.submitMesh(pose, collector, ReactorRendering.CORE_FALLBACK, sphere, 1, ReactorRendering.plainCoreColour(heat, unrest, collapse), true);
        }
    }
    /**
     * The containment field: {@code reactor_shield.fsh}, a corona on a sphere {@link ReactorRendering#SHIELD_SCALE} times
     * the core, or (without shaders) a tinted texture 6% larger than the core.
     */
    static void shield(PoseStack pose, SubmitNodeCollector collector, List<ObjModel.Quad> sphere, float time, float power) {
        pose.pushPose();
        if (ShaderSettings.useShaders()) {
            pose.scale(ReactorRendering.SHIELD_SCALE, ReactorRendering.SHIELD_SCALE, ReactorRendering.SHIELD_SCALE);
            ReactorRendering.submitShaderMesh(pose, collector, DEShaders.REACTOR_SHIELD_TYPE, sphere, DEShaders.wrap(time, ReactorRendering.SHIELD_PERIOD),
                    power, 0, false);
        } else {
            pose.scale(1.06F, 1.06F, 1.06F);
            ReactorRendering.submitMesh(pose, collector, ReactorRendering.SHIELD_FALLBACK, sphere, 1, ARGB.colorFromFloat(1, 0.2F, 0.55F, 1), false);
        }
        pose.popPose();
    }

    /**
     * Field (outer, {@code reactor_beam_i}) and extraction (inner, {@code reactor_beam_o}) beams from stabilizers, energy
     * beams ({@code reactor_beam_e}) from injectors. With shaders each beam is one cone from the component's emitter
     * that widens toward the core and ends with its mouth ring just inside the core sphere (mouth depth and radius per
     * kind below, as fractions of the core radius), so it visibly pours into the core with no end edge. Without shaders,
     * the textured fallback keeps its collar-and-tube shape.
     */
    private static void beams(State state, PoseStack pose, SubmitNodeCollector collector) {
        float coreSize = state.diameter / 2.2F, radius = state.diameter / 2, fx = state.shieldState, extract = state.extractState;
        boolean shaders = ShaderSettings.useReactorBeamShaders();
        float time = DEShaders.wrap(state.time * 0.02, ReactorRendering.BEAM_PERIOD);
        float texOffset = state.time / -120F;
        // Shader packs light the additive strips up until they are plain white.
        float plainBeam = ShaderPacks.plain() ? PACK_BEAM : 1;
        for (int i = 0; i < state.beamCount; i++) {
            Direction f = state.beamFacing[i];
            float[] o = state.beamOffsets[i];
            float dist = Mth.sqrt(o[0] * o[0] + o[1] * o[1] + o[2] * o[2]);
            // Beams leave the component's emitter face, a little inside the block.
            float sx = o[0] - f.getStepX() * 0.3F, sy = o[1] - f.getStepY() * 0.3F, sz = o[2] - f.getStepZ() * 0.3F;
            float reach = dist + 0.3F;
            if (shaders) {
                if (state.beamInjector[i]) {
                    shaderCone(collector, pose, DEShaders.REACTOR_BEAM_E_TYPE, sx, sy, sz, f, ENERGY_WIDTH, radius * INJECTOR_MOUTH[1],
                            reach - radius * INJECTOR_MOUTH[0], time, fx, fx, 0);
                    continue;
                }
                if (extract > 0) shaderCone(collector, pose, DEShaders.REACTOR_BEAM_O_TYPE, sx, sy, sz, f, EXTRACT_WIDTH, radius * EXTRACT_MOUTH[1],
                        reach - radius * EXTRACT_MOUTH[0], time, extract, extract, 0);
                // Field beams dissolve over about one core radius before the sphere instead of cutting into it.
                float fieldLength = Math.max(0.5F, reach - radius * FIELD_MOUTH[0]);
                shaderCone(collector, pose, DEShaders.REACTOR_BEAM_I_TYPE, sx, sy, sz, f, FIELD_WIDTH, radius * FIELD_MOUTH[1],
                        reach - radius * FIELD_MOUTH[0], time, fx, fx, Math.min(0.9F, radius * FIELD_DISSOLVE / fieldLength));
                continue;
            }
            if (state.beamInjector[i]) {
                float collar = 0.55F, tx = sx + f.getStepX() * collar, ty = sy + f.getStepY() * collar, tz = sz + f.getStepZ() * collar;
                float longLength = Math.max(0, dist - collar - coreSize * 1.1F), end = coreSize * 0.6F;
                texturePiece(collector, pose, ReactorRendering.ENERGY_BEAM_FALLBACK, sx, sy, sz, tx, ty, tz, f, ENERGY_WIDTH, ENERGY_WIDTH, collar,
                        ENERGY_WIDTH, end, longLength, texOffset, ENERGY_BEAM, fx * plainBeam);
                continue;
            }
            float collar = 0.75F, tx = sx + f.getStepX() * collar, ty = sy + f.getStepY() * collar, tz = sz + f.getStepZ() * collar;
            float innerLength = Math.max(0, dist - collar - coreSize * 1.2F), outerLength = Math.max(0, dist - collar - coreSize * 0.9F);
            texturePiece(collector, pose, ReactorRendering.BEAM_FALLBACK, sx, sy, sz, tx, ty, tz, f, FIELD_WIDTH, FIELD_WIDTH, collar, FIELD_WIDTH,
                    coreSize * 0.95F, outerLength, texOffset, FIELD_BEAM, fx * plainBeam);
            texturePiece(collector, pose, ReactorRendering.BEAM_FALLBACK, sx, sy, sz, tx, ty, tz, f, EXTRACT_WIDTH, EXTRACT_WIDTH, collar,
                    EXTRACT_WIDTH, coreSize * 0.45F, innerLength, -texOffset, EXTRACT_BEAM, fx * plainBeam);
        }
    }
    /** A shader beam cone of at least half a block (a component pressed against a swollen core still shows its beam start). */
    private static void shaderCone(SubmitNodeCollector collector, PoseStack pose, RenderType type, float sx, float sy, float sz, Direction f,
            float startRadius, float endRadius, float length, float time, float power, float startup, float coreFade) {
        float cone = Math.max(0.5F, length);
        collector.submitCustomGeometry(pose, type, (matrix, buffer) ->
                ReactorRendering.shaderBeam(matrix, buffer, sx, sy, sz, f, startRadius, endRadius, cone, time, power, startup, coreFade));
    }
    private static void texturePiece(SubmitNodeCollector collector, PoseStack pose, RenderType type, float sx, float sy, float sz, float tx, float ty, float tz,
            Direction f, float shortStart, float shortEnd, float shortLength, float longStart, float longEnd, float longLength, float texOffset, int rgb, float alpha) {
        collector.submitCustomGeometry(pose, type, (matrix, buffer) -> {
            ReactorRendering.textureBeam(matrix, buffer, sx, sy, sz, f, shortStart, shortEnd, shortLength, texOffset, rgb, 0, alpha);
            ReactorRendering.textureBeam(matrix, buffer, tx, ty, tz, f, longStart, longEnd, longLength, texOffset + 0.1F, rgb, alpha, 0);
        });
    }

    /** Leading shock waves: start tick and lifetime. */
    private static final int[][] LEADING_WAVES = {{0, 34}, {5, 40}, {12, 48}};
    /** Blast waves: count, first start tick, start spacing, base lifetime and lifetime added per wave. */
    private static final int BLAST_WAVES = 4, BLAST_START = 24, BLAST_SPACING = 5, BLAST_LIFE = 140, BLAST_LIFE_STEP = 12;
    /** The fireball grows for {@link #FIREBALL_GROW} ticks and has faded by {@link #FIREBALL_END}. */
    private static final float FIREBALL_GROW = 45, FIREBALL_END = 70;

    /**
     * Detonation: a stack of white haze domes that thin out over the effect, the fireball
     * ({@code explosion_core_effect}) that swells and then burns out, three leading shock waves
     * ({@code explosion_leading_wave}) racing to the blast radius, and four blast waves ({@code explosion_blast_wave})
     * that roll out behind them, each taller than the last. All are two-sided flattened spheres scaled from the blast
     * radius; without shaders the same shapes are drawn in flat colours.
     */
    private void explosion(State state, PoseStack pose, SubmitNodeCollector collector) {
        float age = state.detonation, radius = state.radius;
        float progress = age / ReactorCoreBlockEntity.DETONATION_EFFECT_TICKS;
        float haze = 0.12F * Math.clamp((1 - progress) * 4, 0, 1);
        if (haze > 0) {
            float across = (float) Math.sqrt(state.camX * state.camX + state.camZ * state.camZ);
            for (int i = 1; i <= 5; i++) {
                float width = radius * (1.2F + i * 0.5F), height = radius * 0.04F * i;
                // Seen from inside, a layer's flat top and bottom cut the crater walls in hard bands: it fades out round a
                // viewer within its footprint.
                float inside = Math.clamp(1 - across / (width * 0.5F), 0, 1) * Math.clamp(1 - Math.abs(state.camY) / Math.max(1, height * 2), 0, 1);
                float alpha = haze * (1 - smooth(inside));
                if (alpha > 0.002F) flattened(pose, collector, width, height, ARGB.colorFromFloat(alpha, 1, 1, 1));
            }
        }
        boolean shaders = ShaderSettings.useShaders();
        if (age <= FIREBALL_END) {
            float grow = Math.min(1, age / FIREBALL_GROW), size = radius * 0.3F * (1 - (1 - grow) * (1 - grow));
            float alpha = age > FIREBALL_GROW ? 1 - (age - FIREBALL_GROW) / (FIREBALL_END - FIREBALL_GROW) : 1;
            float burn = Math.clamp((age - 25) / 30F, 0, 1) * 1.8F;
            if (shaders) flattened(pose, collector, DEShaders.EXPLOSION_CORE_EFFECT_TYPE, size, size * 0.6F, explosionTime(state.time, 0), burn, alpha);
            else {
                float cool = Math.min(1, burn);
                flattened(pose, collector, size * 0.8F, size * 0.48F, ARGB.colorFromFloat(alpha * 0.9F, 1, 0.95F - 0.35F * cool, 0.8F - 0.65F * cool));
                flattened(pose, collector, size, size * 0.6F, ARGB.colorFromFloat(alpha * 0.55F, 1, 0.6F - 0.3F * cool, 0.2F - 0.15F * cool));
            }
        }
        for (int i = 0; i < LEADING_WAVES.length; i++) {
            float local = age - LEADING_WAVES[i][0], life = LEADING_WAVES[i][1];
            if (local < 0 || local > life) continue;
            float t = local / life, reach = 1 - (1 - t) * (1 - t);
            if (shaders) flattened(pose, collector, DEShaders.EXPLOSION_LEADING_WAVE_TYPE, radius * reach * 2, 1.5F, explosionTime(state.time, (i + 1) * 2711F), t * 2.5F,
                    (1 - t) * (1 - t));
            else flattened(pose, collector, radius * reach * 2, 1.5F, ARGB.colorFromFloat(0.5F * (1 - t) * (1 - t), 1, 0.95F, 0.85F));
        }
        for (int wave = 0; wave < BLAST_WAVES; wave++) {
            float local = age - BLAST_START - wave * BLAST_SPACING, life = BLAST_LIFE + wave * BLAST_LIFE_STEP;
            if (local < 0 || local > life) continue;
            float t = local / life;
            // Fade out while the ring cools to smoke, so no dark band is left standing over the crater.
            float alpha = Math.min(Math.clamp(local / 25F, 0, 1), 1 - t) * (1 - smooth(Math.clamp((t - 0.45F) / 0.55F, 0, 1)));
            if (alpha <= 0.002F) continue;
            float width = radius * t * 2, height = radius * 0.18F * t * (wave + 1), smoke = Math.min(1, t * 1.6F);
            if (shaders) flattened(pose, collector, DEShaders.EXPLOSION_BLAST_WAVE_TYPE, width, height, explosionTime(state.time, (wave + 1) * 1543F), t, alpha);
            else flattened(pose, collector, width, height, ARGB.colorFromFloat(0.35F * alpha, 1 - 0.5F * smoke, 0.6F - 0.14F * smoke, 0.25F + 0.17F * smoke));
        }
    }
    private static float smooth(float t) { return t * t * (3 - 2 * t); }
    /** Shader clock for the explosion parts: a tenth of the tick count, offset per part, wrapped on the noise period. */
    private static float explosionTime(float ticks, float offset) { return DEShaders.wrap((ticks + offset) / 10D, ReactorRendering.EXPLOSION_PERIOD); }
    private void flattened(PoseStack pose, SubmitNodeCollector collector, float width, float height, int colour) {
        if (width <= 0) return;
        pose.pushPose();
        pose.scale(width, Math.max(0.05F, height), width);
        ReactorRendering.submitMesh(pose, collector, ReactorRendering.HAZE, BLAST_SPHERE, 1, colour, true);
        pose.popPose();
    }
    private void flattened(PoseStack pose, SubmitNodeCollector collector, RenderType type, float width, float height, float time, float scale, float alpha) {
        if (width <= 0) return;
        pose.pushPose();
        pose.scale(width, Math.max(0.05F, height), width);
        ReactorRendering.submitShaderMesh(pose, collector, type, BLAST_SPHERE, time, scale, alpha, true);
        pose.popPose();
    }

    @Override public boolean shouldRenderOffScreen() { return true; }
    /** The detonation reaches hundreds of blocks; it must not pop out while its waves are still on their way. */
    @Override public int getViewDistance() { return 1024; }
}
