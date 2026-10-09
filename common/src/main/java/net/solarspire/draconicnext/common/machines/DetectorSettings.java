package net.solarspire.draconicnext.common.machines;

import net.solarspire.draconicnext.api.machines.MachineRules.DetectorConfig;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import java.util.List;

/**
 * Entity detector configuration persisted on the block and its item: scan settings plus the entity filter (type toggles
 * for every detector, the "other" type and a named entity/player list on the advanced detector). Missing or unknown scan
 * keys fall back to defaults and are clamped per tier by the rules.
 */
public record DetectorSettings(DetectorConfig config, boolean hostile, boolean passive, boolean players, boolean other,
        boolean whitelist, List<String> names) {
    public static final int MAX_NAMES = 32;
    public static final int MAX_NAME_LENGTH = 64;
    public static final DetectorSettings DEFAULT = new DetectorSettings(DetectorConfig.DEFAULT, true, true, true, false, false, List.of());
    private static final Codec<DetectorConfig> CONFIG_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("scan_interval", DetectorConfig.DEFAULT.scanInterval()).forGetter(DetectorConfig::scanInterval),
            Codec.INT.optionalFieldOf("range", DetectorConfig.DEFAULT.range()).forGetter(DetectorConfig::range),
            Codec.INT.optionalFieldOf("threshold", DetectorConfig.DEFAULT.threshold()).forGetter(DetectorConfig::threshold),
            Codec.INT.optionalFieldOf("full_at", DetectorConfig.DEFAULT.fullAt()).forGetter(DetectorConfig::fullAt),
            Codec.BOOL.optionalFieldOf("pulse_mode", DetectorConfig.DEFAULT.pulseMode()).forGetter(DetectorConfig::pulseMode)).apply(instance, DetectorConfig::new));
    public static final Codec<DetectorSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            CONFIG_CODEC.optionalFieldOf("config", DetectorConfig.DEFAULT).forGetter(DetectorSettings::config),
            Codec.BOOL.optionalFieldOf("hostile", true).forGetter(DetectorSettings::hostile),
            Codec.BOOL.optionalFieldOf("passive", true).forGetter(DetectorSettings::passive),
            Codec.BOOL.optionalFieldOf("players", true).forGetter(DetectorSettings::players),
            Codec.BOOL.optionalFieldOf("other", false).forGetter(DetectorSettings::other),
            Codec.BOOL.optionalFieldOf("whitelist", false).forGetter(DetectorSettings::whitelist),
            Codec.string(0, MAX_NAME_LENGTH).listOf(0, MAX_NAMES).optionalFieldOf("names", List.of()).forGetter(DetectorSettings::names)
    ).apply(instance, DetectorSettings::new));
    private static final StreamCodec<ByteBuf, DetectorConfig> CONFIG_STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DetectorConfig::scanInterval, ByteBufCodecs.VAR_INT, DetectorConfig::range,
            ByteBufCodecs.VAR_INT, DetectorConfig::threshold, ByteBufCodecs.VAR_INT, DetectorConfig::fullAt,
            ByteBufCodecs.BOOL, DetectorConfig::pulseMode, DetectorConfig::new);
    public static final StreamCodec<ByteBuf, DetectorSettings> STREAM_CODEC = StreamCodec.composite(
            CONFIG_STREAM_CODEC, DetectorSettings::config, ByteBufCodecs.BOOL, DetectorSettings::hostile,
            ByteBufCodecs.BOOL, DetectorSettings::passive, ByteBufCodecs.BOOL, DetectorSettings::players,
            ByteBufCodecs.BOOL, DetectorSettings::other, ByteBufCodecs.BOOL, DetectorSettings::whitelist,
            ByteBufCodecs.stringUtf8(MAX_NAME_LENGTH).apply(ByteBufCodecs.list(MAX_NAMES)), DetectorSettings::names, DetectorSettings::new);

    public DetectorSettings {
        names = List.copyOf(names.size() > MAX_NAMES ? names.subList(0, MAX_NAMES) : names);
    }
    public DetectorSettings withConfig(DetectorConfig config) { return new DetectorSettings(config, hostile, passive, players, other, whitelist, names); }
    public DetectorSettings withNames(List<String> names) { return new DetectorSettings(config, hostile, passive, players, other, whitelist, names); }
    public DetectorSettings toggle(int flag) {
        return new DetectorSettings(config, flag == 0 != hostile, flag == 1 != passive, flag == 2 != players, flag == 3 != other, flag == 4 != whitelist, names);
    }
}
