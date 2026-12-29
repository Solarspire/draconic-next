package net.solarspire.draconicnext.common.client.render.energy;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.EnergyCoreColour;
import net.solarspire.draconicnext.common.block.EnergyCoreBlockEntity;
import net.solarspire.draconicnext.common.client.ClientRegistrar;
import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import net.solarspire.draconicnext.common.client.render.gpu.GpuDraw;
import net.solarspire.draconicnext.common.client.render.gpu.GpuMesh;
import net.solarspire.draconicnext.common.client.render.gpu.GpuMeshes;
import net.solarspire.draconicnext.common.client.render.gpu.RenderPath;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.ShaderSettings;
import net.solarspire.draconicnext.common.mixin.client.RenderTypeInvoker;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Stabilizer conduits of the energy core (docs/next/energy-core.md section 8): a round tube from the emitter face of every
 * stabilizer the core uses into the sphere (single stabilizers one tube, large 3x3 rings a thicker tube with three thin
 * ones around it), in the core's own charge colour ({@link #chargeRgb}), so beams and core always match and change
 * together as the core charges.
 * <p>
 * With shaders the tubes run {@code shaders/core/energy_core_beam.{vsh,fsh}} ({@link DEShaders#FX3N} layout), shaded as
 * a glowing volume from the view ray through the cylinder (glow sheath, white-hot filament, bright silhouette wall), with
 * three helical strands on the surface and pulses carried from the stabilizer into the core. Additive, both faces,
 * depth tested, no depth writes, faded by world fog and drawn after translucent terrain ({@link DERenderTypes#afterTerrain}).
 * Without shaders: the same tubes in plain additive colour, shaded per vertex by how squarely they face the eye, around a
 * lighter inner tube. The tubes start just outside the stabilizer and dissolve before the sphere surface, so they never
 * draw over the stabilizer or visibly cut into the core.
 */
public final class EnergyCoreBeams {
    /** Tube radius in blocks: single stabilizers; the main tube of large stabilizers and its three satellites. */
    static final float RADIUS = 0.2F, RADIUS_LARGE = 0.26F, SATELLITE = 0.1F, SATELLITE_OFFSET = 0.42F;
    /** Start of the tube in blocks from the stabilizer centre: just outside the block, or outside the large ring's crystal. */
    static final float START = 0.52F, START_LARGE = 0.65F;
    /** Pulse spacing in blocks (single, large); the shader's along coordinate counts these. */
    static final float SPACING = 2.2F, SPACING_LARGE = 3.2F;
    /** Sides of the shader tube and of the plain tube (the around coordinate runs exactly 0..1). */
    private static final int SIDES = 20, FLAT_SIDES = 16;
    /** Blocks over which the tube emerges from the stabilizer. */
    private static final float EMERGE = 0.2F;
    /** Radius factor reached at the very end of the dissolve (the conduit loosens as it sinks into the core). */
    private static final float FLARE = 1.4F;
    /** The pulse phase wraps on this many pulses (the shader hashes pulse ids modulo the same count). */
    private static final float PHASE_WRAP = 256;
    /** Fraction of the sphere radius where the beam has fully dissolved: inside the glowing shell, at the inner core. */
    private static final float END = 0.93F;
    /** Shortest beam drawn once the core is formed, in blocks. */
    private static final float MIN_VISIBLE = 0.8F;
    /** Tubes per conduit as {offset along the frame side, offset along the frame up, radius}. */
    private static final float[][] SINGLE_TUBES = {{0, 0, RADIUS}};
    private static final float[][] LARGE_TUBES = new float[4][];
    static {
        LARGE_TUBES[0] = new float[]{0, 0, RADIUS_LARGE};
        for (int k = 0; k < 3; k++) {
            double angle = Math.PI / 2 + k * Math.PI * 2 / 3;
            LARGE_TUBES[k + 1] = new float[]{(float) Math.cos(angle) * SATELLITE_OFFSET, (float) Math.sin(angle) * SATELLITE_OFFSET, SATELLITE};
        }
    }

    private static final DepthStencilState TEST_NO_WRITE = new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false);
    public static final RenderPipeline PIPELINE = DEShaders.withFog(RenderPipeline.builder()
            .withLocation(DraconicNext.id("pipeline/energy_core_beam"))
            .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
            .withVertexShader(DraconicNext.id("core/energy_core_beam"))
            .withFragmentShader(DraconicNext.id("core/energy_core_beam"))
            .withVertexBinding(0, DEShaders.FX3N)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withColorTargetState(new ColorTargetState(BlendFunction.LIGHTNING))
            .withDepthStencilState(TEST_NO_WRITE)
            .withCull(false))
            .build();
    /** Not sorted: additive without depth writes, so the order of its faces does not show. */
    public static final RenderType TYPE = DERenderTypes.afterTerrain(RenderTypeInvoker.draconicnext$create(
            DraconicNext.MOD_ID + ":energy_core_beam", RenderSetup.builder(PIPELINE).createRenderSetup()));
    /** {@link #TYPE} with the face sort it used to have, for the forced old render path. */
    private static final RenderType SORTED_TYPE = DERenderTypes.afterTerrain(RenderTypeInvoker.draconicnext$create(
            DraconicNext.MOD_ID + ":energy_core_beam_sorted", RenderSetup.builder(PIPELINE).sortOnUpload().createRenderSetup()));
    private static final GpuDraw.Type STATIC_TYPE = new GpuDraw.Type(DEShaders.ENERGY_CORE_BEAM_STATIC, null, true);

    /** One conduit: stabilizer centre relative to the core block origin, and its index (pulse pattern seed, 0..7). */
    record Beam(float x, float y, float z, int index) {}

    /** Per-core client animation: the energy flow seen from the synced charge, and the pulse phase it drives. */
    private static final class Motion {
        long amount = Long.MIN_VALUE, changedAt;
        double flow, phase, lastTime = Double.NaN;
        float level;
        /** The formed core's conduits, and what they were baked from. */
        @Nullable GpuMesh conduits;
        List<Beam> beams = List.of();
        boolean large;
        float coreRadius;
    }
    private static final Map<EnergyCoreBlockEntity, Motion> MOTION = new WeakHashMap<>();

    private EnergyCoreBeams() {}

    public static void register(ClientRegistrar registrar) { registrar.renderPipeline(PIPELINE); }

    /** The charge colour ({@link EnergyCoreColour#charge}). */
    public static int chargeRgb(float fill, int tier) { return EnergyCoreColour.charge(fill, tier); }

    /**
     * Advances the pulse animation of {@code core} to the frame time and returns {@code {phase, activity}}. The flow is
     * estimated from the synced charge (net change per tick between updates, zero once no update came for 45 ticks) and
     * rated on a log scale against the core's bandwidth ({@code capacity / 200} per tick); it eases in over about a
     * second. Pulses run at {@code 1.5 + 1.5 * fill + 6 * flow} blocks per second; activity (pulse strength and how few
     * pulses are skipped) is {@code 0.3 * fill + 0.85 * flow}.
     */
    static float[] animate(EnergyCoreBlockEntity core, long gameTime, float partialTick, float fill, boolean large) {
        Motion motion = MOTION.computeIfAbsent(core, key -> new Motion());
        long amount = core.energy().amount(), capacity = core.energy().limits().capacity();
        if (motion.amount == Long.MIN_VALUE) {
            motion.amount = amount;
            motion.changedAt = gameTime;
        } else if (amount != motion.amount) {
            motion.flow = (amount - (double) motion.amount) / Math.max(1, gameTime - motion.changedAt);
            motion.amount = amount;
            motion.changedAt = gameTime;
        } else if (gameTime - motion.changedAt > 45) {
            motion.flow = 0;
        }
        double bandwidth = Math.max(2, capacity / 200.0);
        float target = (float) Math.min(1, Math.log1p(Math.abs(motion.flow)) / Math.log1p(bandwidth));
        double now = gameTime + partialTick;
        double dt = Double.isNaN(motion.lastTime) ? 0 : Math.clamp(now - motion.lastTime, 0, 20);
        motion.lastTime = now;
        motion.level += (float) ((target - motion.level) * (1 - Math.exp(-dt / 20)));
        double blocksPerTick = (1.5 + 1.5 * fill + 6 * motion.level) / 20;
        motion.phase = (motion.phase + blocksPerTick * dt / (large ? SPACING_LARGE : SPACING)) % PHASE_WRAP;
        return new float[]{(float) motion.phase, Math.min(1, 0.3F * fill + 0.85F * motion.level)};
    }

    /**
     * Submits every conduit of one core (pose at the core block origin). {@code eye} is the camera relative to that
     * origin (it shades the plain tubes), {@code coreRadius} the current sphere radius, {@code growth} the forming growth
     * (the beams reach out with it), {@code intensity} the forming brightness, {@code clock} the 240 s shader clock.
     * Once the core is formed its conduits no longer change shape and draw from a persistent mesh of their own.
     */
    static void submit(EnergyCoreBlockEntity core, PoseStack pose, SubmitNodeCollector collector, List<Beam> beams, Vector3f eye, boolean large,
            float coreRadius, float growth, int rgb, float intensity, float clock, float phase, float activity) {
        if (beams.isEmpty()) return;
        float[][] tubes = large ? LARGE_TUBES : SINGLE_TUBES;
        if (ShaderSettings.useShaders()) {
            float spacing = large ? SPACING_LARGE : SPACING;
            // Cores in a preview level of another mod stay on the CPU path: meshes only live as long as the client level.
            if (growth >= 1 && intensity >= 1 && core.getLevel() == Minecraft.getInstance().level && RenderPath.gpu(collector)) {
                GpuMesh mesh = conduits(core, beams, large, coreRadius);
                if (mesh != null) {
                    new GpuDraw(STATIC_TYPE, mesh, GpuDraw.values(pose.last().pose(), clock, phase, activity * 0.99F), GpuDraw.colour(0xFF000000 | rgb)).submit(collector);
                    return;
                }
            }
            collector.submitCustomGeometry(pose, RenderPath.old() ? SORTED_TYPE : TYPE, (matrix, buffer) -> {
                for (Beam beam : beams) {
                    Path path = Path.of(beam, large, coreRadius, growth, intensity);
                    if (path == null) continue;
                    float code = 8 * path.axisIndex + (beam.index() & 7) + activity * 0.99F;
                    for (float[] tube : tubes) {
                        path.mesh(tube, SIDES, (around, s, alpha, x, y, z, nx, ny, nz) ->
                                DEShaders.params(buffer.addVertex(matrix, x, y, z).setColor(alpha << 24 | rgb).setUv(around, s / spacing), clock, phase, code)
                                        .setNormal(matrix, nx, ny, nz));
                    }
                }
            });
        } else {
            int light = lighten(rgb, 0.6F);
            collector.submitCustomGeometry(pose, DERenderTypes.additiveColor(), (matrix, buffer) -> {
                for (Beam beam : beams) {
                    Path path = Path.of(beam, large, coreRadius, growth, intensity);
                    if (path == null) continue;
                    for (float[] tube : tubes) {
                        flatTube(matrix, buffer, path, tube, 1, 0.6F, rgb, eye);
                        flatTube(matrix, buffer, path, tube, 0.35F, 0.85F, light, eye);
                    }
                }
            });
        }
    }

    /**
     * The conduits of a formed core relative to its block, baked again when its stabilizers or its size change. Null when
     * there is nothing to draw or the mesh cannot be uploaded.
     */
    private static @Nullable GpuMesh conduits(EnergyCoreBlockEntity core, List<Beam> beams, boolean large, float coreRadius) {
        Motion motion = MOTION.computeIfAbsent(core, key -> new Motion());
        if (motion.conduits != null && !motion.conduits.isClosed() && motion.large == large && motion.coreRadius == coreRadius && motion.beams.equals(beams)) return motion.conduits;
        GpuMeshes.free(motion.conduits);
        motion.conduits = null;
        motion.beams = List.copyOf(beams);
        motion.large = large;
        motion.coreRadius = coreRadius;
        List<Path> paths = new ArrayList<>();
        List<Integer> codes = new ArrayList<>();
        for (Beam beam : beams) {
            Path path = Path.of(beam, large, coreRadius, 1, 1);
            if (path == null) continue;
            paths.add(path);
            codes.add(8 * path.axisIndex + (beam.index() & 7));
        }
        if (paths.isEmpty()) return null;
        float spacing = large ? SPACING_LARGE : SPACING;
        motion.conduits = GpuMeshes.bake("energy core conduits", DEShaders.BEAM_STATIC_FORMAT, core, buffer -> {
            for (int i = 0; i < paths.size(); i++) {
                int code = codes.get(i);
                for (float[] tube : large ? LARGE_TUBES : SINGLE_TUBES) {
                    paths.get(i).mesh(tube, SIDES, (around, s, alpha, x, y, z, nx, ny, nz) ->
                            buffer.addVertex(x, y, z).setColor(alpha << 24 | 0xFFFFFF).setUv(around, s / spacing).setNormal(nx, ny, nz).setLineWidth(code));
                }
            }
        });
        return motion.conduits;
    }

    /** Vertex sink of a tube mesh: around (0..1), blocks from the stabilizer, brightness (0..255), position, normal. */
    private interface Sink { void vertex(float around, float s, int alpha, float x, float y, float z, float nx, float ny, float nz); }

    /**
     * The straight path of one conduit: axis, a frame across it and the cross-sections along it (blocks from the
     * stabilizer centre, brightness 0..1, radius factor). The tubes start at {@link #START} (just outside the stabilizer)
     * and end at {@link #END} of the sphere radius from the core centre, or earlier while the beam is still reaching out.
     * They emerge over {@link #EMERGE} blocks; over the last {@code 0.45 *} their length (0.2 to 1.6 blocks, 2.4 for large
     * stabilizers) they fade out while the radius grows to {@link #FLARE} times.
     */
    private record Path(Vector3f centre, Vector3f axis, Vector3f side, Vector3f up, int axisIndex, float[] at, float[] alpha, float[] flare) {
        static Path of(Beam beam, boolean large, float coreRadius, float growth, float intensity) {
            Vector3f centre = new Vector3f(beam.x(), beam.y(), beam.z());
            Vector3f axis = new Vector3f(0.5F, 0.5F, 0.5F).sub(centre);
            float total = axis.length();
            if (total < 1.0E-3F) return null;
            axis.div(total);
            float begin = large ? START_LARGE : START;
            float end = Math.min(total * growth, total - coreRadius * END);
            // A stabilizer right against the sphere still shows a beam: at least MIN_VISIBLE blocks, sinking into the
            // glowing shell (never past the core centre).
            if (growth >= 1) end = Math.max(end, Math.min(begin + MIN_VISIBLE, total - 0.5F));
            if (end - begin <= 0.05F) return null;
            // Short beams (stabilizers close to a large core) keep most of their length visible.
            float dissolve = Math.clamp(0.3F * (end - begin), 0.12F, large ? 2.4F : 1.6F);
            float[] at = {begin, Math.min(begin + EMERGE, end), Math.max(end - dissolve, begin), end};
            Arrays.sort(at);
            float[] alpha = new float[4], flare = new float[4];
            for (int i = 0; i < 4; i++) {
                alpha[i] = intensity * Math.clamp((at[i] - begin) / EMERGE, 0, 1) * Math.clamp((end - at[i]) / dissolve, 0, 1);
                flare[i] = 1 + (FLARE - 1) * Math.clamp((at[i] - (end - dissolve)) / dissolve, 0, 1);
            }
            float ax = Math.abs(axis.x), ay = Math.abs(axis.y), az = Math.abs(axis.z);
            int axisIndex = ax >= ay && ax >= az ? 0 : ay >= az ? 1 : 2;
            Vector3f side = new Vector3f(axis).cross(ay > 0.9F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0)).normalize();
            Vector3f up = new Vector3f(axis).cross(side);
            return new Path(centre, axis, side, up, axisIndex, at, alpha, flare);
        }

        /** Quads of one tube {offset side, offset up, radius} with {@code sides} sides between successive cross-sections. */
        void mesh(float[] tube, int sides, Sink sink) {
            Vector3f base = new Vector3f(side).mul(tube[0]).add(new Vector3f(up).mul(tube[1])).add(centre);
            for (int k = 0; k < at.length - 1; k++) {
                if (at[k + 1] - at[k] < 1.0E-4F) continue;
                for (int i = 0; i < sides; i++) {
                    vertex(sink, base, tube[2], sides, i, k);
                    vertex(sink, base, tube[2], sides, i + 1, k);
                    vertex(sink, base, tube[2], sides, i + 1, k + 1);
                    vertex(sink, base, tube[2], sides, i, k + 1);
                }
            }
        }
        private void vertex(Sink sink, Vector3f base, float radius, int sides, int i, int k) {
            double angle = i * Math.PI * 2 / sides;
            float c = (float) Math.cos(angle), s = (float) Math.sin(angle);
            float nx = side.x * c + up.x * s, ny = side.y * c + up.y * s, nz = side.z * c + up.z * s;
            float r = radius * flare[k];
            sink.vertex(i / (float) sides, at[k], Math.round(255 * alpha[k]), base.x + axis.x * at[k] + nx * r, base.y + axis.y * at[k] + ny * r,
                    base.z + axis.z * at[k] + nz * r, nx, ny, nz);
        }
    }

    /**
     * Plain tube (no shaders) of {@code scale} times the tube radius: only the sides facing the eye, each vertex as bright as
     * {@code strength * facing^1.5}, so the tube is brightest along its middle and fades out at its silhouette. Both
     * windings are written (the additive colour type culls).
     */
    private static void flatTube(PoseStack.Pose matrix, VertexConsumer buffer, Path path, float[] tube, float scale, float strength, int rgb, Vector3f eye) {
        float[] scaled = {tube[0], tube[1], tube[2] * scale};
        float[][] quad = new float[4][];
        int[] corner = {0};
        path.mesh(scaled, FLAT_SIDES, (around, s, alpha, x, y, z, nx, ny, nz) -> {
            Vector3f toEye = new Vector3f(eye).sub(x, y, z).normalize();
            float facing = Math.max(0, toEye.x * nx + toEye.y * ny + toEye.z * nz);
            quad[corner[0]] = new float[]{x, y, z, strength * alpha / 255F * (float) Math.pow(facing, 1.5), nx, ny, nz};
            if (++corner[0] < 4) return;
            corner[0] = 0;
            // Skip the far side: its centre normal points away from the eye.
            float cx = (quad[0][0] + quad[2][0]) / 2, cy = (quad[0][1] + quad[2][1]) / 2, cz = (quad[0][2] + quad[2][2]) / 2;
            float mx = quad[0][4] + quad[1][4], my = quad[0][5] + quad[1][5], mz = quad[0][6] + quad[1][6];
            if ((eye.x - cx) * mx + (eye.y - cy) * my + (eye.z - cz) * mz <= 0) return;
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < 4; i++) {
                    float[] p = quad[pass == 0 ? i : 3 - i];
                    buffer.addVertex(matrix, p[0], p[1], p[2]).setColor(Math.round(Math.clamp(p[3], 0, 1) * 255) << 24 | rgb);
                }
            }
        });
    }

    private static int lighten(int rgb, float amount) {
        int r = rgb >> 16 & 0xFF, g = rgb >> 8 & 0xFF, b = rgb & 0xFF;
        return Math.round(r + (255 - r) * amount) << 16 | Math.round(g + (255 - g) * amount) << 8 | Math.round(b + (255 - b) * amount);
    }
    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
}
