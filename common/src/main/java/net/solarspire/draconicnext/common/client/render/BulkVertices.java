package net.solarspire.draconicnext.common.client.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.util.Mth;
import net.solarspire.draconicnext.common.client.render.gpu.RenderPath;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Sodium's bulk vertex writer, without depending on Sodium: finished vertices in {@link DefaultVertexFormat#ENTITY} go into
 * a buffer as blocks of memory instead of one call per vertex. The bytes are the ones the vanilla buffer would hold.
 */
public final class BulkVertices {
    /** Bytes per vertex: position, colour (ABGR), UV, overlay, light, packed normal. */
    public static final int STRIDE = 36;
    private static final @Nullable MethodHandle TRY_OF, PUSH;
    static {
        MethodHandle tryOf = null, push = null;
        try {
            Class<?> writer = Class.forName("net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter");
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            push = lookup.findVirtual(writer, "push", MethodType.methodType(void.class, MemoryStack.class, long.class, int.class, VertexFormat.class))
                    .asType(MethodType.methodType(void.class, Object.class, MemoryStack.class, long.class, int.class, VertexFormat.class));
            tryOf = lookup.findStatic(writer, "tryOf", MethodType.methodType(writer, VertexConsumer.class)).asType(MethodType.methodType(Object.class, VertexConsumer.class));
        } catch (ReflectiveOperationException | LinkageError e) {
            // No Sodium, or a version with another writer: vertices go one by one.
        }
        TRY_OF = DefaultVertexFormat.ENTITY.getVertexSize() == STRIDE ? tryOf : null;
        PUSH = push;
    }
    private BulkVertices() {}

    /** The bulk writer of {@code buffer}, or null if it only takes single vertices or the old render path is forced. */
    public static @Nullable Object of(VertexConsumer buffer) {
        if (TRY_OF == null || RenderPath.old()) return null;
        try {
            return (Object) TRY_OF.invokeExact(buffer);
        } catch (Throwable e) {
            return null;
        }
    }
    public static void push(Object writer, long vertices, int count) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PUSH.invokeExact(writer, stack, vertices, count, DefaultVertexFormat.ENTITY);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }
    /** A normal as the vanilla buffer packs it. */
    public static int normal(float x, float y, float z) { return pack(x) | pack(y) << 8 | pack(z) << 16; }
    private static int pack(float c) { return (int) (Mth.clamp(c, -1.0F, 1.0F) * 127.0F) & 0xFF; }
}
