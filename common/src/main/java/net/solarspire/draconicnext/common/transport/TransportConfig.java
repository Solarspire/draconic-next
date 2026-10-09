package net.solarspire.draconicnext.common.transport;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** Transport settings stored flat inside the {@code tweaks} object (docs/next/transport.md section 8). */
public record TransportConfig(int dislocatorChargePerPearl, boolean magnetsUseEnergy) {
    public TransportConfig {
        if (dislocatorChargePerPearl < 1 || dislocatorChargePerPearl > 512) throw new IllegalArgumentException("dislocatorChargePerPearl must be 1-512");
    }
    public static final TransportConfig DEFAULTS = new TransportConfig(4, true);
    public static final MapCodec<TransportConfig> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.intRange(1, 512).optionalFieldOf("dislocatorChargePerPearl").xmap(value -> value.orElse(DEFAULTS.dislocatorChargePerPearl), java.util.Optional::of).forGetter(TransportConfig::dislocatorChargePerPearl),
            Codec.BOOL.optionalFieldOf("magnetsUseEnergy").xmap(value -> value.orElse(DEFAULTS.magnetsUseEnergy), java.util.Optional::of).forGetter(TransportConfig::magnetsUseEnergy)
    ).apply(instance, TransportConfig::new));
    public static final String[] COMMENTS = {
            "dislocatorChargePerPearl: Advanced Dislocator fuel points added per ender pearl (1 to 512; the tank holds 512).",
            "magnetsUseEnergy: magnets spend energy for every item they pull (true/false)."};
}
