package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.api.guardian.MusicStage;
import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Tells one client which guardian soundtrack stage should be playing. */
public record GuardianMusicPayload(MusicStage stage) implements CustomPacketPayload {
    public static final Type<GuardianMusicPayload> TYPE = new Type<>(DraconicNext.id("guardian_music"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GuardianMusicPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override public GuardianMusicPayload decode(RegistryFriendlyByteBuf buffer) { return new GuardianMusicPayload(MusicStage.byId(buffer.readByte())); }
        @Override public void encode(RegistryFriendlyByteBuf buffer, GuardianMusicPayload payload) { buffer.writeByte(payload.stage.ordinal()); }
    };
    @Override public Type<GuardianMusicPayload> type() { return TYPE; }
}
