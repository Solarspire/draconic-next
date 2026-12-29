package net.solarspire.draconicnext.common.client.render.gpu;

import com.mojang.blaze3d.buffers.GpuBuffer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

/** Quads in a persistent vertex buffer, made and tracked by {@link GpuMeshes}. Render thread only. */
public final class GpuMesh {
    final String label;
    final GpuBuffer buffer;
    final int indexCount;
    /** The mesh is freed once this block entity has left the client level; null for shared meshes and once freed. */
    @Nullable BlockEntity owner;

    GpuMesh(String label, GpuBuffer buffer, int indexCount, @Nullable BlockEntity owner) {
        this.label = label;
        this.buffer = buffer;
        this.indexCount = indexCount;
        this.owner = owner;
    }

    public int indexCount() { return indexCount; }
    /** True once freed; the holder then bakes a new one. */
    public boolean isClosed() { return buffer.isClosed(); }
    void close() {
        buffer.close();
        owner = null;
    }
}
