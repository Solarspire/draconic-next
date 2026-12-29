package net.solarspire.draconicnext.common.menu;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Flow gate GUI: low and high rates plus the response curve ordinal. */
public record FlowSettingsPayload(int menuId, long low, long high, int response) implements CustomPacketPayload {
    public static final Type<FlowSettingsPayload> TYPE = new Type<>(DraconicNext.id("flow_settings"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FlowSettingsPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> { buffer.writeVarInt(value.menuId); buffer.writeLong(value.low); buffer.writeLong(value.high); buffer.writeVarInt(value.response); },
            buffer -> new FlowSettingsPayload(buffer.readVarInt(), buffer.readLong(), buffer.readLong(), buffer.readVarInt()));
    @Override public Type<FlowSettingsPayload> type() { return TYPE; }
    public void handle(ServerPlayer player) {
        var responses = net.solarspire.draconicnext.api.machine.FlowGateController.Response.values();
        if (response < 0 || response >= responses.length) return;
        if (player.containerMenu instanceof MachineMenu menu && menu.containerId == menuId && !menu.configureFlow(player, low, high, responses[response]) && menu.flowOverridden()) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.draconicnext.flow_gate_overridden").withStyle(net.minecraft.ChatFormatting.RED));
        }
    }
}
