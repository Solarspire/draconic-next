package net.solarspire.draconicnext.common.transport;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Client asks where a bound dislocator half was last reported, for tooltips. */
public record BoundLinkQueryPayload(String linkId) implements CustomPacketPayload {
    public static final Type<BoundLinkQueryPayload> TYPE = new Type<>(DraconicNext.id("bound_link_query"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BoundLinkQueryPayload> STREAM_CODEC =
            ByteBufCodecs.stringUtf8(80).map(BoundLinkQueryPayload::new, BoundLinkQueryPayload::linkId).cast();
    @Override public Type<BoundLinkQueryPayload> type() { return TYPE; }

    public static void handle(BoundLinkQueryPayload payload, ServerPlayer player) {
        var server = player.level().getServer();
        if (server == null) return;
        // Only links whose half the asking player is holding may be queried.
        boolean asked = false;
        for (int slot = 0; slot < player.getInventory().getContainerSize() && !asked; slot++) {
            BoundLink link = BoundDislocatorItem.link(player.getInventory().getItem(slot));
            asked = link != null && !link.isPlayer() && link.partnerId().equals(payload.linkId);
        }
        if (!asked) return;
        var holder = BoundLinkData.get(server).get(payload.linkId);
        BoundLinkInfoPayload reply;
        if (holder == null) reply = BoundLinkInfoPayload.unknown(payload.linkId);
        else if (holder.player().isPresent()) {
            var carrier = server.getPlayerList().getPlayer(holder.player().get());
            reply = carrier != null && BoundDislocatorItem.carries(carrier, payload.linkId) ? new BoundLinkInfoPayload(payload.linkId, BoundLinkInfoPayload.PLAYER,
                    holder.dimension().identifier().toString(), holder.pos()) : BoundLinkInfoPayload.unknown(payload.linkId);
        } else {
            reply = new BoundLinkInfoPayload(payload.linkId, BoundLinkInfoPayload.BLOCK, holder.dimension().identifier().toString(), holder.pos());
        }
        DraconicNext.platform().sendToPlayer(player, reply);
    }
}
