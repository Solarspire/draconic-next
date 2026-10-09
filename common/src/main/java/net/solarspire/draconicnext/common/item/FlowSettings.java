package net.solarspire.draconicnext.common.item;

import net.solarspire.draconicnext.api.machine.FlowGateController.Response;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;

/** Flow gate settings kept on the dropped item: low and high rates and the response curve. */
public record FlowSettings(long low, long high, Response response) {
    private static final Codec<Long> RATE = Codec.LONG.validate(value -> value >= 0 ? DataResult.success(value) : DataResult.error(() -> "Negative flow rate"));
    private static final Codec<Response> RESPONSE = Codec.STRING.xmap(FlowSettings::response, Response::name);
    public static final Codec<FlowSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            RATE.fieldOf("low").forGetter(FlowSettings::low), RATE.fieldOf("high").forGetter(FlowSettings::high),
            RESPONSE.optionalFieldOf("response", Response.SMOOTH).forGetter(FlowSettings::response)).apply(instance, FlowSettings::new));
    public static final StreamCodec<ByteBuf, FlowSettings> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> { buffer.writeLong(value.low); buffer.writeLong(value.high); buffer.writeByte(value.response.ordinal()); },
            buffer -> new FlowSettings(buffer.readLong(), buffer.readLong(), response(buffer.readUnsignedByte())));
    public FlowSettings {
        if (low < 0 || high < 0) throw new IllegalArgumentException("Negative flow rate");
        java.util.Objects.requireNonNull(response);
    }
    /** Unknown names fall back to the default curve. */
    public static Response response(String name) {
        for (Response response : Response.values()) if (response.name().equals(name)) return response;
        return Response.SMOOTH;
    }
    private static Response response(int ordinal) {
        Response[] values = Response.values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : Response.SMOOTH;
    }
}
