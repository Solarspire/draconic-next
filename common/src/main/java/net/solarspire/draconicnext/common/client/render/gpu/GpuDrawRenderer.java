package net.solarspire.draconicnext.common.client.render.gpu;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.ScissorState;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.renderer.DynamicUniforms;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.FeatureRenderer;
import net.minecraft.client.renderer.feature.FeatureRendererMap;
import net.minecraft.client.renderer.rendertype.OutputTarget;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Draws all {@link GpuDraw}s of a phase in one render pass, from their persistent buffers: no vertex is written or
 * uploaded per frame. The pass is set up like vanilla's {@code PreparedRenderType.drawFromBuffer}.
 */
public final class GpuDrawRenderer implements FeatureRenderer<GpuDraw> {
    /** Uniform slices per prepared group, null for a group that failed to prepare. */
    private final List<GpuBufferSlice @Nullable []> groups = new ArrayList<>();
    private int maxIndexCount;

    private GpuDrawRenderer() {}

    /** Called by {@code FeatureRenderDispatcherMixin} for every dispatcher. */
    public static void register(FeatureRendererMap renderers) { renderers.put(GpuDraw.FEATURE, new GpuDrawRenderer()); }

    @Override public void beginPrepare(FeatureFrameContext context) { maxIndexCount = 0; }

    @Override public void prepareGroup(FeatureFrameContext context, List<GpuDraw> draws, boolean strictlyOrdered) {
        try {
            Matrix4f modelView = RenderSystem.getModelViewMatrixCopy();
            DynamicUniforms.Transform[] transforms = new DynamicUniforms.Transform[draws.size()];
            for (int i = 0; i < transforms.length; i++) {
                GpuDraw draw = draws.get(i);
                transforms[i] = new DynamicUniforms.Transform(modelView, draw.colour(), draw.offset(), draw.values());
                maxIndexCount = Math.max(maxIndexCount, draw.indexCount());
            }
            groups.add(RenderSystem.getDynamicUniforms().writeTransforms(transforms));
        } catch (RuntimeException e) {
            groups.add(null);
            GpuMeshes.fail("preparing a draw", e);
        }
    }

    /** Grows the shared quad index buffer before any render pass opens. */
    @Override public void finishPrepare(FeatureFrameContext context) {
        if (maxIndexCount > 0) RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).getBuffer(maxIndexCount);
    }

    @Override public void executeGroup(FeatureFrameContext context, int groupIndex, List<GpuDraw> draws, boolean strictlyOrdered) {
        GpuBufferSlice[] uniforms = groups.get(groupIndex);
        if (uniforms == null || !GpuMeshes.available()) return;
        try {
            RenderTarget target = OutputTarget.MAIN_TARGET.getRenderTarget();
            GpuTextureView colour = RenderSystem.outputColorTextureOverride != null ? RenderSystem.outputColorTextureOverride : target.getColorTextureView();
            GpuTextureView depth = !target.useDepth ? null
                    : RenderSystem.outputDepthTextureOverride != null ? RenderSystem.outputDepthTextureOverride : target.getDepthTextureView();
            RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
            GpuBuffer indexBuffer = indices.getBuffer(maxIndexCount);
            ScissorState scissor = RenderSystem.getScissorStateForRenderTypeDraws();
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Draconic Next static meshes",
                    colour, Optional.empty(), depth, OptionalDouble.empty())) {
                if (scissor.enabled()) pass.enableScissor(scissor.x(), scissor.y(), scissor.width(), scissor.height());
                GpuDraw.Type bound = null;
                GpuMesh mesh = null;
                for (int i = 0; i < uniforms.length; i++) {
                    GpuDraw draw = draws.get(i);
                    if (draw.mesh().isClosed()) continue;
                    if (draw.type() != bound) {
                        boolean first = bound == null;
                        bound = draw.type();
                        pass.setPipeline(bound.pipeline());
                        if (first) {
                            RenderSystem.bindDefaultUniforms(pass);
                            pass.setIndexBuffer(indexBuffer, indices.type());
                        }
                        if (bound.texture() != null) {
                            var texture = context.textureManager().getTexture(bound.texture());
                            pass.bindTexture("Sampler0", texture.getTextureView(), texture.getSampler());
                        }
                    }
                    if (draw.mesh() != mesh) {
                        mesh = draw.mesh();
                        pass.setVertexBuffer(0, mesh.buffer.slice());
                    }
                    pass.setUniform("DynamicTransforms", uniforms[i]);
                    pass.drawIndexed(draw.indexCount(), 1, 0, 0, 0);
                }
            }
        } catch (RuntimeException e) {
            GpuMeshes.fail("drawing", e);
        }
    }

    @Override public void finishExecute(FeatureFrameContext context) { groups.clear(); }
    @Override public void close() {
        groups.clear();
        GpuMeshes.freeAll("renderer closed");
    }
}
