package net.solarspire.draconicnext.common.reactor;

import net.solarspire.draconicnext.api.reactor.ReactorPhase;
import net.solarspire.draconicnext.api.reactor.ReactorState;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions.Plasma;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Reactor shader particles ({@code docs/next/visuals.md} section 10): the heat that colours them and the server-sent
 * embers of blocks burning inside the core. The fuse and detonation particles are client effects
 * ({@code ReactorParticleEffects}); fried stabilizers smoke from {@link ReactorComponentBlockEntity#clientTick}.
 */
public final class ReactorPlasma {
    private ReactorPlasma() {}

    /** Particle heat 0..1 for a reactor: blue below 5000 C, violet around 7500 C, orange-red from 10000 C or once lost. */
    public static float heat(ReactorState state) {
        if (state.phase() == ReactorPhase.BEYOND_HOPE) return 1F;
        return (float) Math.clamp((state.temperature() - 5000) / 5000, 0, 1);
    }

    /** A block caught inside the core sheds a few embers. */
    static void intrusionEmbers(ServerLevel level, BlockPos pos, float heat) {
        level.sendParticles(CustomParticleOptions.plasma(Plasma.EMBER, heat, 0, 0.8F), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                4, 0.35, 0.35, 0.35, 0.03);
    }
}
