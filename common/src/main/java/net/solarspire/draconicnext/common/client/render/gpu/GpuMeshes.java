package net.solarspire.draconicnext.common.client.render.gpu;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ClientRegistrar;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Every live {@link GpuMesh} and its lifetime. Meshes are baked on first use and freed
 * <ul>
 *   <li>on the client tick after their owner left the level (block broken, chunk unloaded or resent),</li>
 *   <li>all together when the client level changes (dimension change, disconnect), when resources reload, when the
 *   feature renderers close and when the GPU path is switched off after a failure.</li>
 * </ul>
 * Holders only keep a reference and bake again when {@link GpuMesh#isClosed()}. Render thread only; the client ticks there.
 */
public final class GpuMeshes {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<GpuMesh> LIVE = new ArrayList<>();
    private static @Nullable ClientLevel level;
    private static boolean failed;

    private GpuMeshes() {}

    static void register(ClientRegistrar registrar) {
        registrar.clientTick(GpuMeshes::sweep);
        registrar.reloadListener(DraconicNext.id("gpu_meshes"), resources -> freeAll("resource reload"));
    }

    /** False after a failure on the GPU path; everything then draws through the CPU path until the game restarts. */
    static boolean available() { return !failed; }
    public static int liveCount() { return LIVE.size(); }
    public static long liveBytes() {
        long bytes = 0;
        for (GpuMesh mesh : LIVE) bytes += mesh.buffer.size();
        return bytes;
    }

    /** Uploads the quads {@code geometry} writes. Null when that fails, which also switches the GPU path off. */
    public static @Nullable GpuMesh bake(String label, VertexFormat format, @Nullable BlockEntity owner, Consumer<VertexConsumer> geometry) {
        RenderSystem.assertOnRenderThread();
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(4096 * format.getVertexSize())) {
            BufferBuilder builder = new BufferBuilder(bytes, PrimitiveTopology.QUADS, format);
            geometry.accept(builder);
            try (MeshData data = builder.buildOrThrow()) {
                GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> DraconicNext.MOD_ID + " " + label, GpuBuffer.USAGE_VERTEX, data.vertexBuffer());
                GpuMesh mesh = new GpuMesh(label, buffer, data.drawState().indexCount(), owner);
                LIVE.add(mesh);
                debug("baked " + label);
                return mesh;
            }
        } catch (RuntimeException e) {
            fail("baking " + label, e);
            return null;
        }
    }

    public static void free(@Nullable GpuMesh mesh) {
        if (mesh == null || !LIVE.remove(mesh)) return;
        mesh.close();
        debug("freed " + mesh.label);
    }

    static void freeAll(String reason) {
        if (LIVE.isEmpty()) return;
        freeIf(mesh -> true);
        debug("freed all: " + reason);
    }

    /** Switches the GPU path off for the rest of the session. */
    static void fail(String what, Throwable cause) {
        if (failed) return;
        failed = true;
        LOGGER.warn("Draconic Next draws its energy effects through the CPU path from now on, the GPU path failed while {}", what, cause);
        freeAll("failure");
    }

    private static void sweep() {
        ClientLevel current = Minecraft.getInstance().level;
        if (current != level) {
            level = current;
            freeAll("level change");
        } else if (!LIVE.isEmpty()) {
            if (freeIf(mesh -> mesh.owner != null && (mesh.owner.isRemoved() || mesh.owner.getLevel() != current))) debug("freed by removal of the owner");
        }
        RenderPath.tick();
    }

    private static boolean freeIf(Predicate<GpuMesh> condition) {
        return LIVE.removeIf(mesh -> {
            if (!condition.test(mesh)) return false;
            mesh.close();
            return true;
        });
    }

    private static void debug(String event) {
        if (RenderPath.DEBUG) LOGGER.info("GPU meshes: {}, live={} ({} bytes)", event, LIVE.size(), liveBytes());
    }
}
