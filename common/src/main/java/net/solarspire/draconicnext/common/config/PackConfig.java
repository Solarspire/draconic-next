package net.solarspire.draconicnext.common.config;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;

/** Pack balance settings carried over from the original mod, stored flat inside the {@code tweaks} object. */
public record PackConfig(boolean hardMode, boolean clearDataRecipes, boolean injectorSingleItemDefault,
        List<Long> coreCapacity, long wyvernFluxCapBaseCap, long draconicFluxCapBaseCap) {
    private static final int CORE_TIERS = 8;
    /** Smallest core capacity that still moves energy: a core's rate per tick is a 200th of its capacity. */
    private static final long MIN_CAPACITY = 1000;
    public PackConfig {
        coreCapacity = List.copyOf(coreCapacity);
        if (coreCapacity.size() != CORE_TIERS) throw new IllegalArgumentException("coreCapacity requires " + CORE_TIERS + " entries");
        for (long value : coreCapacity) if (value < MIN_CAPACITY) throw new IllegalArgumentException("coreCapacity entries must be at least " + MIN_CAPACITY);
        if (wyvernFluxCapBaseCap < 1 || draconicFluxCapBaseCap < 1) throw new IllegalArgumentException("Capacitor capacities must be positive");
    }
    public static final PackConfig DEFAULTS = new PackConfig(false, false, false,
            List.of(30_000_000L, 240_000_000L, 1_800_000_000L, 12_000_000_000L, 90_000_000_000L, 640_000_000_000L, 4_800_000_000_000L, Long.MAX_VALUE),
            40_000_000L, 200_000_000L);
    /** Base capacity of a capacitor tier (0 wyvern, 1 draconic). */
    public long capacitorCapacity(int tier) { return tier == 0 ? wyvernFluxCapBaseCap : draconicFluxCapBaseCap; }
    public long[] coreCapacities() { return coreCapacity.stream().mapToLong(Long::longValue).toArray(); }

    public static final MapCodec<PackConfig> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("hardMode").xmap(value -> value.orElse(DEFAULTS.hardMode), Optional::of).forGetter(PackConfig::hardMode),
            Codec.BOOL.optionalFieldOf("clearDataRecipes").xmap(value -> value.orElse(DEFAULTS.clearDataRecipes), Optional::of).forGetter(PackConfig::clearDataRecipes),
            Codec.BOOL.optionalFieldOf("injectorSingleItemDefault").xmap(value -> value.orElse(DEFAULTS.injectorSingleItemDefault), Optional::of).forGetter(PackConfig::injectorSingleItemDefault),
            Codec.LONG.listOf().optionalFieldOf("coreCapacity").xmap(value -> value.orElse(DEFAULTS.coreCapacity), Optional::of).forGetter(PackConfig::coreCapacity),
            Codec.LONG.optionalFieldOf("wyvernFluxCapBaseCap").xmap(value -> value.orElse(DEFAULTS.wyvernFluxCapBaseCap), Optional::of).forGetter(PackConfig::wyvernFluxCapBaseCap),
            Codec.LONG.optionalFieldOf("draconicFluxCapBaseCap").xmap(value -> value.orElse(DEFAULTS.draconicFluxCapBaseCap), Optional::of).forGetter(PackConfig::draconicFluxCapBaseCap)
    ).apply(instance, PackConfig::new));
    public static final String[] COMMENTS = {
            "hardMode: true uses the original mod's harder recipes and tier 8 energy core shell. Use the same value on server and clients, and restart after a change.",
            "clearDataRecipes: true adds recipes that turn an energy crystal, fusion injector, grinder, generator or energy infuser into a fresh one, wiping what it stores.",
            "injectorSingleItemDefault: newly placed fusion injectors start in single item mode.",
            "coreCapacity: energy core capacity for tiers 1 to 8 (8 entries, at least 1000 each). A core above a lowered capacity loses the excess. Use the same values on server and clients.",
            "wyvernFluxCapBaseCap / draconicFluxCapBaseCap: capacitor capacity before upgrades. Use the same values on server and clients."};
}
