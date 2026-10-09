package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import java.util.UUID;

/**
 * Drives the custom guardian boss bar (docs/next/guardian.md section 1.10), keyed by the vanilla boss event's id.
 * {@code active} false drops the entry so the vanilla bar is drawn again; {@code glitch} draws the bar coming apart
 * (the Devourer hand-off).
 *
 * @param shield    aegis fraction.
 * @param wardFloor fraction of the aegis locked by living crystals.
 * @param status    {@link #NORMAL}, {@link #IMMUNE} or {@link #EXPOSED}.
 */
public record GuardianBarPayload(UUID barId, boolean active, float shield, float wardFloor, int crystals, int crystalsTotal, int status, float health,
        float maxHealth, float shieldPoints, float maxShieldPoints, boolean glitch) implements CustomPacketPayload {
    public static final int NORMAL = 0, IMMUNE = 1, EXPOSED = 2;
    public static final Type<GuardianBarPayload> TYPE = new Type<>(DraconicNext.id("guardian_bar"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GuardianBarPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public GuardianBarPayload decode(RegistryFriendlyByteBuf buffer) {
            return new GuardianBarPayload(UUIDUtil.STREAM_CODEC.decode(buffer), buffer.readBoolean(), buffer.readFloat(), buffer.readFloat(),
                    Math.min(255, buffer.readVarInt()), Math.min(255, buffer.readVarInt()), Math.min(2, buffer.readVarInt()), buffer.readFloat(),
                    buffer.readFloat(), buffer.readFloat(), buffer.readFloat(), buffer.readBoolean());
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buffer, GuardianBarPayload payload) {
            UUIDUtil.STREAM_CODEC.encode(buffer, payload.barId);
            buffer.writeBoolean(payload.active);
            buffer.writeFloat(payload.shield);
            buffer.writeFloat(payload.wardFloor);
            buffer.writeVarInt(payload.crystals);
            buffer.writeVarInt(payload.crystalsTotal);
            buffer.writeVarInt(payload.status);
            buffer.writeFloat(payload.health);
            buffer.writeFloat(payload.maxHealth);
            buffer.writeFloat(payload.shieldPoints);
            buffer.writeFloat(payload.maxShieldPoints);
            buffer.writeBoolean(payload.glitch);
        }
    };

    public static GuardianBarPayload inactive(UUID barId) { return new GuardianBarPayload(barId, false, 0, 0, 0, 0, NORMAL, 0, 0, 0, 0, false); }

    /** The Devourer hand-off bar: same renderer, glitch mode on. */
    public static GuardianBarPayload glitched(UUID barId) { return new GuardianBarPayload(barId, true, 0, 0, 0, 0, NORMAL, 0, 0, 0, 0, true); }

    public boolean immune() { return status == IMMUNE; }

    public boolean exposed() { return status == EXPOSED; }

    @Override public Type<GuardianBarPayload> type() { return TYPE; }
}
