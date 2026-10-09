package net.solarspire.draconicnext.common.particle;

import net.solarspire.draconicnext.api.machine.ParticleSettings;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.menu.ParticleMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

public record ParticleSettingsPayload(BlockPos position, ParticleSettings settings) implements CustomPacketPayload {
    public static final Type<ParticleSettingsPayload> TYPE = new Type<>(DraconicNext.id("particle_settings"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ParticleSettingsPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override public ParticleSettingsPayload decode(RegistryFriendlyByteBuf buffer) { return new ParticleSettingsPayload(buffer.readBlockPos(), ParticleSettingsCodec.STREAM_CODEC.decode(buffer)); }
        @Override public void encode(RegistryFriendlyByteBuf buffer, ParticleSettingsPayload payload) { buffer.writeBlockPos(payload.position); ParticleSettingsCodec.STREAM_CODEC.encode(buffer, payload.settings); }
    };
    @Override public Type<ParticleSettingsPayload> type() { return TYPE; }
    public void handle(ServerPlayer player) {
        // A packet can change only the machine belonging to the sender's current, valid menu.
        if (!(player.containerMenu instanceof ParticleMenu menu) || menu.machine() == null || !menu.stillValid(player)
                || !menu.machine().getBlockPos().equals(position) || !player.mayBuild()
                || !player.level().mayInteract(player, position)) return;
        menu.machine().configure(settings);
    }
}
