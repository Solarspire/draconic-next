package net.solarspire.draconicnext.common.client.shader;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ClientRegistrar;
import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import net.solarspire.draconicnext.common.mixin.client.RenderTypeInvoker;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import java.util.ArrayList;
import java.util.List;

/**
 * Blaze3D pipelines for the Draconic Next effect shaders ({@code docs/next/visuals.md}). The fragment shaders live under
 * {@code shaders/core/} and share the tiling noise library {@code shaders/include/de_noise.glsl}; they run per pixel at
 * full resolution.
 * <p>
 * Per-draw values are vertex attributes, so every draw can carry its own values without a custom uniform block:
 * <ul>
 *   <li>{@link #FX}: Position, Color, UV0, and two 32 bit floats in the {@code UV1}/{@code UV2} slots. They are written
 *   with {@link VertexConsumer#setOverlay}/{@link VertexConsumer#setLight} as raw float bits ({@link #bits}), so vanilla
 *   model rendering ({@code submitModel(..., light, overlay, ...)}) can drive them: pass {@code bits(p1)} as the light
 *   and {@code bits(p0)} as the overlay.</li>
 *   <li>{@link #FX3}: {@link #FX} plus a third float in the {@code LineWidth} slot ({@link VertexConsumer#setLineWidth}),
 *   for geometry this mod emits itself.</li>
 *   <li>{@link #FXN}/{@link #FX3N}: the same with the vanilla {@code Normal}, for silhouette and limb terms (vanilla
 *   model rendering writes it too).</li>
 * </ul>
 * The shared vertex stage is {@code core/de_fx.vsh}; it forwards {@code params = (p0, p1, p2)}, the view space position,
 * the camera-relative position for fog and (with a normal) the view space normal. Clocks are wrapped by the callers
 * ({@link #wrap}) on the period each shader documents in its header (every animated term in the shader loops on it), so
 * long sessions keep full float precision without a visible seam.
 * <p>
 * World pipelines carry the vanilla {@code Fog} bind group and define {@code DE_FOG}, so every effect fades into
 * distance, environmental and darkness fog like vanilla geometry ({@code shaders/include/de_fog.glsl}); GUI pipelines
 * leave fog out.
 * <p>
 * Pipelines compile lazily on first use on every loader; NeoForge also registers {@link #pipelines()} through
 * {@link ClientRegistrar#renderPipeline} so they are validated with the vanilla shaders at resource load.
 */
public final class DEShaders {
    public static final VertexFormat FX = VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("UV1", GpuFormat.R32_FLOAT)
            .addAttribute("UV2", GpuFormat.R32_FLOAT)
            .build();
    public static final VertexFormat FX3 = VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("UV1", GpuFormat.R32_FLOAT)
            .addAttribute("UV2", GpuFormat.R32_FLOAT)
            .addAttribute("LineWidth", GpuFormat.R32_FLOAT)
            .build();
    /** {@link #FX} plus the vanilla {@code Normal}: the reactor core and containment field (also drawn by model rendering). */
    public static final VertexFormat FXN = VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("UV1", GpuFormat.R32_FLOAT)
            .addAttribute("UV2", GpuFormat.R32_FLOAT)
            .addAttribute("Normal", GpuFormat.RGBA8_SNORM)
            .build();
    /**
     * {@link #FX3} plus the vanilla {@code Normal} (written with
     * {@link VertexConsumer#setNormal(com.mojang.blaze3d.vertex.PoseStack.Pose, float, float, float)}): the reactor beams.
     */
    public static final VertexFormat FX3N = VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("UV1", GpuFormat.R32_FLOAT)
            .addAttribute("UV2", GpuFormat.R32_FLOAT)
            .addAttribute("Normal", GpuFormat.RGBA8_SNORM)
            .addAttribute("LineWidth", GpuFormat.R32_FLOAT)
            .build();
    /** Energy core sphere ({@code core/energy_core.vsh}): {@link #FX3N}, the normal feeding the facing and rim terms. */
    public static final VertexFormat ENERGY_CORE_FORMAT = FX3N;
    /** Energy core conduits in a persistent buffer ({@code core/energy_core_beam_static.vsh}). */
    public static final VertexFormat BEAM_STATIC_FORMAT = VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA8_UNORM)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("Normal", GpuFormat.RGBA8_SNORM)
            .addAttribute("LineWidth", GpuFormat.R32_FLOAT)
            .build();

    private static final List<RenderPipeline> PIPELINES = new ArrayList<>();
    private static final DepthStencilState TEST_NO_WRITE = new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false);
    private static final ColorTargetState TRANSLUCENT = new ColorTargetState(BlendFunction.TRANSLUCENT);
    private static final ColorTargetState ADDITIVE = new ColorTargetState(BlendFunction.LIGHTNING);
    /** Emission in rgb plus coverage in alpha: glowing smoke that both lights and dims what lies behind it. */
    private static final ColorTargetState PREMULTIPLIED = new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA);
    /** How far the guardian shield shell stands off the model surface, in blocks. */
    public static final float SHIELD_INFLATE = 0.03F;
    private static final Identifier GUARDIAN_SKIN = DraconicNext.id("textures/entity/chaos_guardian.png");
    private static final Identifier GUARDIAN_EYES = Identifier.withDefaultNamespace("textures/entity/enderdragon/dragon_eyes.png");

    // region World pipelines

    /**
     * {@code guardian_shield} over the guardian model: the model re-drawn as a shell pushed {@link #SHIELD_INFLATE} blocks
     * out along its normals ({@code DE_INFLATE}), front faces only, depth tested GREATER_THAN_OR_EQUAL against the model,
     * alpha blended. The guardian skin ({@code Sampler0}) masks it to the model's cutout and the eye glow
     * ({@code Sampler1}) keeps the eyes clear. Vanilla model rendering writes the {@link #FXN} format.
     */
    public static final RenderPipeline GUARDIAN_SHIELD = register(guardianShield("guardian_shield", "DE_SHIELD_BODY"));
    /** Non-shader fallback of the guardian shield: the same masked shell in a flat tint. */
    public static final RenderPipeline GUARDIAN_SHIELD_FLAT = register(guardianShield("guardian_shield_flat", "DE_SHIELD_FLAT"));
    /** {@code energy_crystal}: opaque crystal body (relay, direct and wireless crystals, blocks and items). */
    public static final RenderPipeline ENERGY_CRYSTAL = register(world("energy_crystal", FX3, "energy_crystal")
            .withDepthStencilState(DepthStencilState.DEFAULT).withCull(false).build());
    /** {@code reactor}: opaque reactor core plasma. */
    public static final RenderPipeline REACTOR_CORE = register(world("reactor_core", FXN, "reactor")
            .withDepthStencilState(DepthStencilState.DEFAULT).withCull(false).build());
    /** {@code reactor_shield}: additive containment corona (and the Ender Energy Manipulator shimmer); front faces only. */
    public static final RenderPipeline REACTOR_SHIELD = register(world("reactor_shield", FXN, "reactor_shield")
            .withColorTargetState(ADDITIVE).withDepthStencilState(TEST_NO_WRITE).build());
    /** {@code reactor_beam_e/i/o}: injector, stabilizer field and extraction beams; one-sided tubes seen from both sides. */
    public static final RenderPipeline REACTOR_BEAM_E = register(reactorBeam("reactor_beam_e"));
    public static final RenderPipeline REACTOR_BEAM_I = register(reactorBeam("reactor_beam_i"));
    public static final RenderPipeline REACTOR_BEAM_O = register(reactorBeam("reactor_beam_o"));
    /** {@code explosion_*}: reactor detonation fireball and waves (geometry emitted double-sided). */
    public static final RenderPipeline EXPLOSION_LEADING_WAVE = register(beam("explosion_leading_wave"));
    public static final RenderPipeline EXPLOSION_BLAST_WAVE = register(beam("explosion_blast_wave"));
    public static final RenderPipeline EXPLOSION_CORE_EFFECT = register(beam("explosion_core_effect"));
    /**
     * {@code reactor_corona} / {@code reactor_accretion}: the collapsing core's corona (camera-facing) and accretion ring
     * (flat, in the stabilizer plane); additive, depth tested, two-sided.
     */
    public static final RenderPipeline REACTOR_CORONA = register(world("reactor_corona", FX3, "reactor_corona")
            .withColorTargetState(ADDITIVE).withDepthStencilState(TEST_NO_WRITE).withCull(false).build());
    public static final RenderPipeline REACTOR_ACCRETION = register(world("reactor_accretion", FX3, "reactor_accretion")
            .withColorTargetState(ADDITIVE).withDepthStencilState(TEST_NO_WRITE).withCull(false).build());
    /**
     * {@code post/reactor_collapse}: the reactor collapse screen pass ({@code ReactorCollapsePass}), a full-screen triangle
     * over a copy of the level image ({@code SceneSampler}) and the level depth ({@code DepthSampler}) with the per-frame
     * values in the {@code CollapseInfo} uniform block: lens, sky glitch, flash and supernova shell.
     */
    public static final RenderPipeline REACTOR_COLLAPSE = register(RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET)
            .withLocation(DraconicNext.id("pipeline/reactor_collapse"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(DraconicNext.id("post/reactor_collapse"))
            .withBindGroupLayout(BindGroupLayout.builder().withSampler("SceneSampler").withSampler("DepthSampler")
                    .withUniform("CollapseInfo", UniformType.UNIFORM_BUFFER).build())
            .build());

    /** Blends opaque effects that are behind water or stained glass into a shader pack's image ({@link DeferredEffects}). */
    public static final RenderPipeline BEHIND_TRANSLUCENT = register(RenderPipeline.builder(RenderPipelines.POST_PROCESSING_SNIPPET)
            .withLocation(DraconicNext.id("pipeline/behind_translucent"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(DraconicNext.id("post/behind_translucent"))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withBindGroupLayout(BindGroupLayout.builder().withSampler("EffectSampler").build())
            .build());

    /** Draconic Next {@code chaos_tether}: guardian crystal to guardian link, additive camera-facing ribbon. */
    public static final RenderPipeline CHAOS_TETHER = register(world("chaos_tether", FX3, "chaos_tether")
            .withColorTargetState(ADDITIVE).withDepthStencilState(TEST_NO_WRITE).withCull(false).build());

    /** Draconic Next {@code chaos_siphon}: Chaos Crystal to charging guardian, translucent camera-facing ribbon. */
    public static final RenderPipeline CHAOS_SIPHON = register(world("chaos_siphon", FX3, "chaos_siphon")
            .withColorTargetState(TRANSLUCENT).withDepthStencilState(TEST_NO_WRITE).withCull(false).build());

    /**
     * {@code de_glow}: additive textured glow sprites, beams and shells ({@link DERenderTypes#glow}); vanilla block vertex
     * format, texture x vertex colour added in proportion to alpha, faded by fog.
     */
    public static final RenderPipeline GLOW = register(ShaderPacks.assign(withFog(RenderPipeline.builder()
            .withLocation(DraconicNext.id("pipeline/glow"))
            .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
            .withVertexShader(DraconicNext.id("core/de_glow"))
            .withFragmentShader(DraconicNext.id("core/de_glow"))
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexBinding(0, DefaultVertexFormat.BLOCK)
            .withPrimitiveTopology(PrimitiveTopology.QUADS))
            .withColorTargetState(ADDITIVE).withDepthStencilState(TEST_NO_WRITE).withCull(false).build()));
    /**
     * {@code de_particle}: the shader particles ({@code ShaderParticle}): procedural plasma embers, sparks and smoke on the
     * vanilla particle vertex format (data packed into UV0, colour and the light slot; the lightmap shades the smoke).
     * Premultiplied emission + coverage, depth tested, no depth write.
     */
    public static final RenderPipeline SHADER_PARTICLE = register(withFog(RenderPipeline.builder()
            .withLocation(DraconicNext.id("pipeline/shader_particle"))
            .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
            .withVertexShader(DraconicNext.id("core/de_particle"))
            .withFragmentShader(DraconicNext.id("core/de_particle"))
            .withBindGroupLayout(BindGroupLayouts.SAMPLER2)
            .withVertexBinding(0, DefaultVertexFormat.PARTICLE)
            .withPrimitiveTopology(PrimitiveTopology.QUADS))
            .withColorTargetState(PREMULTIPLIED).withDepthStencilState(TEST_NO_WRITE).withCull(false).build());

    /** {@code energy_core}: opaque geodesic energy core sphere. */
    public static final RenderPipeline ENERGY_CORE = register(energyCore("energy_core").withDepthStencilState(DepthStencilState.DEFAULT).build());
    /** {@code energy_core} with {@code DE_CORE_SHELL}: additive rim and lattice shell around the core. */
    public static final RenderPipeline ENERGY_CORE_SHELL = register(energyCore("energy_core_shell").withShaderDefine("DE_CORE_SHELL")
            .withColorTargetState(ADDITIVE).withDepthStencilState(TEST_NO_WRITE).build());

    // endregion
    // region World pipelines for meshes in persistent buffers (GpuDraw): the same fragment stages and states as above

    public static final RenderPipeline ENERGY_CORE_STATIC = register(staticMesh("energy_core_static", DefaultVertexFormat.POSITION_TEX, "energy_core_static", "energy_core")
            .withDepthStencilState(DepthStencilState.DEFAULT).build());
    public static final RenderPipeline ENERGY_CORE_SHELL_STATIC = register(staticMesh("energy_core_shell_static", DefaultVertexFormat.POSITION_TEX, "energy_core_static", "energy_core")
            .withShaderDefine("DE_CORE_SHELL").withColorTargetState(ADDITIVE).withDepthStencilState(TEST_NO_WRITE).build());
    public static final RenderPipeline ENERGY_CORE_BEAM_STATIC = register(staticMesh("energy_core_beam_static", BEAM_STATIC_FORMAT, "energy_core_beam_static", "energy_core_beam")
            .withColorTargetState(ADDITIVE).withDepthStencilState(TEST_NO_WRITE).build());
    public static final RenderPipeline ENERGY_CRYSTAL_STATIC = register(staticMesh("energy_crystal_static", DefaultVertexFormat.POSITION_TEX, "energy_crystal_static", "energy_crystal")
            .withDepthStencilState(DepthStencilState.DEFAULT).build());
    /** The sparkle rings of a crystal, moved in the vertex stage. */
    public static final RenderPipeline CRYSTAL_RING = register(staticMesh("crystal_ring", DefaultVertexFormat.POSITION_TEX, "crystal_ring", "de_glow")
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0).withColorTargetState(ADDITIVE).withDepthStencilState(TEST_NO_WRITE).build());
    /** {@link #GLOW} for one tinted mesh. */
    public static final RenderPipeline GLOW_STATIC = register(staticMesh("glow_static", DefaultVertexFormat.POSITION_TEX, "textured_static", "de_glow")
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0).withColorTargetState(ADDITIVE).withDepthStencilState(TEST_NO_WRITE).build());
    /** Vanilla's opaque {@code beacon_beam} for one tinted mesh, seen from both sides. */
    public static final RenderPipeline TEXTURED_STATIC = register(RenderPipeline.builder()
            .withLocation(DraconicNext.id("pipeline/textured_static"))
            .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.FOG)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexShader(DraconicNext.id("core/textured_static"))
            .withFragmentShader("core/rendertype_beacon_beam")
            .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withDepthStencilState(DepthStencilState.DEFAULT)
            .withCull(false).build());

    // endregion
    // region GUI pipelines (no depth, alpha blend, no culling)

    /** {@code guardian_shield} in bar mode ({@code DE_SHIELD_BAR}): the boss bar's shield lane. */
    public static final RenderPipeline GUARDIAN_SHIELD_GUI = register(gui("guardian_shield_gui", FX, "guardian_shield").withShaderDefine("DE_SHIELD_BAR").build());
    public static final RenderPipeline REACTOR_CORE_GUI = register(gui("reactor_core_gui", FX, "reactor").build());
    public static final RenderPipeline REACTOR_SHIELD_GUI = register(gui("reactor_shield_gui", FX, "reactor_shield").withColorTargetState(ADDITIVE).build());
    public static final RenderPipeline EXPLOSION_OVERLAY_GUI = register(gui("explosion_overlay_gui", FX3, "explosion_overlay")
            .withBindGroupLayout(BindGroupLayouts.GLOBALS).build());
    /** Vanilla GUI colour quads without back-face culling, for arbitrary (sheared) shapes. */
    public static final RenderPipeline GUI_COLOR = register(RenderPipeline.builder()
            .withLocation(DraconicNext.id("pipeline/gui_color"))
            .withBindGroupLayout(BindGroupLayouts.GLOBALS)
            .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
            .withVertexShader("core/gui")
            .withFragmentShader("core/gui")
            .withColorTargetState(TRANSLUCENT)
            .withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withCull(false).build());
    /** Vanilla textured GUI quads without back-face culling, for projected 3D models. */
    public static final RenderPipeline GUI_TEXTURED = register(RenderPipeline.builder()
            .withLocation(DraconicNext.id("pipeline/gui_textured"))
            .withBindGroupLayout(BindGroupLayouts.GLOBALS)
            .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
            .withVertexShader("core/position_tex_color")
            .withFragmentShader("core/position_tex_color")
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withColorTargetState(TRANSLUCENT)
            .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withCull(false).build());

    // endregion
    // region Render types

    public static final RenderType GUARDIAN_SHIELD_TYPE = type("guardian_shield", guardianShieldSetup(GUARDIAN_SHIELD), true);
    public static final RenderType GUARDIAN_SHIELD_FLAT_TYPE = type("guardian_shield_flat", guardianShieldSetup(GUARDIAN_SHIELD_FLAT), true);
    public static final RenderType ENERGY_CRYSTAL_TYPE = type("energy_crystal", ENERGY_CRYSTAL, false);
    public static final RenderType REACTOR_CORE_TYPE = type("reactor_core", REACTOR_CORE, false);
    public static final RenderType REACTOR_SHIELD_TYPE = type("reactor_shield", REACTOR_SHIELD, true);
    public static final RenderType REACTOR_BEAM_E_TYPE = type("reactor_beam_e", REACTOR_BEAM_E, true);
    public static final RenderType REACTOR_BEAM_I_TYPE = type("reactor_beam_i", REACTOR_BEAM_I, true);
    public static final RenderType REACTOR_BEAM_O_TYPE = type("reactor_beam_o", REACTOR_BEAM_O, true);
    public static final RenderType EXPLOSION_LEADING_WAVE_TYPE = type("explosion_leading_wave", EXPLOSION_LEADING_WAVE, true);
    public static final RenderType EXPLOSION_BLAST_WAVE_TYPE = type("explosion_blast_wave", EXPLOSION_BLAST_WAVE, true);
    public static final RenderType EXPLOSION_CORE_EFFECT_TYPE = type("explosion_core_effect", EXPLOSION_CORE_EFFECT, true);
    public static final RenderType REACTOR_CORONA_TYPE = type("reactor_corona", REACTOR_CORONA, true);
    public static final RenderType REACTOR_ACCRETION_TYPE = type("reactor_accretion", REACTOR_ACCRETION, true);
    public static final RenderType CHAOS_TETHER_TYPE = type("chaos_tether", CHAOS_TETHER, true);
    public static final RenderType CHAOS_SIPHON_TYPE = type("chaos_siphon", CHAOS_SIPHON, true);
    public static final RenderType ENERGY_CORE_TYPE = type("energy_core", ENERGY_CORE, false);
    /** Not sorted: additive without depth writes, so the order of its faces does not show. */
    public static final RenderType ENERGY_CORE_SHELL_TYPE = DERenderTypes.afterTerrain(RenderTypeInvoker.draconicnext$create(
            DraconicNext.MOD_ID + ":energy_core_shell", RenderSetup.builder(ENERGY_CORE_SHELL).createRenderSetup()));
    /** {@link #ENERGY_CORE_SHELL_TYPE} with the face sort it used to have, for the forced old render path. */
    public static final RenderType ENERGY_CORE_SHELL_SORTED_TYPE = type("energy_core_shell_sorted", ENERGY_CORE_SHELL, true);

    // endregion

    private static int ticks;

    private DEShaders() {}

    /** Client hooks: pipeline registration (where the loader validates them), the effect clock and settings reload. */
    public static void register(ClientRegistrar registrar) {
        for (RenderPipeline pipeline : PIPELINES) registrar.renderPipeline(pipeline);
        registrar.clientTick(() -> {
            if (!Minecraft.getInstance().isPaused()) ticks++;
        });
        registrar.reloadListener(DraconicNext.id("shader_settings"), resources -> ShaderSettings.reload());
    }

    public static List<RenderPipeline> pipelines() { return List.copyOf(PIPELINES); }

    /** Client ticks counted while the game is not paused. */
    public static int ticks() { return ticks; }

    /** Frame partial tick, for smooth animation clocks. */
    public static float partialTick() { return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false); }

    /** {@code elapsedTicks + partialTicks}. */
    public static float time() { return ticks + partialTick(); }

    /** Raw float bits for the float vertex slots ({@code UV1}/{@code UV2}). */
    public static int bits(float value) { return Float.floatToRawIntBits(value); }

    /**
     * Wraps a shader clock onto {@code period} (a whole multiple of every noise period the shader uses), so it never
     * grows large enough to lose float precision. The result is the same pattern, without a visible seam.
     */
    public static float wrap(double time, double period) { return (float) (time - Math.floor(time / period) * period); }

    /** Writes the two float parameters of {@link #FX}. */
    public static VertexConsumer params(VertexConsumer buffer, float p0, float p1) {
        return buffer.setOverlay(bits(p0)).setLight(bits(p1));
    }

    /** Writes the three float parameters of {@link #FX3}. */
    public static VertexConsumer params(VertexConsumer buffer, float p0, float p1, float p2) {
        return buffer.setOverlay(bits(p0)).setLight(bits(p1)).setLineWidth(p2);
    }

    /** A {@code de_fx} pipeline; the defines follow the format ({@code DE_PARAM2} with LineWidth, {@code DE_NORMAL} with Normal). */
    private static RenderPipeline.Builder effect(String name, VertexFormat format, String fragment) {
        RenderPipeline.Builder builder = RenderPipeline.builder()
                .withLocation(DraconicNext.id("pipeline/" + name))
                .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
                .withVertexShader(DraconicNext.id("core/de_fx"))
                .withFragmentShader(DraconicNext.id("core/" + fragment))
                .withVertexBinding(0, format)
                .withPrimitiveTopology(PrimitiveTopology.QUADS);
        if (format == FX3 || format == FX3N) builder.withShaderDefine("DE_PARAM2");
        if (format == FXN || format == FX3N) builder.withShaderDefine("DE_NORMAL");
        return builder;
    }

    /** A world {@code de_fx} pipeline: {@link #effect} with vanilla fog. */
    private static RenderPipeline.Builder world(String name, VertexFormat format, String fragment) {
        return withFog(effect(name, format, fragment));
    }

    /**
     * Adds the vanilla {@code Fog} uniforms (bound for every draw by {@code RenderSystem.bindDefaultUniforms}) and enables
     * the fog helpers of {@code de_fog.glsl}. For world pipelines only; GUI draws have no world fog.
     */
    public static RenderPipeline.Builder withFog(RenderPipeline.Builder builder) {
        return builder.withBindGroupLayout(BindGroupLayouts.FOG).withShaderDefine("DE_FOG");
    }

    private static RenderPipeline.Builder energyCore(String name) {
        return withFog(RenderPipeline.builder()
                .withLocation(DraconicNext.id("pipeline/" + name))
                .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
                .withVertexShader(DraconicNext.id("core/energy_core"))
                .withFragmentShader(DraconicNext.id("core/energy_core"))
                .withVertexBinding(0, ENERGY_CORE_FORMAT)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withCull(false));
    }

    /** A two-sided world pipeline for quads in persistent buffers ({@code de_static.glsl}). */
    private static RenderPipeline.Builder staticMesh(String name, VertexFormat format, String vertex, String fragment) {
        return withFog(RenderPipeline.builder()
                .withLocation(DraconicNext.id("pipeline/" + name))
                .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
                .withVertexShader(DraconicNext.id("core/" + vertex))
                .withFragmentShader(DraconicNext.id("core/" + fragment))
                .withVertexBinding(0, format)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withCull(false));
    }

    /** Reactor detonation parts: two-sided flattened spheres, alpha blended. */
    private static RenderPipeline beam(String name) {
        return world(name, FX3, name).withColorTargetState(TRANSLUCENT).withDepthStencilState(TEST_NO_WRITE).build();
    }

    /** Reactor beams: one-sided tubes seen from both sides, premultiplied emission and coverage. */
    private static RenderPipeline reactorBeam(String name) {
        return world(name, FX3N, name).withColorTargetState(PREMULTIPLIED).withDepthStencilState(TEST_NO_WRITE).withCull(false).build();
    }

    private static RenderPipeline.Builder gui(String name, VertexFormat format, String fragment) {
        return effect(name, format, fragment).withColorTargetState(TRANSLUCENT).withCull(false);
    }

    /** The guardian shield shell: {@link #FXN}, inflated, front faces only, depth tested without writing, masked by the skin. */
    private static RenderPipeline guardianShield(String name, String mode) {
        return world(name, FXN, "guardian_shield").withShaderDefine(mode).withShaderDefine("DE_INFLATE", SHIELD_INFLATE)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER1).withColorTargetState(TRANSLUCENT).withDepthStencilState(TEST_NO_WRITE)
                .withCull(true).build();
    }

    private static RenderSetup.RenderSetupBuilder guardianShieldSetup(RenderPipeline pipeline) {
        return RenderSetup.builder(pipeline).withTexture("Sampler0", GUARDIAN_SKIN).withTexture("Sampler1", GUARDIAN_EYES);
    }

    private static RenderPipeline register(RenderPipeline pipeline) {
        PIPELINES.add(pipeline);
        return pipeline;
    }

    /** Translucent types draw after translucent terrain ({@link DERenderTypes#afterTerrain}). */
    private static RenderType type(String name, RenderPipeline pipeline, boolean translucent) {
        return type(name, RenderSetup.builder(pipeline), translucent);
    }

    private static RenderType type(String name, RenderSetup.RenderSetupBuilder setup, boolean translucent) {
        if (translucent) setup.sortOnUpload();
        RenderType type = RenderTypeInvoker.draconicnext$create(DraconicNext.MOD_ID + ":" + name, setup.createRenderSetup());
        return translucent ? DERenderTypes.afterTerrain(type) : DERenderTypes.opaqueEffect(type);
    }
}
