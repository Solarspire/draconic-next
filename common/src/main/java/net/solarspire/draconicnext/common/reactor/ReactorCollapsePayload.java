package net.solarspire.draconicnext.common.reactor;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Clientbound: a reactor is in its stellar collapse (the last {@link #COLLAPSE_TICKS} ticks of its fuse) or has just
 * detonated (docs/next/explosion.md, "Stellar collapse"). It drives the sky, fog, lens and camera effects of every player
 * in the reactor's dimension within {@code reactorCollapseSkyRadius}, including players far outside the reactor's loaded
 * range. Clients keep a short-lived state per reactor that fades out when these updates stop.
 *
 * @param ticksLeft    fuse ticks left (0 once the core holds at zero)
 * @param coreDiameter the core sphere's diameter in blocks before it contracts
 * @param blastRadius  the large explosion radius; 0 for the small burst ({@code disableLargeReactorBoom}) or a zero scale
 * @param skyRadius    blocks from the core over which the sky effects fade out
 */
public record ReactorCollapsePayload(Identifier dimension, BlockPos pos, int ticksLeft, float coreDiameter, int blastRadius, int skyRadius,
        boolean detonated) implements CustomPacketPayload {
    public static final Type<ReactorCollapsePayload> TYPE = new Type<>(DraconicNext.id("reactor_collapse"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ReactorCollapsePayload> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> {
                buffer.writeIdentifier(value.dimension);
                buffer.writeBlockPos(value.pos);
                buffer.writeVarInt(Math.max(0, value.ticksLeft));
                buffer.writeFloat(value.coreDiameter);
                buffer.writeVarInt(Math.max(0, value.blastRadius));
                buffer.writeVarInt(Math.max(0, value.skyRadius));
                buffer.writeBoolean(value.detonated);
            },
            buffer -> new ReactorCollapsePayload(buffer.readIdentifier(), buffer.readBlockPos(), buffer.readVarInt(),
                    sane(buffer.readFloat(), 0, 64), buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean()));
    /** Fuse ticks the collapse lasts (twenty seconds). */
    public static final int COLLAPSE_TICKS = 400;
    /** The server starts announcing the collapse this many ticks early, so far clients are ready when it begins. */
    static final int LEAD_TICKS = 20;
    /** Ticks between announcements while the collapse runs. */
    static final int INTERVAL = 10;

    @Override public Type<ReactorCollapsePayload> type() { return TYPE; }

    private static float sane(float value, float min, float max) { return Float.isFinite(value) ? Math.clamp(value, min, max) : min; }

    /**
     * Sends the collapse state to every player in {@code level} within the configured sky radius of {@code pos}. Players in
     * other dimensions never receive it. A radius of 0 disables the broadcast (the reactor's own effects still show to
     * players who have it loaded).
     */
    static void broadcast(ServerLevel level, BlockPos pos, int ticksLeft, double coreDiameter, int blastRadius, boolean detonated) {
        int radius = DraconicNext.config().tweaks().reactorCollapseSkyRadius();
        if (radius <= 0) return;
        var payload = new ReactorCollapsePayload(level.dimension().identifier(), pos.immutable(), ticksLeft, (float) coreDiameter, blastRadius, radius, detonated);
        Vec3 centre = Vec3.atCenterOf(pos);
        double limit = (double) radius * radius;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(centre) <= limit) DraconicNext.platform().sendToPlayer(player, payload);
        }
    }
}
