package net.solarspire.draconicnext.common.client.render.gpu;

import net.solarspire.draconicnext.common.client.ClientRegistrar;
import net.solarspire.draconicnext.common.client.shader.ShaderSettings;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import java.io.IOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Chooses how the energy effects draw: from {@link GpuMeshes persistent GPU meshes}, or through the CPU path
 * ({@code submitCustomGeometry}) while an Iris shader pack is active (Iris replaces the render targets and pipelines),
 * with {@code useShaders} off, and after a failure.
 * <p>
 * Debug switches (JVM system properties):
 * <ul>
 *   <li>{@code -Ddraconicnext.render.cpu=true}: the old path, that is the CPU path with sorted quads and without frustum
 *   culling.</li>
 *   <li>{@code -Ddraconicnext.render.debug=true}: logs every mesh baked or freed with the live count, and reads the file
 *   {@code draconicnext-render.txt} in the game directory every second: {@code cpu} selects the old path, {@code gpu}
 *   the new one, so both can be compared in one session.</li>
 * </ul>
 */
public final class RenderPath {
    static final boolean DEBUG = Boolean.getBoolean("draconicnext.render.debug");
    private static boolean old = Boolean.getBoolean("draconicnext.render.cpu");
    private static int ticks;
    /** {@code IrisApi.isShaderPackInUse()} bound to its instance; null without Iris. */
    private static final @Nullable MethodHandle SHADER_PACK = irisHandle();

    private RenderPath() {}

    public static void register(ClientRegistrar registrar) { GpuMeshes.register(registrar); }

    /** True when draws submitted to {@code collector} may come from persistent meshes. */
    public static boolean gpu(SubmitNodeCollector collector) {
        return !old && GpuMeshes.available() && ShaderSettings.useShaders() && !shaderPack() && GpuDraw.accepts(collector);
    }

    /** The old path is forced ({@code draconicnext.render.cpu}). */
    public static boolean old() { return old; }
    public static void forceOld(boolean force) { old = force; }

    /**
     * The view frustum to cull against for a frame extracted at {@code camera}, or null when nothing may be culled: on
     * the old path, under a shader pack (its shadow pass looks from the sun) and for views of another camera.
     */
    public static @Nullable Frustum frustum(Vec3 camera) {
        if (old || shaderPack()) return null;
        Frustum frustum = Minecraft.getInstance().gameRenderer.mainCamera().getCullFrustum();
        return frustum.getCamX() == camera.x && frustum.getCamY() == camera.y && frustum.getCamZ() == camera.z ? frustum : null;
    }

    private static boolean shaderPack() {
        if (SHADER_PACK == null) return false;
        try {
            return (boolean) SHADER_PACK.invokeExact();
        } catch (Throwable e) {
            return true;
        }
    }

    private static @Nullable MethodHandle irisHandle() {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            Object instance = lookup.findStatic(api, "getInstance", MethodType.methodType(api)).invoke();
            return lookup.findVirtual(api, "isShaderPackInUse", MethodType.methodType(boolean.class)).bindTo(instance);
        } catch (Throwable e) {
            return null;
        }
    }

    static void tick() {
        if (!DEBUG || ++ticks % 20 != 0) return;
        Path file = Minecraft.getInstance().gameDirectory.toPath().resolve("draconicnext-render.txt");
        if (!Files.exists(file)) return;
        try {
            boolean wanted = Files.readString(file).strip().equalsIgnoreCase("cpu");
            if (wanted != old) {
                old = wanted;
                LogUtils.getLogger().info("Render path: {}, live meshes={} ({} bytes)", old ? "old (cpu)" : "new (gpu)", GpuMeshes.liveCount(), GpuMeshes.liveBytes());
            }
        } catch (IOException e) {
            LogUtils.getLogger().warn("Cannot read {}: {}", file, e.toString());
        }
    }
}
