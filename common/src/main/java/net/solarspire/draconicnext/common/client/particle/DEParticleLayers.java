package net.solarspire.draconicnext.common.client.particle;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.DeferredEffects;

/**
 * Particle layers for the DE particles. Energy effects are depth tested like any particle, so solid geometry (blocks, the
 * energy core sphere) hides them; only the axe selection ghost draws over everything.
 */
public final class DEParticleLayers {
    private static RenderPipeline pipeline(String name, boolean depthTest) {
        // 26.x uses a reversed depth range: nearer is greater.
        return DEShaders.translucent(() -> RenderPipeline.builder()
                .withLocation(DraconicNext.id("pipeline/" + name))
                .withBindGroupLayout(BindGroupLayouts.GLOBALS)
                .withBindGroupLayout(BindGroupLayouts.PROJECTION).withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                .withBindGroupLayout(BindGroupLayouts.FOG)
                .withVertexShader("core/particle")
                .withFragmentShader("core/particle")
                .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER2)
                .withVertexBinding(0, DefaultVertexFormat.PARTICLE)
                .withPrimitiveTopology(PrimitiveTopology.QUADS), BlendFunction.TRANSLUCENT,
                new DepthStencilState(depthTest ? CompareOp.GREATER_THAN_OR_EQUAL : CompareOp.ALWAYS_PASS, false));
    }

    /** A translucent particle layer with the improved transparency set of its pipeline. */
    public static SingleQuadParticle.Layer layer(Identifier atlas, RenderPipeline pipeline) {
        return DeferredEffects.layer(new SingleQuadParticle.Layer(true, atlas, pipeline, DEShaders.oit(pipeline)));
    }
    /** Translucent particle-atlas sprites for energy effects; depth tested, never written. */
    public static final SingleQuadParticle.Layer OVERLAY = layer(TextureAtlas.LOCATION_PARTICLES, pipeline("de_overlay_particle", true));
    /** Translucent block-atlas sprites drawn over everything (the axe selection ghost). */
    public static final SingleQuadParticle.Layer OVERLAY_BLOCKS = layer(TextureAtlas.LOCATION_BLOCKS, pipeline("de_overlay_block_particle", false));
    /** Translucent particle-atlas sprites drawn over everything: the stars falling into a dislocator portal's surface. */
    public static final SingleQuadParticle.Layer THROUGH = layer(TextureAtlas.LOCATION_PARTICLES, pipeline("de_through_particle", false));
    /** Ordinary depth-tested translucent particle-atlas sprites. */
    public static final SingleQuadParticle.Layer DEPTH = SingleQuadParticle.Layer.TRANSLUCENT;
    private DEParticleLayers() {}
}
