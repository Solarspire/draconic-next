package net.solarspire.draconicnext.common.guardian;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/**
 * Plays a sound with its own volume to the players within an explicit
 * range. Vanilla {@code Level.playSound} ties the send range to the volume, which changes either the loudness or the
 * audible range of the guardian's loud sounds; this keeps both independent.
 */
public final class GuardianSounds {
    private GuardianSounds() {}

    public static void play(ServerLevel level, double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch, double range) {
        play(level, x, y, z, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), source, volume, pitch, range);
    }

    public static void play(ServerLevel level, double x, double y, double z, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, double range) {
        ClientboundSoundPacket packet = new ClientboundSoundPacket(sound, source, x, y, z, volume, pitch, level.getRandom().nextLong());
        double rangeSq = range * range;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(x, y, z) < rangeSq) player.connection.send(packet);
        }
    }

    /** A registered guardian sound by name ({@link GuardianContent#sound}). */
    public static void play(ServerLevel level, double x, double y, double z, String name, float volume, float pitch, double range) {
        play(level, x, y, z, GuardianContent.get().sound(name), SoundSource.HOSTILE, volume, pitch, range);
    }
}
