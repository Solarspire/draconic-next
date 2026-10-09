package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;

/**
 * The charge warning: a beacon-like hum inside the listener's head (no position, no fall-off) that swells in volume and
 * pitch while the guardian charges a super attack, so the release never comes out of silence.
 */
final class GuardianChargeSound extends AbstractTickableSoundInstance {
    private final DraconicGuardian guardian;
    private final DoubleSupplier progress;
    private final BooleanSupplier stopped;

    GuardianChargeSound(DraconicGuardian guardian, DoubleSupplier progress, BooleanSupplier stopped) {
        super(SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, SoundInstance.createUnseededRandom());
        this.guardian = guardian;
        this.progress = progress;
        this.stopped = stopped;
        this.looping = true;
        this.delay = 0;
        this.relative = true;
        this.attenuation = SoundInstance.Attenuation.NONE;
        this.x = this.y = this.z = 0;
        update();
    }

    private void update() {
        double p = Math.clamp(progress.getAsDouble(), 0D, 1D);
        volume = (float) (0.2D + 1.1D * Math.pow(p, 1.5D));
        pitch = (float) (0.5D + 1.3D * p);
    }

    @Override
    public void tick() {
        if (guardian.isRemoved() || stopped.getAsBoolean()) {
            stop();
            return;
        }
        update();
    }
}
