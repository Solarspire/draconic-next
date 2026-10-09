package net.solarspire.draconicnext.common.reactor.client;

import net.solarspire.draconicnext.api.reactor.ReactorPhase;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/** Looping core hum, pitched by reaction level and containment stress; loud once containment has failed. */
final class ReactorSoundInstance extends AbstractTickableSoundInstance {
    private final ReactorCoreBlockEntity core;
    private final boolean critical;
    private float targetPitch = 1;
    ReactorSoundInstance(ReactorCoreBlockEntity core) {
        super(DraconicNext.content().reactor.coreSound.get(), SoundSource.BLOCKS, RandomSource.create());
        this.core = core;
        this.critical = core.controller().snapshot().phase() == ReactorPhase.BEYOND_HOPE;
        x = core.getBlockPos().getX() + 0.5; y = core.getBlockPos().getY() + 0.5; z = core.getBlockPos().getZ() + 0.5;
        looping = true;
        delay = 0;
        // Volume above 1 only widens the audible range: the critical hum carries further, not louder.
        volume = critical ? 3 : 1;
        pitch = 1;
    }
    boolean critical() { return critical; }
    void finish() { stop(); }
    @Override public void tick() {
        if (core.isRemoved() || core.getLevel() == null || !core.getLevel().isLoaded(core.getBlockPos())) { stop(); return; }
        var state = core.controller().snapshot();
        pitch += (targetPitch - pitch) * 0.05F;
        switch (state.phase()) {
            case WARMING_UP, STOPPING, COOLING -> targetPitch = 0.5F + core.shieldAnimationState / 2F;
            case RUNNING -> {
                // Pitch climbs with the reaction and with containment stress; an unstable field makes it wobble.
                targetPitch = 0.8F + (float) (0.4 * Math.min(1.5, state.flux()) / 1.5 + 0.4 * state.stress());
                if (state.stress() >= 0.3 && core.getLevel().getRandom().nextInt(8) == 0) targetPitch += (core.getLevel().getRandom().nextFloat() - 0.5F) * 0.3F;
            }
            case BEYOND_HOPE -> {
                // The quiet hum is replaced by the loud critical one.
                if (!critical) stop();
                if (core.getLevel().getRandom().nextInt(10) == 0) targetPitch = 1 + core.getLevel().getRandom().nextFloat() / 2F;
            }
            default -> { }
        }
    }
}
