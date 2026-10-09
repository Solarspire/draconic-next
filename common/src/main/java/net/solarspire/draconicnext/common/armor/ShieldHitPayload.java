package net.solarspire.draconicnext.common.armor;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Shield absorbed a hit; {@code power} is the remaining shield fraction. */
public record ShieldHitPayload(int entityId, float power) implements CustomPacketPayload {
    public static final Type<ShieldHitPayload> TYPE = new Type<>(DraconicNext.id("shield_hit"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ShieldHitPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> { buffer.writeVarInt(value.entityId); buffer.writeByte((int) (Math.clamp(value.power, 0F, 1F) * Byte.MAX_VALUE)); },
            buffer -> new ShieldHitPayload(buffer.readVarInt(), Math.clamp(buffer.readByte() / (float) Byte.MAX_VALUE, 0F, 1F)));
    @Override public Type<ShieldHitPayload> type() { return TYPE; }

    /** Sends to every player within 64 blocks. */
    static void send(Player hit, ServerLevel level, float power) {
        var payload = new ShieldHitPayload(hit.getId(), power);
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(hit) <= 64 * 64) DraconicNext.platform().sendToPlayer(viewer, payload);
        }
    }
}
