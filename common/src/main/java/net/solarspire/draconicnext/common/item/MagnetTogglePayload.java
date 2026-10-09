package net.solarspire.draconicnext.common.item;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Magnet toggle key: flips every magnet in the player's inventory (including the off hand). */
public record MagnetTogglePayload() implements CustomPacketPayload {
    public static final Type<MagnetTogglePayload> TYPE = new Type<>(DraconicNext.id("toggle_magnets"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MagnetTogglePayload> STREAM_CODEC = StreamCodec.unit(new MagnetTogglePayload());
    @Override public Type<MagnetTogglePayload> type() { return TYPE; }
    public void handle(ServerPlayer player) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (!(stack.getItem() instanceof MagnetItem)) continue;
            boolean enabled = !MagnetItem.enabled(stack);
            stack.set(DraconicNext.content().magnetEnabled.get(), enabled);
            player.sendSystemMessage(Component.translatable("chat.item_dislocator_" + (enabled ? "activate" : "deactivate") + ".msg"), true);
        }
    }
}
