package net.solarspire.draconicnext.common.client.shader;

import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.feature.QuadParticleFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.jspecify.annotations.Nullable;

/**
 * Draws the Draconic Next effects with their own shaders over the finished image of an Iris shader pack, so they look the
 * same with and without one. A pack owns every draw while the level renders, so the effects are held back: the submits of
 * every effect type ({@link DERenderTypes#isEffect}) and the particles on our own layers are collected here instead of in
 * the level's queues, and drawn once the pack has written its image, with the level's depth, camera and fog.
 * <p>
 * Opaque effects (crystals, cores) behind water or stained glass are drawn apart, against the depth from before those, and
 * blended into the image, so they shine through as they do without a pack; glows test against the final depth, also as without a pack. Items in the hand have their
 * own projection and are drawn last. The shadow pass is left alone: there the renderers submit their plain look
 * ({@link ShaderPacks#plain}), which casts the shadow.
 * <p>
 * If drawing ever fails, it is logged once and the plain look, drawn by the pack, takes over.
 */
public final class DeferredEffects {
    private static final Set<SingleQuadParticle.Layer> LAYERS = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final QuadParticleRenderState PARTICLES = new QuadParticleRenderState();
    private static SubmitNodeStorage level = new SubmitNodeStorage(), hand = new SubmitNodeStorage();
    private static boolean levelUsed, handUsed, opaqueUsed, depthCopied, failed;
    private static @Nullable GpuBufferSlice levelProjection, handProjection;
    private static final Matrix4f HAND_VIEW = new Matrix4f();
    /** The level depth before translucent terrain, and the opaque effects drawn against it. */
    private static @Nullable RenderTarget behind;
    private static final Vector4f CLEAR = new Vector4f(0, 0, 0, 0);

    private DeferredEffects() {}

    /** Marks a particle layer as ours. Returns it. */
    public static SingleQuadParticle.Layer layer(SingleQuadParticle.Layer layer) {
        LAYERS.add(layer);
        return layer;
    }

    static boolean failed() { return failed; }

    /** {@code LevelRenderer.render} head. */
    public static void levelStarts() {
        levelProjection = RenderSystem.getProjectionMatrixBuffer();
        depthCopied = false;
    }

    /** The queue that holds back a submit of {@code type}, or null when it belongs in the normal one. */
    public static @Nullable SubmitNodeCollection hold(RenderType type) {
        if (!DERenderTypes.isEffect(type) || !ShaderPacks.drawing() || ShaderPacks.plain()) return null;
        GpuBufferSlice projection = RenderSystem.getProjectionMatrixBuffer();
        if (projection == null || projection.equals(levelProjection)) {
            levelUsed = true;
            if (!DERenderTypes.isAfterTerrain(type)) opaqueUsed = true;
            return level.order(0);
        }
        handUsed = true;
        handProjection = projection;
        RenderSystem.getModelViewStack().get(HAND_VIEW);
        return hand.order(0);
    }

    /** Particles on our layers, asked while particles are extracted: the state to add them to instead, or null. */
    public static @Nullable QuadParticleRenderState hold(SingleQuadParticle.Layer layer, QuadParticleRenderState state) {
        return state != PARTICLES && !failed && LAYERS.contains(layer) && ShaderPacks.inUse() ? PARTICLES : null;
    }

    /**
     * {@code LevelRenderer.executeClassicTransparency} head: keeps the depth before translucent terrain. Copies need a
     * closed render pass, so {@code pass} is closed and an equal one returned; without opaque effects nothing happens.
     */
    public static RenderPass beforeTranslucents(RenderPass pass) {
        if (!opaqueUsed || depthCopied || failed) return pass;
        RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        pass.close();
        if (behind == null) behind = new TextureTarget("draconicnext_behind", main.width, main.height, main.getColorTexture().getFormat(), main.getDepthTexture().getFormat());
        else if (behind.width != main.width || behind.height != main.height) behind.resize(main.width, main.height);
        behind.copyDepthFrom(main);
        depthCopied = true;
        RenderPass next = pass(main, Optional.empty());
        RenderSystem.bindDefaultUniforms(next);
        return next;
    }

    /** After {@code LevelRenderer.render}: the pack's image is finished. */
    public static void draw(GpuBufferSlice fog, Matrix4fc view) {
        if (!levelUsed && !handUsed && PARTICLES.isEmpty()) return;
        GpuBufferSlice oldFog = RenderSystem.getShaderFog();
        RenderSystem.backupProjectionMatrix();
        try {
            RenderSystem.setShaderFog(fog);
            RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
            if (!PARTICLES.isEmpty()) level.order(0).afterTerrain.submit(new QuadParticleFeatureRenderer.Submit(PARTICLES, true));
            if (levelUsed || !PARTICLES.isEmpty()) draw(level, levelProjection, view, main, depthCopied ? behind : null);
            if (handUsed) draw(hand, handProjection, HAND_VIEW, main, null);
        } catch (RuntimeException e) {
            failed = true;
            level = new SubmitNodeStorage();
            hand = new SubmitNodeStorage();
            LogUtils.getLogger().error("Draconic Next effects cannot draw over this shader pack, using their plain look", e);
        } finally {
            RenderSystem.restoreProjectionMatrix();
            if (oldFog != null) RenderSystem.setShaderFog(oldFog);
            PARTICLES.clear();
            levelUsed = handUsed = opaqueUsed = false;
        }
    }

    private static void draw(SubmitNodeStorage storage, GpuBufferSlice projection, Matrix4fc view, RenderTarget main, @Nullable RenderTarget behind) {
        var renderer = Minecraft.getInstance().gameRenderer;
        RenderSystem.setProjectionMatrix(projection, ProjectionType.PERSPECTIVE);
        RenderSystem.getModelViewStack().pushMatrix().set(view);
        renderer.lighting().setupFor(Lighting.Entry.LEVEL);
        try (FeatureRenderDispatcher.PreparedFrame frame = renderer.featureRenderDispatcher().prepareFrame(storage)) {
            if (behind != null) {
                try (RenderPass pass = pass(behind, Optional.of(CLEAR))) {
                    RenderSystem.bindDefaultUniforms(pass);
                    frame.executeSolid(pass);
                }
                try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Draconic Next effects behind translucents",
                        RenderPassLayouts.COLOR_ONLY, main.getColorTextureView())) {
                    pass.setPipeline(RenderSystem.getCompiledPipeline(DEShaders.BEHIND_TRANSLUCENT, pass.activeSubpass()));
                    RenderSystem.bindDefaultUniforms(pass);
                    pass.setUniform("EffectSampler", behind.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                    pass.draw(3, 1, 0, 0);
                }
            }
            // In full where nothing is in front.
            try (RenderPass pass = pass(main, Optional.empty())) {
                RenderSystem.bindDefaultUniforms(pass);
                frame.executeSolid(pass);
                frame.executeTranslucentAfterTerrain(pass);
            }
        } finally {
            RenderSystem.getModelViewStack().popMatrix();
        }
    }

    private static RenderPass pass(RenderTarget target, Optional<Vector4fc> clear) {
        return RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Draconic Next effects", RenderPassLayouts.COLOR_DEPTH, target.getColorTextureView(), clear,
                target.getDepthTextureView(), OptionalDouble.empty());
    }
}
