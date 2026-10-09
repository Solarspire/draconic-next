package net.solarspire.draconicnext.common.item;

import com.mojang.serialization.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.Level;

public record DislocatorDestination(ResourceKey<Level> dimension, double x, double y, double z, float yaw, float pitch) {
    public DislocatorDestination {
        java.util.Objects.requireNonNull(dimension);
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || Math.abs(x) > 30_000_000 || Math.abs(z) > 30_000_000
                || !Float.isFinite(yaw) || !Float.isFinite(pitch) || pitch < -90 || pitch > 90) throw new IllegalArgumentException("Invalid dislocator destination");
    }
    private record Raw(ResourceKey<Level> dimension, double x, double y, double z, float yaw, float pitch) {}
    public static final Codec<DislocatorDestination> CODEC = RecordCodecBuilder.<Raw>create(instance -> instance.group(
            ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(Raw::dimension),
            Codec.DOUBLE.fieldOf("x").forGetter(Raw::x), Codec.DOUBLE.fieldOf("y").forGetter(Raw::y),
            Codec.DOUBLE.fieldOf("z").forGetter(Raw::z), Codec.FLOAT.fieldOf("yaw").forGetter(Raw::yaw),
            Codec.floatRange(-90,90).fieldOf("pitch").forGetter(Raw::pitch)).apply(instance, Raw::new)).comapFlatMap(raw -> {
                try { return DataResult.success(new DislocatorDestination(raw.dimension, raw.x, raw.y, raw.z, raw.yaw, raw.pitch)); }
                catch (IllegalArgumentException invalid) { return DataResult.error(invalid::getMessage); }
            }, destination -> new Raw(destination.dimension, destination.x, destination.y, destination.z, destination.yaw, destination.pitch));
    public static final StreamCodec<RegistryFriendlyByteBuf, DislocatorDestination> STREAM_CODEC = new StreamCodec<>() {
        @Override public DislocatorDestination decode(RegistryFriendlyByteBuf buffer) {
            return new DislocatorDestination(ResourceKey.create(Registries.DIMENSION, buffer.readIdentifier()), buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readFloat(), buffer.readFloat());
        }
        @Override public void encode(RegistryFriendlyByteBuf buffer, DislocatorDestination destination) {
            buffer.writeIdentifier(destination.dimension.identifier()); buffer.writeDouble(destination.x); buffer.writeDouble(destination.y); buffer.writeDouble(destination.z);
            buffer.writeFloat(destination.yaw); buffer.writeFloat(destination.pitch);
        }
    };
}
