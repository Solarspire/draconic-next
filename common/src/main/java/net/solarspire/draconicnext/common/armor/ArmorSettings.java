package net.solarspire.draconicnext.common.armor;

import net.solarspire.draconicnext.api.armor.ArmorRules;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;

/**
 * Armor and bow settings under the {@code armor} section of the DE configuration (docs/next/gear.md section 7). Missing
 * keys use the defaults; unknown keys (including older ones) are ignored.
 */
public record ArmorSettings(boolean enableFlight, int flightSpeedLimit, double flightSpeedModifier, boolean bowBlockDamage,
        boolean disableShieldHitEffect, boolean disableShieldHitSound, boolean disableArmorFOVCorrection, boolean disable3DModels,
        long lastStandEnergy, int lastStandCooldown, Tier wyvern, Tier draconic, Bow bow) {
    /**
     * Per-tier energy and shield balance: energy per piece, the full set's base shield points, the entropy recovery rating
     * of a piece without upgrades and the energy per recharged shield point.
     */
    public record Tier(long capacity, long receive, double shieldBase, double shieldRecovery, long shieldPointCost) {
        public Tier {
            if (capacity < 0 || receive < 0 || !(shieldBase >= 0) || !(shieldRecovery >= 0) || shieldPointCost < 0)
                throw new IllegalArgumentException("Armor tier stats must be non-negative");
        }
        static MapCodec<Tier> codec(String prefix, Tier defaults) {
            return RecordCodecBuilder.mapCodec(instance -> instance.group(
                    field(Codec.LONG.validate(ArmorSettings::nonNegative), prefix + "BaseCapacity", defaults.capacity).forGetter(Tier::capacity),
                    field(Codec.LONG.validate(ArmorSettings::nonNegative), prefix + "MaxReceive", defaults.receive).forGetter(Tier::receive),
                    field(Codec.doubleRange(0, 1_000_000), prefix + "BaseShieldCapacity", defaults.shieldBase).forGetter(Tier::shieldBase),
                    field(Codec.doubleRange(0, 10_000), prefix + "ShieldRecovery", defaults.shieldRecovery).forGetter(Tier::shieldRecovery),
                    field(Codec.LONG.validate(ArmorSettings::nonNegative), prefix + "ShieldRechargeCost", defaults.shieldPointCost).forGetter(Tier::shieldPointCost)
            ).apply(instance, Tier::new));
        }
    }
    public record Bow(double baseDamage, double damagePerTier, double damagePerLevel, double maxExplosionPower, int wyvernMaxZoom, int draconicMaxZoom) {
        static final Bow DEFAULTS = new Bow(2, 1, 2, 4, 300, 600);
        static final Codec<Bow> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                field(Codec.doubleRange(0, 10_000), "arrowDamage", DEFAULTS.baseDamage).forGetter(Bow::baseDamage),
                field(Codec.doubleRange(0, 10_000), "arrowDamagePerTier", DEFAULTS.damagePerTier).forGetter(Bow::damagePerTier),
                field(Codec.doubleRange(0, 10_000), "arrowDamagePerLevel", DEFAULTS.damagePerLevel).forGetter(Bow::damagePerLevel),
                field(Codec.doubleRange(0, 10), "explosionPowerLimit", DEFAULTS.maxExplosionPower).forGetter(Bow::maxExplosionPower),
                field(Codec.intRange(0, 1000), "wyvernMagnification", DEFAULTS.wyvernMaxZoom).forGetter(Bow::wyvernMaxZoom),
                field(Codec.intRange(0, 1000), "draconicMagnification", DEFAULTS.draconicMaxZoom).forGetter(Bow::draconicMaxZoom)
        ).apply(instance, Bow::new));
        public ArmorRules.BowStats stats() { return new ArmorRules.BowStats(baseDamage, damagePerTier, damagePerLevel); }
        public int maxZoom(int tier) { return tier >= 1 ? draconicMaxZoom : wyvernMaxZoom; }
    }
    public ArmorSettings {
        if (!Double.isFinite(flightSpeedModifier) || flightSpeedModifier < 0 || lastStandEnergy < 0 || lastStandCooldown < 0
                || flightSpeedLimit < -1) throw new IllegalArgumentException("Invalid armor settings");
    }
    public Tier tier(int tier) { return tier >= 1 ? draconic : wyvern; }

    /** The 1.12.2 Draconic Evolution armor numbers. */
    public static final ArmorSettings DEFAULTS = new ArmorSettings(true, -1, 1, true, false, false, false, false, 10_000_000L, 0,
            new Tier(4_000_000L, 512_000L, 256, 2, 1000), new Tier(16_000_000L, 1_000_000L, 512, 4, 1000), Bow.DEFAULTS);
    public static final Codec<ArmorSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            field(Codec.BOOL, "enableFlight", DEFAULTS.enableFlight).forGetter(ArmorSettings::enableFlight),
            field(Codec.intRange(-1, 1000), "flightSpeedLimit", DEFAULTS.flightSpeedLimit).forGetter(ArmorSettings::flightSpeedLimit),
            field(Codec.doubleRange(0, 100), "flightSpeedModifier", DEFAULTS.flightSpeedModifier).forGetter(ArmorSettings::flightSpeedModifier),
            field(Codec.BOOL, "bowBlockDamage", DEFAULTS.bowBlockDamage).forGetter(ArmorSettings::bowBlockDamage),
            field(Codec.BOOL, "disableShieldHitEffect", DEFAULTS.disableShieldHitEffect).forGetter(ArmorSettings::disableShieldHitEffect),
            field(Codec.BOOL, "disableShieldHitSound", DEFAULTS.disableShieldHitSound).forGetter(ArmorSettings::disableShieldHitSound),
            field(Codec.BOOL, "disableArmorFOVCorrection", DEFAULTS.disableArmorFOVCorrection).forGetter(ArmorSettings::disableArmorFOVCorrection),
            field(Codec.BOOL, "disable3DModels", DEFAULTS.disable3DModels).forGetter(ArmorSettings::disable3DModels),
            field(Codec.LONG.validate(ArmorSettings::nonNegative), "lastStandEnergy", DEFAULTS.lastStandEnergy).forGetter(ArmorSettings::lastStandEnergy),
            field(Codec.intRange(0, 1_728_000), "lastStandCooldown", DEFAULTS.lastStandCooldown).forGetter(ArmorSettings::lastStandCooldown),
            Tier.codec("wyvern", DEFAULTS.wyvern).forGetter(ArmorSettings::wyvern),
            Tier.codec("draconic", DEFAULTS.draconic).forGetter(ArmorSettings::draconic),
            field(Bow.CODEC, "bow", Bow.DEFAULTS).forGetter(ArmorSettings::bow)
    ).apply(instance, ArmorSettings::new));
    public static final String[] COMMENTS = {
            "enableFlight: set to false to disable the draconic chestplate's flight.",
            "flightSpeedLimit: highest flight speed setting in percent a player may choose (-1 = default 600, at most 1200).",
            "flightSpeedModifier: multiplies the armor flight speed.",
            "bowBlockDamage: set to false to stop explosive bow arrows from breaking blocks.",
            "disableShieldHitEffect / disableShieldHitSound / disableArmorFOVCorrection / disable3DModels: client-only visual and audio options.",
            "lastStandEnergy / lastStandCooldown: energy a set with a draconic piece spends to survive a lethal hit at one health, and the ticks before it can do so again (0 = every time).",
            "<tier>BaseCapacity / MaxReceive: energy per armor piece. <tier>BaseShieldCapacity: shield points of a full set without upgrades. <tier>ShieldRecovery: entropy recovered per 5 seconds, in percent, per piece without upgrades. <tier>ShieldRechargeCost: energy per recharged shield point.",
            "bow: arrowDamage / arrowDamagePerTier / arrowDamagePerLevel (arrow damage slider maximum), explosionPowerLimit, wyvernMagnification / draconicMagnification (magnification slider maximum, percent)."};

    private static <T> MapCodec<T> field(Codec<T> codec, String name, T fallback) {
        return codec.optionalFieldOf(name).xmap(value -> value.orElse(fallback), Optional::of);
    }
    private static DataResult<Long> nonNegative(long value) {
        return value >= 0 ? DataResult.success(value) : DataResult.error(() -> "Value must not be negative");
    }
    /** The active snapshot. */
    public static ArmorSettings get() { return net.solarspire.draconicnext.common.DraconicNext.config().armor(); }
}
