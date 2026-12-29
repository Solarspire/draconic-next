package net.solarspire.draconicnext.common.config;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import java.util.List;
import java.util.Optional;

/** Where and when draconium ore generates, stored flat inside the {@code world} object. */
public record OreGenConfig(boolean enableRetroGen, List<String> oreGenDimensionBlacklist) {
    public OreGenConfig {
        oreGenDimensionBlacklist = List.copyOf(oreGenDimensionBlacklist);
        for (String id : oreGenDimensionBlacklist) if (Identifier.tryParse(id) == null) throw new IllegalArgumentException("Invalid oreGenDimensionBlacklist dimension id: " + id);
    }
    public static final OreGenConfig DEFAULTS = new OreGenConfig(false, List.of());
    public boolean allows(Identifier dimension) {
        return oreGenDimensionBlacklist.stream().noneMatch(id -> dimension.equals(Identifier.tryParse(id)));
    }
    public static final MapCodec<OreGenConfig> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("enableRetroGen").xmap(value -> value.orElse(DEFAULTS.enableRetroGen), Optional::of).forGetter(OreGenConfig::enableRetroGen),
            Codec.STRING.listOf().optionalFieldOf("oreGenDimensionBlacklist").xmap(value -> value.orElse(DEFAULTS.oreGenDimensionBlacklist), Optional::of).forGetter(OreGenConfig::oreGenDimensionBlacklist)
    ).apply(instance, OreGenConfig::new));
    public static final String[] COMMENTS = {
            "enableRetroGen: true adds draconium ore to chunks that were generated before Draconic Next was installed, once per chunk, when they load. Chunks that already hold draconium ore are left alone. Off by default: chunks mined clean of draconium with an older build of this mod would get ore again.",
            "oreGenDimensionBlacklist: dimension ids (e.g. somemod:moon) in which no draconium ore generates."};
}
