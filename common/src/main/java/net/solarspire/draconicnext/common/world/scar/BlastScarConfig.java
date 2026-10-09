package net.solarspire.draconicnext.common.world.scar;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;

/**
 * Reactor blast scar settings (docs/next/explosion.md, section 8), stored flat inside the {@code world} object.
 * Durations are multipliers of the base timeline: fire for 2 Minecraft days, scar for 10 Minecraft days.
 */
public record BlastScarConfig(boolean blastScarEnabled, double blastScarDurationMultiplier, double blastScarFireMultiplier) {
    public BlastScarConfig {
        for (double value : new double[]{blastScarDurationMultiplier, blastScarFireMultiplier}) {
            if (!Double.isFinite(value) || value < 0 || value > 10) throw new IllegalArgumentException("Blast scar multipliers must be within 0..10");
        }
    }
    public static final BlastScarConfig DEFAULTS = new BlastScarConfig(true, 1, 1);
    public static final MapCodec<BlastScarConfig> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("blastScarEnabled").xmap(value -> value.orElse(DEFAULTS.blastScarEnabled), Optional::of).forGetter(BlastScarConfig::blastScarEnabled),
            Codec.doubleRange(0, 10).optionalFieldOf("blastScarDurationMultiplier").xmap(value -> value.orElse(DEFAULTS.blastScarDurationMultiplier), Optional::of).forGetter(BlastScarConfig::blastScarDurationMultiplier),
            Codec.doubleRange(0, 10).optionalFieldOf("blastScarFireMultiplier").xmap(value -> value.orElse(DEFAULTS.blastScarFireMultiplier), Optional::of).forGetter(BlastScarConfig::blastScarFireMultiplier)
    ).apply(instance, BlastScarConfig::new));
    public static final String[] COMMENTS = {
            "blastScarEnabled: a large reactor explosion turns the area around its crater into the Plasma Scar biome (dark sky, haze, drifting plasma embers, basalt delta ambience) that reverts to the original biomes later. false stops new scars and their fire; existing scars still revert on schedule.",
            "blastScarDurationMultiplier: how long a scar lasts before its biomes revert, as a multiple of 10 Minecraft days (240000 ticks; 0 to 10, 0 disables new scars).",
            "blastScarFireMultiplier: how long living entities inside a fresh scar keep catching fire, as a multiple of 2 Minecraft days (48000 ticks; 0 to 10, 0 disables the fire; never longer than the scar)."};

    /** Fire phase length in game ticks. */
    public long fireTicks() { return Math.min(totalTicks(), Math.round(BlastScar.BASE_FIRE_TICKS * blastScarFireMultiplier)); }
    /** Scar lifetime in game ticks. */
    public long totalTicks() { return Math.round(BlastScar.BASE_TOTAL_TICKS * blastScarDurationMultiplier); }

    /** The active settings; defaults before the configuration has been loaded. */
    public static BlastScarConfig current() {
        try {
            return net.solarspire.draconicnext.common.DraconicNext.config().world().blastScar();
        } catch (RuntimeException notLoaded) {
            return DEFAULTS;
        }
    }
}
