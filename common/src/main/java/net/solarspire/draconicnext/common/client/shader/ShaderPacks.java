package net.solarspire.draconicnext.common.client.shader;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.renderer.BindGroupLayouts;
import org.jspecify.annotations.Nullable;

/**
 * Iris shader packs, through its public API and without depending on it. A pack replaces the shaders of every world draw
 * and only knows vanilla's pipelines: a draw through any other pipeline lands in an image the pack never reads, so it is
 * invisible. {@link DeferredEffects} therefore draws the Draconic Next effects after the pack has finished its image. Where
 * that is not possible the effects draw their {@linkplain #plain plain} look, and the pipelines that run on vanilla's vertex
 * data are {@linkplain #assign assigned} to the pack program that fits.
 */
public final class ShaderPacks {
    private static final String API = "net.irisshaders.iris.api.v0.";
    /** {@code IrisApi.getInstance()}; null without Iris. */
    private static final @Nullable Object IRIS = iris();
    private static final @Nullable MethodHandle IN_USE = question("isShaderPackInUse"), SHADOWS = question("isRenderingShadowPass");

    private static boolean renderingLevel;

    private ShaderPacks() {}

    /** Called around {@code LevelRenderer.render}, which also draws the hand under a pack. */
    public static void renderingLevel(boolean now) {
        renderingLevel = now;
        if (now) DeferredEffects.levelStarts();
    }

    /** True while a pack draws what is submitted now: everything in the level, but not item icons on screens. */
    public static boolean drawing() { return renderingLevel && inUse(); }

    /** True while an Iris shader pack draws the world. Cheap enough to ask per draw; it changes when the player toggles packs. */
    public static boolean inUse() { return ask(IN_USE); }

    /**
     * True when effects must use their plain look, drawn by the pack: in its shadow pass, and everywhere once
     * {@link DeferredEffects} has failed.
     */
    public static boolean plain() { return inUse() && (DeferredEffects.failed() || ask(SHADOWS)); }

    private static boolean ask(@Nullable MethodHandle question) {
        if (question == null) return false;
        try {
            return (boolean) question.invokeExact();
        } catch (Throwable e) {
            return false;
        }
    }

    /**
     * Lets shader packs draw {@code pipeline}, with the pack program for its vanilla vertex format. Call once per pipeline,
     * when it is made; returns it. Left alone, because they carry shader parameters no pack understands: pipelines on other
     * formats, and the sprite-less {@code SHADER_PARTICLE} (only the light map bound; the pack's particle program needs a
     * sprite sheet and the game would crash).
     */
    public static RenderPipeline assign(RenderPipeline pipeline) {
        if (IRIS == null || pipeline.getBindGroupLayouts().contains(BindGroupLayouts.SAMPLER2)) return pipeline;
        VertexFormat format = pipeline.getVertexFormatBinding(0);
        // Names of IrisProgram.
        String program = DefaultVertexFormat.BLOCK.equals(format) ? "BEACON_BEAM" : DefaultVertexFormat.PARTICLE.equals(format) ? "PARTICLES_TRANSLUCENT"
                : DefaultVertexFormat.POSITION_COLOR.equals(format) ? "BASIC" : null;
        if (program == null) return pipeline;
        try {
            Class<?> programs = Class.forName(API + "IrisProgram");
            Object value = programs.getField(program).get(null);
            Class.forName(API + "IrisApi").getMethod("assignPipeline", RenderPipeline.class, programs).invoke(IRIS, pipeline, value);
        } catch (ReflectiveOperationException | LinkageError e) {
            LogUtils.getLogger().warn("Shader packs will not draw {}: {}", pipeline.getLocation(), e.toString());
        }
        return pipeline;
    }

    private static @Nullable Object iris() {
        try {
            return Class.forName(API + "IrisApi").getMethod("getInstance").invoke(null);
        } catch (ClassNotFoundException e) {
            return null;
        } catch (ReflectiveOperationException | LinkageError e) {
            LogUtils.getLogger().warn("Iris is installed but its API did not answer", e);
            return null;
        }
    }

    private static @Nullable MethodHandle question(String name) {
        if (IRIS == null) return null;
        try {
            return MethodHandles.publicLookup().findVirtual(Class.forName(API + "IrisApi"), name, MethodType.methodType(boolean.class)).bindTo(IRIS);
        } catch (ReflectiveOperationException | LinkageError e) {
            LogUtils.getLogger().warn("Iris is installed but its API did not answer", e);
            return null;
        }
    }
}
