package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.api.guardian.MusicStage;
import net.minecraft.world.entity.player.Player;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;

/**
 * Client-only services used by shared guardian code. The client setup installs the real implementation; dedicated
 * servers keep the no-op default, so shared classes never reference client classes.
 */
public interface GuardianClientHooks {
    GuardianClientHooks NONE = new GuardianClientHooks() {};

    /** The local player, or null on a server. */
    default Player localPlayer() { return null; }

    /** Plays the looping laser hum that follows the guardian until {@code stopped} reports true. */
    default void playBeamSound(DraconicGuardian guardian, DoubleSupplier pitch, BooleanSupplier stopped) {}

    /** Plays the charge warning hum in the listener's head, swelling with {@code progress} (0..1) until {@code stopped}. */
    default void playChargeSound(DraconicGuardian guardian, DoubleSupplier progress, BooleanSupplier stopped) {}

    /** True when the renderer draws the charge-up siphon column, replacing the fallback particles. */
    default boolean drawsChargeSiphon() { return false; }

    /** Switches the guardian soundtrack. */
    default void setMusic(MusicStage stage) {}

    /** Lays a line of laser glow particles from {@code start} to {@code end} (the siphon laser). */
    default void spawnBeamParticles(net.minecraft.world.phys.Vec3 start, net.minecraft.world.phys.Vec3 end, float power) {}

    /** One client tick of the island implosion's inward energy tracers. */
    default void spawnImplosionTracers(net.minecraft.world.entity.Entity vortex) {}

    /** Updates (or, when inactive, removes) the custom shielded boss bar for one boss event. */
    default void updateBossBar(GuardianBarPayload info) {}

    /** Shows the Devourer hand-off title. */
    default void showTitle(GuardianTitlePayload title) {}

    /** One chaos crystal debris particle; variants in {@link ChaosCrystalShatter}. */
    default void spawnCrystalDebris(net.minecraft.world.phys.Vec3 pos, net.minecraft.world.phys.Vec3 motion, int variant) {}

    static GuardianClientHooks get() { return Holder.hooks; }

    static void install(GuardianClientHooks hooks) { Holder.hooks = Objects.requireNonNull(hooks); }

    final class Holder {
        private static volatile GuardianClientHooks hooks = NONE;
        private Holder() {}
    }
}
