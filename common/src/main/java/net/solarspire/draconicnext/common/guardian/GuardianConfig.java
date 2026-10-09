package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.api.guardian.GuardianSettings;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;

/**
 * Guardian settings stored flat inside the {@code tweaks} object. {@code chaosGuardianHealth}, the two crystal/creative
 * switches and {@code chaosGuardianLoading} keep their established key names; {@code guardianShield} and
 * {@code guardianPlayerScaling} are Draconic Next additions (docs/next/guardian.md).
 */
public record GuardianConfig(int chaosGuardianHealth, boolean disableGuardianCrystalRespawn, boolean guardianCanKillCreative, boolean chaosGuardianLoading,
        int guardianShield, float guardianPlayerScaling) {
    public GuardianConfig {
        if (chaosGuardianHealth < 1) throw new IllegalArgumentException("chaosGuardianHealth must be positive");
        if (guardianShield < 0) throw new IllegalArgumentException("guardianShield must not be negative");
        if (!(guardianPlayerScaling >= 0F) || guardianPlayerScaling > 4F) throw new IllegalArgumentException("guardianPlayerScaling must be within 0..4");
    }
    public static final GuardianConfig DEFAULTS = new GuardianConfig(GuardianSettings.DEFAULTS.health(), false, true, true,
            GuardianSettings.DEFAULTS.shield(), GuardianSettings.DEFAULTS.playerScaling());
    public static final MapCodec<GuardianConfig> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.intRange(1, 1_000_000_000).optionalFieldOf("chaosGuardianHealth").xmap(value -> value.orElse(DEFAULTS.chaosGuardianHealth), Optional::of).forGetter(GuardianConfig::chaosGuardianHealth),
            Codec.BOOL.optionalFieldOf("disableGuardianCrystalRespawn").xmap(value -> value.orElse(DEFAULTS.disableGuardianCrystalRespawn), Optional::of).forGetter(GuardianConfig::disableGuardianCrystalRespawn),
            Codec.BOOL.optionalFieldOf("guardianCanKillCreative").xmap(value -> value.orElse(DEFAULTS.guardianCanKillCreative), Optional::of).forGetter(GuardianConfig::guardianCanKillCreative),
            Codec.BOOL.optionalFieldOf("chaosGuardianLoading").xmap(value -> value.orElse(DEFAULTS.chaosGuardianLoading), Optional::of).forGetter(GuardianConfig::chaosGuardianLoading),
            Codec.intRange(0, 1_000_000_000).optionalFieldOf("guardianShield").xmap(value -> value.orElse(DEFAULTS.guardianShield), Optional::of).forGetter(GuardianConfig::guardianShield),
            Codec.floatRange(0F, 4F).optionalFieldOf("guardianPlayerScaling").xmap(value -> value.orElse(DEFAULTS.guardianPlayerScaling), Optional::of).forGetter(GuardianConfig::guardianPlayerScaling)
    ).apply(instance, GuardianConfig::new));
    public static final String[] COMMENTS = {
            "chaosGuardianHealth: the chaos guardian's health (only affects newly spawned guardians).",
            "disableGuardianCrystalRespawn: kept for older configs; guardian crystals never respawn during a fight.",
            "guardianCanKillCreative: kept for older configs; the guardian never targets creative or spectator players.",
            "chaosGuardianLoading: false disables the guardian fight's chunk loading (only active while players are within 224 blocks).",
            "guardianShield: the guardian's aegis (shield) for a one-player fight.",
            "guardianPlayerScaling: extra aegis per additional engaged player, as a fraction of guardianShield (0 disables scaling)."};

    /** The active settings; falls back to defaults before the configuration has been loaded. */
    public static GuardianConfig current() {
        try {
            return net.solarspire.draconicnext.common.DraconicNext.config().tweaks().guardian();
        } catch (RuntimeException notLoaded) {
            return DEFAULTS;
        }
    }

    public GuardianSettings settings() {
        GuardianSettings defaults = GuardianSettings.DEFAULTS;
        return new GuardianSettings(chaosGuardianHealth, guardianShield, defaults.crystalWard(), defaults.fractureWindow(),
                defaults.chaoticBypassCrystalShield(), guardianPlayerScaling);
    }
}
