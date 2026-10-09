package net.solarspire.draconicnext.common.wireless;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import java.util.List;

/**
 * Server to client view of an open {@link CrystalMenu}: the crystal's links and wireless receivers in index order with their average RF/t, plus the wireless I/O mode.
 */
public record CrystalFlowPayload(int containerId, BlockPos pos, boolean wireless, boolean inputMode, List<BlockPos> links, List<Long> linkFlows,
                                 List<BlockPos> receivers, List<Integer> receiverSides, List<Long> receiverFlows) implements CustomPacketPayload {
    public static final CrystalFlowPayload EMPTY = new CrystalFlowPayload(-1, BlockPos.ZERO, false, false, List.of(), List.of(), List.of(), List.of(), List.of());
    private static final int MAX = 256;
    private static final StreamCodec<io.netty.buffer.ByteBuf, List<BlockPos>> POSITIONS = BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(MAX));
    private static final StreamCodec<io.netty.buffer.ByteBuf, List<Long>> FLOWS = ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list(MAX));
    private static final StreamCodec<io.netty.buffer.ByteBuf, List<Integer>> SIDES = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(MAX));
    public static final Type<CrystalFlowPayload> TYPE = new Type<>(DraconicNext.id("crystal_flows"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CrystalFlowPayload> STREAM_CODEC = StreamCodec.of((buf, payload) -> {
        buf.writeVarInt(payload.containerId);
        buf.writeBlockPos(payload.pos);
        buf.writeBoolean(payload.wireless);
        buf.writeBoolean(payload.inputMode);
        POSITIONS.encode(buf, payload.links);
        FLOWS.encode(buf, payload.linkFlows);
        POSITIONS.encode(buf, payload.receivers);
        SIDES.encode(buf, payload.receiverSides);
        FLOWS.encode(buf, payload.receiverFlows);
    }, buf -> new CrystalFlowPayload(buf.readVarInt(), buf.readBlockPos(), buf.readBoolean(), buf.readBoolean(), POSITIONS.decode(buf),
            FLOWS.decode(buf), POSITIONS.decode(buf), SIDES.decode(buf), FLOWS.decode(buf)));
    @Override public Type<CrystalFlowPayload> type() { return TYPE; }
}
