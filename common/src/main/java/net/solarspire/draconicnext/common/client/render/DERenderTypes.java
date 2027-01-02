package net.solarspire.draconicnext.common.client.render;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.ShaderPacks;
import net.solarspire.draconicnext.common.mixin.client.RenderTypeInvoker;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.EntityRenderPipelineVariant;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.TextureTransform;
import net.minecraft.resources.Identifier;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Render types of the Draconic Next world effects (glows, halos, beams, shells, shock waves; {@code docs/next/visuals.md}
 * section 9) and the phase they draw in.
 * <p>
 * Vanilla draws translucent custom geometry and translucent models <em>before</em> translucent terrain, so water drawn
 * afterwards blends over every glow that does not write depth, even where the glow is in front of the water: halos and
 * beams look cut along the water line. Every type made here (and every translucent {@link DEShaders} / fusion type) is
 * marked {@linkplain #afterTerrain after terrain}: {@code SubmitNodeCollectionMixin} routes its submits into vanilla's
 * after-terrain phase, the phase translucent particles use, so the effects draw after water and depth test against it.
 * The vanilla render types the effects used before are reproduced here with their own instances (same pipelines and
 * setup), so vanilla's own uses of those types are untouched.
 */
public final class DERenderTypes {
    private static final Set<RenderType> AFTER_TERRAIN = ConcurrentHashMap.newKeySet(), OPAQUE = ConcurrentHashMap.newKeySet();
    private static final Map<Identifier, RenderType> GLOW = new ConcurrentHashMap<>(), TRANSLUCENT_BEAM = new ConcurrentHashMap<>(),
            ADDITIVE = new ConcurrentHashMap<>(), EMISSIVE = new ConcurrentHashMap<>(), TRANSLUCENT_ENTITY = new ConcurrentHashMap<>();
    /** Untextured additive position/colour quads (vanilla {@code lightning}). */
    private static final RenderType ADDITIVE_COLOR = afterTerrain(create("additive_color",
            RenderSetup.builder(stage -> RenderPipelines.additiveVisualEffect(new RenderPipelines.AdditiveVisualEffectParameters(PrimitiveTopology.QUADS, stage))).sortOnUpload()));

    private DERenderTypes() {}

    /** Marks {@code type} to draw after translucent terrain. Returns it. */
    public static RenderType afterTerrain(RenderType type) {
        AFTER_TERRAIN.add(type);
        return type;
    }

    /** True for the effect types that draw after translucent terrain ({@code SubmitNodeCollectionMixin}). */
    public static boolean isAfterTerrain(RenderType type) { return AFTER_TERRAIN.contains(type); }

    /** Marks an opaque {@code type} with a shader of its own. Returns it. */
    public static RenderType opaqueEffect(RenderType type) {
        OPAQUE.add(type);
        return type;
    }

    /** True for every Draconic Next effect type: those after terrain and the opaque ones. */
    public static boolean isEffect(RenderType type) { return AFTER_TERRAIN.contains(type) || OPAQUE.contains(type); }

    /**
     * Additive textured glow ({@link DEShaders#GLOW}, block vertex format): texture x vertex colour, added in proportion to
     * its alpha and faded by fog. Dark tints add little light instead of darkening the scene.
     */
    public static RenderType glow(Identifier texture) {
        return GLOW.computeIfAbsent(texture, id -> afterTerrain(create("glow", DEShaders.setup(DEShaders.GLOW).withTexture("Sampler0", id).sortOnUpload())));
    }

    /**
     * {@link #glow} without the per-frame face sort: additive light is the same in any order, so this suits many small
     * shells at once (energy arrows).
     */
    private static final Map<Identifier, RenderType> GLOW_UNSORTED = new ConcurrentHashMap<>();
    public static RenderType glowUnsorted(Identifier texture) {
        return GLOW_UNSORTED.computeIfAbsent(texture, id -> afterTerrain(create("glow_unsorted", DEShaders.setup(DEShaders.GLOW).withTexture("Sampler0", id))));
    }

    /**
     * Soft round glow sprites: {@link #glow}, or {@link #emissive} where a shader pack draws it, whose beacon beam program (used for
     * {@code glow}) flattens low alpha and turns a soft glow into a hard disc. Write the full entity vertex.
     */
    public static RenderType halo(Identifier texture) { return ShaderPacks.plain() ? emissive(texture) : glow(texture); }

    /** Alpha-blended textured beam (vanilla translucent {@code beacon_beam}). */
    public static RenderType translucentBeam(Identifier texture) {
        return TRANSLUCENT_BEAM.computeIfAbsent(texture, id -> afterTerrain(create("translucent_beam",
                RenderSetup.builder(stage -> RenderPipelines.beaconBeam(new RenderPipelines.BeaconBeamParameters(true, stage))).withTexture("Sampler0", id).sortOnUpload())));
    }

    /** Textured additive ({@code ONE, ONE}) fullbright quads (vanilla {@code energy_swirl} without scrolling). */
    public static RenderType additive(Identifier texture) {
        return ADDITIVE.computeIfAbsent(texture, id -> afterTerrain(create("additive", entity(EntityRenderPipelineVariant.ENERGY_SWIRL)
                .withTexture("Sampler0", id).setTextureTransform(new TextureTransform.OffsetTextureTransform(0, 0)).useLightmap().useOverlay().sortOnUpload())));
    }

    /** Untextured additive colour quads ({@code SRC_ALPHA, ONE}); culled, so callers emit both windings. */
    public static RenderType additiveColor() { return ADDITIVE_COLOR; }

    /** Alpha-blended emissive entity quads (vanilla {@code entity_translucent_emissive}). */
    public static RenderType emissive(Identifier texture) {
        return EMISSIVE.computeIfAbsent(texture, id -> afterTerrain(create("emissive",
                entity(EntityRenderPipelineVariant.TRANSLUCENT_EMISSIVE).withTexture("Sampler0", id).useOverlay().sortOnUpload())));
    }

    /** Alpha-blended lit entity quads (vanilla {@code entity_translucent}), for effect shells. */
    public static RenderType translucentEntity(Identifier texture) {
        return TRANSLUCENT_ENTITY.computeIfAbsent(texture, id -> afterTerrain(create("translucent_entity",
                entity(EntityRenderPipelineVariant.TRANSLUCENT).withTexture("Sampler0", id).useLightmap().useOverlay().sortOnUpload())));
    }

    private static RenderSetup.RenderSetupBuilder entity(EntityRenderPipelineVariant variant) {
        return RenderSetup.builder(stage -> RenderPipelines.entity(new RenderPipelines.EntityParameters(variant, stage)));
    }
    private static RenderType create(String name, RenderSetup.RenderSetupBuilder setup) {
        return RenderTypeInvoker.draconicnext$create(DraconicNext.MOD_ID + ":" + name, setup.createRenderSetup());
    }
}
