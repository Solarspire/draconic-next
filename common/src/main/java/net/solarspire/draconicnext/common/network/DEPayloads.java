package net.solarspire.draconicnext.common.network;

import net.solarspire.draconicnext.common.menu.FlowSettingsPayload;
import net.solarspire.draconicnext.common.particle.ParticleSettingsPayload;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Every DE payload, so loaders register the whole table instead of editing their entrypoints per feature.
 * Features add entries while content is constructed, before loaders register payloads.
 */
public final class DEPayloads {
    /** Handlers run on the server thread and must validate the sender's menu, range and permissions themselves. */
    public record Serverbound<T extends CustomPacketPayload>(CustomPacketPayload.Type<T> type,
            StreamCodec<RegistryFriendlyByteBuf, T> codec, BiConsumer<T, ServerPlayer> handler) {}
    /** Handlers run on the client thread; keep client class references inside the handler body. */
    public record Clientbound<T extends CustomPacketPayload>(CustomPacketPayload.Type<T> type,
            StreamCodec<RegistryFriendlyByteBuf, T> codec, Consumer<T> handler) {}
    private static final List<Serverbound<?>> SERVER = new ArrayList<>(List.of(
            new Serverbound<>(ParticleSettingsPayload.TYPE, ParticleSettingsPayload.STREAM_CODEC, ParticleSettingsPayload::handle),
            new Serverbound<>(net.solarspire.draconicnext.common.menu.FusionBuilderPayload.TYPE,
                    net.solarspire.draconicnext.common.menu.FusionBuilderPayload.STREAM_CODEC, net.solarspire.draconicnext.common.menu.FusionBuilderPayload::handle),
            new Serverbound<>(FlowSettingsPayload.TYPE, FlowSettingsPayload.STREAM_CODEC, FlowSettingsPayload::handle),
            new Serverbound<>(net.solarspire.draconicnext.common.item.MagnetTogglePayload.TYPE,
                    net.solarspire.draconicnext.common.item.MagnetTogglePayload.STREAM_CODEC, net.solarspire.draconicnext.common.item.MagnetTogglePayload::handle)));
    private static final List<Clientbound<?>> CLIENT = new ArrayList<>(List.of(
            new Clientbound<>(net.solarspire.draconicnext.common.recipe.FusionRecipesPayload.TYPE,
                    net.solarspire.draconicnext.common.recipe.FusionRecipesPayload.STREAM_CODEC,
                    net.solarspire.draconicnext.common.recipe.FusionRecipesPayload::handle)));
    public static final List<Serverbound<?>> SERVERBOUND = Collections.unmodifiableList(SERVER);
    public static final List<Clientbound<?>> CLIENTBOUND = Collections.unmodifiableList(CLIENT);
    public static <T extends CustomPacketPayload> void serverbound(CustomPacketPayload.Type<T> type,
            StreamCodec<RegistryFriendlyByteBuf, T> codec, BiConsumer<T, ServerPlayer> handler) { SERVER.add(new Serverbound<>(type, codec, handler)); }
    public static <T extends CustomPacketPayload> void clientbound(CustomPacketPayload.Type<T> type,
            StreamCodec<RegistryFriendlyByteBuf, T> codec, Consumer<T> handler) { CLIENT.add(new Clientbound<>(type, codec, handler)); }
    private DEPayloads() {}
}
