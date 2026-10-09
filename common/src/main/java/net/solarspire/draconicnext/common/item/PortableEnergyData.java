package net.solarspire.draconicnext.common.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;

/** Immutable item component; native transactions replace the whole value. */
public record PortableEnergyData(long energy, int mode, int capacityUpgrade) {
    public static final PortableEnergyData EMPTY = new PortableEnergyData(0, 0, 0);
    public static final Codec<PortableEnergyData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.validate(value -> value >= 0 ? com.mojang.serialization.DataResult.success(value)
                    : com.mojang.serialization.DataResult.error(() -> "Negative item energy")).optionalFieldOf("energy", 0L).forGetter(PortableEnergyData::energy),
            Codec.intRange(0, 4).optionalFieldOf("mode", 0).forGetter(PortableEnergyData::mode),
            Codec.intRange(0, 4).optionalFieldOf("capacity_upgrade", 0).forGetter(PortableEnergyData::capacityUpgrade)
    ).apply(instance, PortableEnergyData::new));
    public static final StreamCodec<ByteBuf, PortableEnergyData> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> { buffer.writeLong(value.energy); buffer.writeByte(value.mode); buffer.writeByte(value.capacityUpgrade); },
            buffer -> new PortableEnergyData(buffer.readLong(), buffer.readUnsignedByte(), buffer.readUnsignedByte()));
    public PortableEnergyData {
        if (energy < 0 || mode < 0 || mode > 4 || capacityUpgrade < 0 || capacityUpgrade > 4) throw new IllegalArgumentException("Invalid portable energy component");
    }
    public PortableEnergyData withEnergy(long energy) { return new PortableEnergyData(energy, mode, capacityUpgrade); }
    public PortableEnergyData withMode(int mode) { return new PortableEnergyData(energy, mode, capacityUpgrade); }
}
