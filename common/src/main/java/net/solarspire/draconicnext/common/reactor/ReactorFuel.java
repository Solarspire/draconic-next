package net.solarspire.draconicnext.common.reactor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Fuel carried by a broken reactor core item: {@code reactable} is fresh fuel, {@code converted} is spent chaos (same units). */
public record ReactorFuel(double reactable, double converted) {
    public ReactorFuel {
        if (!Double.isFinite(reactable) || !Double.isFinite(converted) || reactable < 0 || converted < 0) throw new IllegalArgumentException("Invalid reactor fuel");
    }
    public static final Codec<ReactorFuel> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.DOUBLE.fieldOf("reactable").forGetter(ReactorFuel::reactable),
            Codec.DOUBLE.fieldOf("converted").forGetter(ReactorFuel::converted)).apply(instance, ReactorFuel::new));
    public static final StreamCodec<ByteBuf, ReactorFuel> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, ReactorFuel::reactable, ByteBufCodecs.DOUBLE, ReactorFuel::converted, ReactorFuel::new);
}
