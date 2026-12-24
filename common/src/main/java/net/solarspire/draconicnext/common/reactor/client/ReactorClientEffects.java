package net.solarspire.draconicnext.common.reactor.client;

import net.solarspire.draconicnext.api.reactor.ReactorPhase;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Client half of {@code ReactorEffectHandler}: keeps one looping core sound per reactor while its shield is up and plays
 * the explosion sound ten ticks into the detonation effect, as {@code ExplosionFX} did, starts the screen flash
 * ({@link ReactorFlash}) and the detonation particle burst when the detonation effect begins, and runs the fuse particles
 * ({@link ReactorParticleEffects}) and keeps the stellar collapse timeline ({@link ReactorCollapse}) exact while the core
 * is loaded.
 */
final class ReactorClientEffects {
    private static final Map<ReactorCoreBlockEntity, ReactorSoundInstance> SOUNDS = new WeakHashMap<>();
    /** Reactors whose detonation flash already started. */
    private static final Map<ReactorCoreBlockEntity, Boolean> FLASHED = new WeakHashMap<>();
    private ReactorClientEffects() {}

    /** The sound instances hold their cores, and so their level: drop the ones of a level the client has left. */
    static void forgetOldLevels() {
        var level = Minecraft.getInstance().level;
        SOUNDS.keySet().removeIf(core -> core.getLevel() != level);
        FLASHED.keySet().removeIf(core -> core.getLevel() != level);
    }

    static void tick(ReactorCoreBlockEntity core) {
        var minecraft = Minecraft.getInstance();
        var state = core.controller().snapshot();
        var sounds = minecraft.getSoundManager();
        boolean shieldActive = state.phase() != ReactorPhase.INVALID && state.phase() != ReactorPhase.COLD
                && (state.containment() > 0 || state.flux() > 0 || state.phase() == ReactorPhase.BEYOND_HOPE) && core.detonationAge() < 0;
        var sound = SOUNDS.get(core);
        if (shieldActive && (sound == null || sound.isStopped() || !sounds.isActive(sound))) {
            sound = new ReactorSoundInstance(core);
            SOUNDS.put(core, sound);
            sounds.play(sound);
        } else if (sound != null && !shieldActive) {
            sound.finish();
            SOUNDS.remove(core);
        }
        if (core.detonationAge() >= 0 && core.detonationAge() < 20 && FLASHED.put(core, Boolean.TRUE) == null) {
            ReactorFlash.trigger(core.getBlockPos());
            ReactorParticleEffects.detonation(core);
        }
        ReactorParticleEffects.tick(core);
        ReactorCollapse.local(core);
        if (core.detonationAge() == 10 && core.getLevel() != null) {
            var pos = core.getBlockPos();
            core.getLevel().playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, DraconicNext.content().reactor.explosionSound.get(),
                    SoundSource.BLOCKS, 100, 0.9F, false);
        }
    }
}
