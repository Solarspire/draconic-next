package net.solarspire.draconicnext.common.transport;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server answer to {@link BoundLinkQueryPayload}: unknown, carried by a player, or stored in a block. */
public record BoundLinkInfoPayload(String linkId, int kind, String dimension, BlockPos pos) implements CustomPacketPayload {
    public static final int UNKNOWN = 0, PLAYER = 1, BLOCK = 2;
    public static final Type<BoundLinkInfoPayload> TYPE = new Type<>(DraconicNext.id("bound_link_info"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BoundLinkInfoPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(80), BoundLinkInfoPayload::linkId, ByteBufCodecs.VAR_INT, BoundLinkInfoPayload::kind,
            ByteBufCodecs.stringUtf8(256), BoundLinkInfoPayload::dimension, BlockPos.STREAM_CODEC, BoundLinkInfoPayload::pos, BoundLinkInfoPayload::new);
    static BoundLinkInfoPayload unknown(String linkId) { return new BoundLinkInfoPayload(linkId, UNKNOWN, "", BlockPos.ZERO); }
    @Override public Type<BoundLinkInfoPayload> type() { return TYPE; }
    public static void handle(BoundLinkInfoPayload payload) { BoundLinkCache.accept(payload); }
}
