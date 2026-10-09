package net.solarspire.draconicnext.common.particle;

import net.solarspire.draconicnext.api.machine.ParticleSettings;
import com.mojang.serialization.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import java.util.ArrayList;
import java.util.List;

public final class ParticleSettingsCodec {
    private record Raw(List<Double> ranges, int delay, int type, boolean collision) {}
    public static final Codec<ParticleSettings> CODEC = RecordCodecBuilder.<Raw>create(instance -> instance.group(
            Codec.DOUBLE.listOf(28, 28).fieldOf("ranges").forGetter(Raw::ranges),
            Codec.INT.fieldOf("delay").forGetter(Raw::delay), Codec.INT.fieldOf("type").forGetter(Raw::type),
            Codec.BOOL.fieldOf("collision").forGetter(Raw::collision)).apply(instance, Raw::new)).comapFlatMap(raw -> {
                try { return DataResult.success(settings(raw)); }
                catch (IllegalArgumentException invalid) { return DataResult.error(invalid::getMessage); }
            }, ParticleSettingsCodec::raw);
    private static ParticleSettings settings(Raw raw) {
        var ranges = new ArrayList<ParticleSettings.Range>();
        for (int i = 0; i < raw.ranges.size(); i += 2) ranges.add(new ParticleSettings.Range(raw.ranges.get(i), raw.ranges.get(i + 1)));
        return new ParticleSettings(ranges, raw.delay, raw.type, raw.collision);
    }
    private static Raw raw(ParticleSettings settings) {
        var ranges = new ArrayList<Double>();
        settings.ranges().forEach(range -> { ranges.add(range.base()); ranges.add(range.random()); });
        return new Raw(ranges, settings.delay(), settings.type(), settings.collision());
    }
    public static final StreamCodec<RegistryFriendlyByteBuf, ParticleSettings> STREAM_CODEC = new StreamCodec<>() {
        @Override public ParticleSettings decode(RegistryFriendlyByteBuf buffer) {
            var values = new ArrayList<Double>(); for (int i = 0; i < 28; i++) values.add(buffer.readDouble());
            return settings(new Raw(values, buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean()));
        }
        @Override public void encode(RegistryFriendlyByteBuf buffer, ParticleSettings settings) {
            raw(settings).ranges.forEach(buffer::writeDouble); buffer.writeVarInt(settings.delay()); buffer.writeVarInt(settings.type()); buffer.writeBoolean(settings.collision());
        }
    };
    private ParticleSettingsCodec() {}
}
