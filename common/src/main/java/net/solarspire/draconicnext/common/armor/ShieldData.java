package net.solarspire.draconicnext.common.armor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;

/** Shield points held by one armor piece. Older stacks may also carry an {@code entropy} field, which is ignored. */
public record ShieldData(float points) {
    public static final ShieldData EMPTY = new ShieldData(0);
    public static final Codec<ShieldData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.FLOAT.optionalFieldOf("points", 0F).forGetter(ShieldData::points)
    ).apply(instance, ShieldData::of));
    public static final StreamCodec<ByteBuf, ShieldData> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> buffer.writeFloat(value.points), buffer -> of(buffer.readFloat()));
    public ShieldData {
        if (!(points >= 0) || Float.isInfinite(points)) throw new IllegalArgumentException("Invalid shield data");
    }
    /** Sanitizes untrusted values to a valid point count. */
    public static ShieldData of(float points) { return new ShieldData(Float.isFinite(points) ? Math.max(0, points) : 0); }
}
