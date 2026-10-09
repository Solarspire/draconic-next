package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.solarspire.draconicnext.common.guardian.GuardianContent;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;

/** Looping laser hum that follows the guardian while its siphon laser fires. */
final class GuardianBeamSound extends AbstractTickableSoundInstance {
    private final DraconicGuardian guardian;
    private final DoubleSupplier pitchSupplier;
    private final BooleanSupplier stopped;

    GuardianBeamSound(DraconicGuardian guardian, DoubleSupplier pitch, BooleanSupplier stopped) {
        super(GuardianContent.get().sound("guardian_beam"), SoundSource.HOSTILE, SoundInstance.createUnseededRandom());
        this.guardian = guardian;
        this.pitchSupplier = pitch;
        this.stopped = stopped;
        this.looping = true;
        this.delay = 0;
        this.volume = 8F;
        this.pitch = (float) pitch.getAsDouble();
        this.x = guardian.getX();
        this.y = guardian.getY();
        this.z = guardian.getZ();
    }

    @Override
    public void tick() {
        if (guardian.isRemoved() || stopped.getAsBoolean()) {
            stop();
            return;
        }
        x = guardian.getX();
        y = guardian.getY();
        z = guardian.getZ();
        pitch = (float) Math.min(2.0D, pitchSupplier.getAsDouble());
    }
}
