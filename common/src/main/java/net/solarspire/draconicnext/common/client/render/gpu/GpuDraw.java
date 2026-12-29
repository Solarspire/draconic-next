package net.solarspire.draconicnext.common.client.render.gpu;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.FeatureRendererType;
import net.minecraft.client.renderer.feature.submit.BatchableSubmit;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/**
 * One draw of a {@link GpuMesh}, executed by {@link GpuDrawRenderer}. The per-draw values travel in vanilla's
 * {@code DynamicTransforms} block, which gives every draw its own uniform slice; what they mean is up to the pipeline's
 * vertex shader:
 *
 * @param values {@code TextureMat}. World shapes use {@link #values}: the mesh to camera-relative transform with three
 *               shader parameters in the unused bottom row ({@code shaders/include/de_static.glsl})
 * @param colour {@code ColorModulator}
 * @param offset {@code ModelOffset}
 */
public record GpuDraw(Type type, GpuMesh mesh, int indexCount, Matrix4f values, Vector4f colour, Vector3f offset) implements BatchableSubmit {
    static final FeatureRendererType<GpuDraw> FEATURE = FeatureRendererType.create("draconicnext_static_mesh");
    private static final Vector3f NO_OFFSET = new Vector3f();

    /**
     * A pipeline with its texture and phase. {@code afterTerrain} draws with the additive effects after translucent
     * terrain ({@link net.solarspire.draconicnext.common.client.render.DERenderTypes#afterTerrain}).
     */
    public record Type(RenderPipeline pipeline, @Nullable Identifier texture, boolean afterTerrain) {}

    public GpuDraw(Type type, GpuMesh mesh, Matrix4f values, Vector4f colour) { this(type, mesh, mesh.indexCount(), values, colour, NO_OFFSET); }

    @Override public Object batchKey() { return type; }
    @Override public FeatureRendererType<GpuDraw> featureType() { return FEATURE; }

    /** {@code transform} (affine) with the shader parameters {@code p0, p1, p2} in its bottom row. */
    public static Matrix4f values(Matrix4f transform, float p0, float p1, float p2) {
        return new Matrix4f(transform).m03(p0).m13(p1).m23(p2);
    }

    /** ARGB as shader floats, exactly what the same colour in a vertex would decode to. */
    public static Vector4f colour(int argb) {
        return new Vector4f((argb >> 16 & 0xFF) / 255F, (argb >> 8 & 0xFF) / 255F, (argb & 0xFF) / 255F, (argb >>> 24) / 255F);
    }

    /** False when {@code collector} takes no feature submits (a wrapper of another mod): use the CPU path then. */
    public static boolean accepts(SubmitNodeCollector collector) { return collector.order(0) instanceof SubmitNodeCollection; }

    /**
     * After-terrain draws go one order ahead of everything else in that phase. Additive draws may swap among themselves,
     * but not with alpha blended ones, and as a feature of their own they would otherwise run last, on top of the
     * translucent particles that used to cover them.
     */
    public void submit(SubmitNodeCollector collector) {
        SubmitNodeCollection collection = (SubmitNodeCollection) collector.order(type.afterTerrain() ? -1 : 0);
        (type.afterTerrain() ? collection.afterTerrain : collection.solid).submit(this);
    }
}
