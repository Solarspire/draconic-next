package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.api.guardian.MusicStage;
import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * Guardian soundtrack player (docs/next/guardian.md section 1.7). The server pushes a {@link MusicStage}; stage changes
 * crossfade (the old track fades out while the new one fades in) and a track that runs out restarts. The death cue
 * follows the original mod: the fight music cuts dead, a second and a half of silence, then the death track, which
 * fades out over eight seconds once the fight ends. Vanilla music is held off while any guardian track plays.
 */
final class GuardianMusic {
    private static final int CROSSFADE_TICKS = 20;
    private static final int DEATH_FADE_TICKS = 160;
    /** Silence between the fight music cutting out and the death track starting. */
    private static final int DEATH_CUE_DELAY = 30;
    private static final int CHANNEL_START_GRACE_TICKS = 20;
    private static final int PLAYBACK_END_GRACE_TICKS = 40;
    /** Lets vanilla music resume promptly once the fight music ends. */
    private static final Field NEXT_SONG_DELAY = findNextSongDelay();

    private static MusicStage stage = MusicStage.NONE;
    private static Track playing;
    private static final List<Track> fading = new ArrayList<>();
    private static float externalVolume = 1F;
    private static int startDelay;

    private GuardianMusic() {}

    /** Death-sequence muffle applied on top of the fades. */
    static void setExternalVolume(float volume) { externalVolume = Math.max(0F, Math.min(1F, volume)); }

    /** Client thread. */
    static void setStage(MusicStage newStage) {
        if (newStage == stage) return;
        MusicStage previous = stage;
        stage = newStage;
        startDelay = 0;
        if (newStage.dying()) {
            // Hard cut into a beat of silence before the death track.
            if (playing != null) stop(playing);
            playing = null;
            for (Track track : fading) stop(track);
            fading.clear();
            startDelay = DEATH_CUE_DELAY;
            return;
        }
        if (playing != null) {
            playing.fadeOut(newStage == MusicStage.NONE && previous.dying() ? DEATH_FADE_TICKS : CROSSFADE_TICKS);
            fading.add(playing);
            playing = null;
        }
        if (newStage == MusicStage.NONE) releaseVanillaMusic(previous.dying() ? DEATH_FADE_TICKS : 100);
    }

    private static void clear() {
        stage = MusicStage.NONE;
        externalVolume = 1F;
        startDelay = 0;
        if (playing != null) stop(playing);
        playing = null;
        for (Track track : fading) stop(track);
        fading.clear();
    }

    private static void stop(Track track) {
        track.finish();
        Minecraft.getInstance().getSoundManager().stop(track);
    }

    private static void releaseVanillaMusic(int delay) {
        if (NEXT_SONG_DELAY == null) return;
        try {
            NEXT_SONG_DELAY.setInt(Minecraft.getInstance().getMusicManager(), delay);
        } catch (IllegalAccessException | RuntimeException ignored) {
        }
    }

    private static Field findNextSongDelay() {
        try {
            Field field = net.minecraft.client.sounds.MusicManager.class.getDeclaredField("nextSongDelay");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException e) {
            LogUtils.getLogger().warn("Could not access MusicManager.nextSongDelay; vanilla music resumes on its own schedule after guardian fights", e);
            return null;
        }
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            if (stage != MusicStage.NONE || playing != null || !fading.isEmpty()) {
                clear();
                releaseVanillaMusic(100);
            }
            return;
        }
        fading.removeIf(track -> {
            if (track.faded()) {
                stop(track);
                return true;
            }
            return false;
        });
        if (stage == MusicStage.NONE && fading.isEmpty()) return;
        // Keep vanilla music from starting over the fight.
        mc.getMusicManager().stopPlaying();
        if (stage == MusicStage.NONE) return;
        if (startDelay > 0) {
            startDelay--;
            return;
        }
        if (playing != null) {
            boolean channelEnded = playing.age > CHANNEL_START_GRACE_TICKS && !mc.getSoundManager().isActive(playing);
            boolean durationElapsed = playing.age > stage.durationTicks() + PLAYBACK_END_GRACE_TICKS;
            if (durationElapsed) {
                stop(playing);
                playing = null;
            } else if (channelEnded) {
                playing = null;
            }
        }
        if (playing == null && stage.track() != null) {
            SoundEvent event = BuiltInRegistries.SOUND_EVENT.getValue(DraconicNext.id("guardian_" + stage.track()));
            if (event != null) {
                playing = new Track(event, fading.isEmpty() ? 1 : CROSSFADE_TICKS);
                mc.getSoundManager().play(playing);
            }
        }
    }

    /** Non-positional streamed track with fade in/out and explicit end detection. */
    private static final class Track extends AbstractTickableSoundInstance {
        private int age;
        private final int fadeIn;
        private int fadeOut = -1;
        private int fadeOutLength = 1;

        private Track(SoundEvent event, int fadeIn) {
            super(event, SoundSource.MUSIC, SoundInstance.createUnseededRandom());
            this.fadeIn = Math.max(1, fadeIn);
            this.looping = false;
            this.delay = 0;
            this.volume = 0.01F;
            this.pitch = 1F;
            this.relative = true;
            this.attenuation = SoundInstance.Attenuation.NONE;
        }

        void fadeOut(int ticks) {
            fadeOutLength = Math.max(1, ticks);
            fadeOut = fadeOutLength;
        }

        boolean faded() { return fadeOut == 0 || isStopped(); }

        void finish() { stop(); }

        @Override
        public void tick() {
            age++;
            float in = Math.min(1F, age / (float) fadeIn);
            float out = 1F;
            if (fadeOut > 0) {
                fadeOut--;
                out = fadeOut / (float) fadeOutLength;
            } else if (fadeOut == 0) {
                out = 0F;
            }
            volume = Math.max(0.0001F, in * out * externalVolume);
            if (Minecraft.getInstance().player == null) stop();
        }
    }
}
