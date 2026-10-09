package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * The custom, letter spaced gradient title shown when the chaos crystal
 * shatters into the Devourer hand-off. Lang keys are sent so the client translates them; {@code arg} is the single
 * format argument (the guardian kill count). Empty keys mean no line.
 */
public record GuardianTitlePayload(String titleKey, String subtitleKey, int arg, int fadeIn, int hold, int fadeOut) implements CustomPacketPayload {
    public static final Type<GuardianTitlePayload> TYPE = new Type<>(DraconicNext.id("guardian_title"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GuardianTitlePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public GuardianTitlePayload decode(RegistryFriendlyByteBuf buffer) {
            return new GuardianTitlePayload(buffer.readUtf(256), buffer.readUtf(256), buffer.readVarInt(), Math.min(1200, buffer.readVarInt()),
                    Math.min(1200, buffer.readVarInt()), Math.min(1200, buffer.readVarInt()));
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buffer, GuardianTitlePayload payload) {
            buffer.writeUtf(payload.titleKey, 256);
            buffer.writeUtf(payload.subtitleKey, 256);
            buffer.writeVarInt(payload.arg);
            buffer.writeVarInt(payload.fadeIn);
            buffer.writeVarInt(payload.hold);
            buffer.writeVarInt(payload.fadeOut);
        }
    };

    @Override public Type<GuardianTitlePayload> type() { return TYPE; }
}
