package net.solarspire.draconicnext.common.transport;

import net.solarspire.draconicnext.api.transport.BoundLinkKey;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import java.util.UUID;

/**
 * Bound dislocator target. {@code side} 0/1 marks half "a"/"b" of a point-to-point pair sharing {@code key}; side -1
 * binds to the player whose UUID is {@code key}.
 */
public record BoundLink(UUID key, int side, String playerName) {
    public static final int PLAYER = -1;
    public BoundLink {
        java.util.Objects.requireNonNull(key);
        if (side < PLAYER || side > 1) throw new IllegalArgumentException("Invalid bound dislocator side");
        if (playerName == null || playerName.length() > 64) throw new IllegalArgumentException("Invalid bound player name");
    }
    public static BoundLink player(UUID player, String name) { return new BoundLink(player, PLAYER, name); }
    public boolean isPlayer() { return side == PLAYER; }
    /** Pair identity; only valid for point-to-point halves. */
    public BoundLinkKey pair() { return new BoundLinkKey(key, side); }
    public String linkId() { return isPlayer() ? key.toString() : pair().id(); }
    public String partnerId() { return pair().partner().id(); }

    public static final Codec<BoundLink> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("key").forGetter(BoundLink::key),
            Codec.intRange(PLAYER, 1).fieldOf("side").forGetter(BoundLink::side),
            Codec.string(0, 64).optionalFieldOf("player_name", "").forGetter(BoundLink::playerName)
    ).apply(instance, BoundLink::new));
    public static final StreamCodec<io.netty.buffer.ByteBuf, BoundLink> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, BoundLink::key, ByteBufCodecs.VAR_INT, BoundLink::side, ByteBufCodecs.stringUtf8(256), BoundLink::playerName, BoundLink::new);
}
