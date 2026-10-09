package net.solarspire.draconicnext.common.armor;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** The wearer's own shield entropy (0-1), for the armor HUD. */
public record ShieldStatePayload(float entropy) implements CustomPacketPayload {
    public static final Type<ShieldStatePayload> TYPE = new Type<>(DraconicNext.id("shield_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ShieldStatePayload> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> buffer.writeByte(Math.round(Math.clamp(value.entropy, 0F, 1F) * 250)),
            buffer -> new ShieldStatePayload(Math.clamp(buffer.readUnsignedByte() / 250F, 0F, 1F)));
    @Override public Type<ShieldStatePayload> type() { return TYPE; }
}
