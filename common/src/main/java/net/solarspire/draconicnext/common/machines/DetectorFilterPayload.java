package net.solarspire.draconicnext.common.machines;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import java.util.List;

/** Advanced entity detector name filter (entity ids, player names or custom names), bounded in count and length. */
public record DetectorFilterPayload(int menuId, List<String> names) implements CustomPacketPayload {
    public static final Type<DetectorFilterPayload> TYPE = new Type<>(DraconicNext.id("detector_filter"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DetectorFilterPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DetectorFilterPayload::menuId,
            ByteBufCodecs.stringUtf8(DetectorSettings.MAX_NAME_LENGTH).apply(ByteBufCodecs.list(DetectorSettings.MAX_NAMES)), DetectorFilterPayload::names,
            DetectorFilterPayload::new);
    @Override public Type<DetectorFilterPayload> type() { return TYPE; }
    public void handle(ServerPlayer player) {
        if (player.containerMenu instanceof DetectorMenu menu && menu.containerId == menuId) menu.setNames(player, names);
    }
}
