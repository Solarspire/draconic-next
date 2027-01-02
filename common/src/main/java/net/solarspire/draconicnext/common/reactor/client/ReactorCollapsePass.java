package net.solarspire.draconicnext.common.reactor.client;

import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.ShaderPacks;
import net.solarspire.draconicnext.common.client.shader.ShaderSettings;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.framegraph.FramePass;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.resource.RenderTargetDescriptor;
import com.mojang.blaze3d.resource.ResourceHandle;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/**
 * The reactor collapse screen pass ({@code shaders/post/reactor_collapse.fsh}, docs/next/explosion.md "Stellar
 * collapse"): added to the level frame graph after weather and the transparency composite, before the always-on-top pass
 * and the hand, only while a collapse is in range and shaders are on. Under an Iris shader pack the level image is only
 * finished after the whole frame graph, so the pass runs then instead ({@link #afterShaderPack}). It copies the level image, then redraws it through
 * a full-screen triangle that bends the space around a collapsing core (a gravitational-lens ring and heat shimmer that
 * only touch what lies behind the core), glitches the sky (sky pixels: the level depth is still clear there), lays the
 * bright point of the core on the sky, whitens it at the detonation and rolls the supernova shell across it.
 * <p>
 * Per-frame values travel in the {@code CollapseInfo} std140 block ({@link #UBO_SIZE} bytes):
 * {@code mat4 InvViewProj; vec4 CoreScreen; vec4 Lens; vec4 SkyA; vec4 SkyB; vec4 Light; vec4 Info; vec4 Extra}.
 */
public final class ReactorCollapsePass {
    private static final int UBO_SIZE = 64 + 7 * 16;
    private static final Vector4f CLEAR = new Vector4f(0, 0, 0, 0);
    private static @Nullable MappableRingBuffer ubo;
    /** Copy of the level image under a shader pack; the frame graph provides it otherwise. */
    private static @Nullable RenderTarget scene;

    private ReactorCollapsePass() {}

    /** One frame's values, gathered while the frame graph is built. */
    private record Frame(Matrix4f invViewProj, float[] values) {}

    /** {@code LevelRenderer.addMainPass} tail: adds the pass when there is anything to draw. */
    public static void addToFrame(FrameGraphBuilder graph, LevelTargetBundle targets) {
        if (!ReactorCollapse.active() || !ShaderSettings.useScreenShaders() || ShaderPacks.inUse()) return;
        Frame frame = prepare(DEShaders.partialTick());
        if (frame == null) return;
        RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        if (main.getColorTexture() == null || main.getDepthTexture() == null) return;
        FramePass pass = graph.addPass("draconicnext_reactor_collapse");
        targets.main = pass.readsAndWrites(targets.main);
        ResourceHandle<RenderTarget> mainHandle = targets.main;
        ResourceHandle<RenderTarget> scene = pass.createsInternal("draconicnext_collapse_scene",
                new RenderTargetDescriptor(main.width, main.height, new RenderTargetDescriptor.TextureProperties(CLEAR, main.getColorTexture().getFormat()), null));
        pass.executes(() -> execute(mainHandle.get(), scene.get(), frame));
    }

    /** After {@code LevelRenderer.render} and {@code DeferredEffects}: draws the pass over the image a shader pack has just finished. */
    public static void afterShaderPack() {
        if (!ReactorCollapse.active() || !ShaderSettings.useScreenShaders() || !ShaderPacks.inUse()) return;
        Frame frame = prepare(DEShaders.partialTick());
        RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        if (frame == null || main.getColorTexture() == null || main.getDepthTexture() == null) return;
        if (scene == null) scene = new TextureTarget("draconicnext_collapse_scene", main.width, main.height, main.getColorTexture().getFormat(), null);
        else if (scene.width != main.width || scene.height != main.height) scene.resize(main.width, main.height);
        execute(main, scene, frame);
    }

    private static @Nullable Frame prepare(float partialTick) {
        var minecraft = Minecraft.getInstance();
        Camera camera = minecraft.gameRenderer.mainCamera();
        Vec3 eye = camera.position();
        var sky = ReactorCollapse.sky(partialTick);
        var lens = ReactorCollapse.lens(eye, partialTick);
        boolean skyActive = sky != null && (sky.glitch() > 0.002F || sky.flash() > 0.002F || sky.glow() > 0.002F || sky.point() > 0.002F || sky.shell() > 0);
        if (!skyActive && lens == null) return null;
        Matrix4f viewProj = camera.getViewRotationProjectionMatrix(new Matrix4f());
        RenderTarget main = minecraft.gameRenderer.mainRenderTarget();
        float aspect = main.width / (float) Math.max(1, main.height);
        float[] v = new float[28];
        // CoreScreen: core centre in NDC, its radius on screen (NDC y units), its distance; Lens: strength, shimmer, ring radius, ring strength.
        if (lens != null) {
            Vec3 rel = lens.centre().subtract(eye);
            Vector4f clip = viewProj.transform(new Vector4f((float) rel.x, (float) rel.y, (float) rel.z, 1));
            if (clip.w > 0.05F) {
                Vector3fc up = camera.upVector();
                float cx = clip.x / clip.w, cy = clip.y / clip.w;
                v[0] = cx;
                v[1] = cy;
                v[2] = screenRadius(viewProj, rel, up, lens.radius(), cx, cy, aspect);
                v[3] = (float) rel.length();
                v[4] = Math.clamp(lens.strength(), 0, 1);
                v[5] = Math.clamp(lens.shimmer(), 0, 1);
                v[6] = screenRadius(viewProj, rel, up, lens.ringRadius(), cx, cy, aspect);
                v[7] = Math.clamp(lens.ring(), 0, 1);
                v[24] = lens.radius();
            }
        }
        if (sky != null) {
            // SkyA: tint, glitch, flash, afterglow; SkyB: direction of the core on the sky, point brightness.
            v[8] = sky.tint(); v[9] = sky.glitch(); v[10] = sky.flash(); v[11] = sky.glow();
            v[12] = sky.dx(); v[13] = sky.dy(); v[14] = sky.dz(); v[15] = sky.point();
            // Light: the core's light colour and the supernova shell progress.
            v[16] = sky.r(); v[17] = sky.g(); v[18] = sky.b(); v[19] = sky.shell();
            v[22] = sky.gentle() ? 1 : 0;
            v[25] = sky.weight();
        }
        // Info: clock (seconds, wrapped on the shader's 100 s period), aspect, gentle flag, NDC depth convention.
        // Extra: core radius in blocks (lens depth test), sky weight (shell strength).
        v[20] = DEShaders.wrap(DEShaders.time() / 20.0, 100);
        v[21] = aspect;
        v[23] = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? 1 : 0;
        return new Frame(viewProj.invert(new Matrix4f()), v);
    }

    /** Screen radius (NDC y units, x scaled by the aspect) of a sphere of {@code radius} blocks at {@code rel}. */
    private static float screenRadius(Matrix4f viewProj, Vec3 rel, Vector3fc up, float radius, float cx, float cy, float aspect) {
        if (radius <= 0) return 0;
        Vector4f edge = viewProj.transform(new Vector4f((float) rel.x + up.x() * radius, (float) rel.y + up.y() * radius, (float) rel.z + up.z() * radius, 1));
        if (edge.w <= 0.01F) return 4;
        float dx = (edge.x / edge.w - cx) * aspect, dy = edge.y / edge.w - cy;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private static void execute(RenderTarget main, RenderTarget scene, Frame frame) {
        var device = RenderSystem.getDevice();
        var encoder = device.createCommandEncoder();
        encoder.copyTextureToTexture(main.getColorTexture(), scene.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
        if (ubo == null) ubo = new MappableRingBuffer(() -> "Draconic Next reactor collapse", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE, UBO_SIZE);
        GpuBuffer buffer = ubo.currentBuffer();
        try (GpuBufferSlice.MappedView view = buffer.map(false, true)) {
            Std140Builder builder = Std140Builder.intoBuffer(view.data()).putMat4f(frame.invViewProj());
            float[] v = frame.values();
            for (int i = 0; i < v.length; i += 4) builder.putVec4(v[i], v[i + 1], v[i + 2], v[i + 3]);
        }
        var samplers = RenderSystem.getSamplerCache();
        try (RenderPass pass = encoder.createRenderPass(() -> "Draconic Next reactor collapse", RenderPassLayouts.COLOR_ONLY, main.getColorTextureView())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(DEShaders.REACTOR_COLLAPSE, pass.activeSubpass()));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("CollapseInfo", buffer);
            pass.setUniform("SceneSampler", scene.getColorTextureView(), samplers.getClampToEdge(FilterMode.LINEAR));
            pass.setUniform("DepthSampler", main.getDepthTextureView(), samplers.getClampToEdge(FilterMode.NEAREST));
            pass.draw(3, 1, 0, 0);
        }
        ubo.rotate();
    }
}
