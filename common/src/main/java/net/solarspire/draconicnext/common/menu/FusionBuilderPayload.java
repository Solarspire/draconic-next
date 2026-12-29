package net.solarspire.draconicnext.common.menu;

import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.recipe.CustomFusionPack;
import java.io.IOException;

/** Saves the recipe laid out in the open builder; the items come from the server's own copy of the menu. */
public record FusionBuilderPayload(int menuId, String name, long energy, int tier, boolean tags) implements CustomPacketPayload {
    public static final Type<FusionBuilderPayload> TYPE = new Type<>(DraconicNext.id("fusion_builder"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FusionBuilderPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, FusionBuilderPayload::menuId, ByteBufCodecs.stringUtf8(CustomFusionPack.MAX_NAME), FusionBuilderPayload::name,
            ByteBufCodecs.VAR_LONG, FusionBuilderPayload::energy, ByteBufCodecs.VAR_INT, FusionBuilderPayload::tier,
            ByteBufCodecs.BOOL, FusionBuilderPayload::tags, FusionBuilderPayload::new);
    @Override public Type<FusionBuilderPayload> type() { return TYPE; }

    public void handle(ServerPlayer player) {
        if (!(player.containerMenu instanceof FusionBuilderMenu menu) || menu.containerId != menuId) return;
        if (!FusionBuilderMenu.allowed(player)) { tell(player, "not_allowed", ChatFormatting.RED); return; }
        if (!CustomFusionPack.validName(name)) { tell(player, "bad_name", ChatFormatting.RED); return; }
        String json;
        try { json = CustomFusionPack.json(player.registryAccess(), menu.catalyst(), menu.result(), menu.ingredients(), energy, tier, tags); }
        catch (IllegalArgumentException invalid) { tell(player, "incomplete", ChatFormatting.RED); return; }
        var server = player.level().getServer();
        try {
            boolean replaced = CustomFusionPack.save(server, name, json);
            tell(player, replaced ? "replaced" : "saved", ChatFormatting.GREEN);
        } catch (IOException failure) {
            LogUtils.getLogger().error("Could not save fusion recipe {}", name, failure);
            tell(player, "failed", ChatFormatting.RED);
            return;
        }
        CustomFusionPack.reload(server).exceptionally(failure -> {
            LogUtils.getLogger().error("Reload after saving fusion recipe {} failed", name, failure);
            server.execute(() -> tell(player, "failed", ChatFormatting.RED));
            return null;
        });
    }
    private void tell(ServerPlayer player, String key, ChatFormatting colour) {
        player.sendSystemMessage(Component.translatable("message.draconicnext.fusion_builder." + key, CustomFusionPack.NAME + ":" + name).withStyle(colour));
    }
}
