package net.solarspire.draconicnext.common.transport;

import net.solarspire.draconicnext.common.item.DislocatorDestination;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import java.util.ArrayList;
import java.util.List;

/**
 * Advanced dislocator item state (schema 2): named destinations, one selected index and fuel points. Decoding is
 * lenient: overlong names are cut, surplus entries dropped, the selection clamped and fuel capped, so older stacks load.
 */
public record AdvancedDislocatorData(List<Entry> destinations, int selected, int fuel) {
    public static final int MAX_DESTINATIONS = 64, MAX_NAME = 32, MAX_FUEL = 512;
    public static final AdvancedDislocatorData EMPTY = new AdvancedDislocatorData(List.of(), 0, 0);
    public AdvancedDislocatorData {
        destinations = List.copyOf(destinations);
        if (destinations.size() > MAX_DESTINATIONS || selected < 0 || fuel < 0 || fuel > MAX_FUEL) throw new IllegalArgumentException("Invalid advanced dislocator state");
    }
    private static AdvancedDislocatorData lenient(List<Entry> destinations, int selected, int fuel) {
        List<Entry> kept = destinations.size() > MAX_DESTINATIONS ? destinations.subList(0, MAX_DESTINATIONS) : destinations;
        int clamped = kept.isEmpty() ? 0 : Math.max(0, Math.min(selected, kept.size() - 1));
        return new AdvancedDislocatorData(kept, clamped, Math.max(0, Math.min(MAX_FUEL, fuel)));
    }

    /** One named destination; locked entries cannot be renamed, re-pointed or removed. */
    public record Entry(String name, DislocatorDestination destination, boolean locked) {
        public Entry {
            if (name == null || name.isEmpty() || name.length() > MAX_NAME) throw new IllegalArgumentException("Destination names need 1-32 characters");
        }
        private static String fit(String name) {
            String trimmed = name.strip();
            if (trimmed.length() > MAX_NAME) trimmed = trimmed.substring(0, MAX_NAME);
            return trimmed.isEmpty() ? "?" : trimmed;
        }
        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.xmap(Entry::fit, name -> name).fieldOf("name").forGetter(Entry::name),
                DislocatorDestination.CODEC.fieldOf("destination").forGetter(Entry::destination),
                Codec.BOOL.optionalFieldOf("locked", false).forGetter(Entry::locked)
        ).apply(instance, Entry::new));
        public static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(MAX_NAME * 4), Entry::name, DislocatorDestination.STREAM_CODEC, Entry::destination,
                ByteBufCodecs.BOOL, Entry::locked, Entry::new);
        public Entry withName(String name) { return new Entry(name, destination, locked); }
        public Entry withDestination(DislocatorDestination destination) { return new Entry(name, destination, locked); }
        public Entry withLocked(boolean locked) { return new Entry(name, destination, locked); }
    }

    public static final Codec<AdvancedDislocatorData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Entry.CODEC.listOf().optionalFieldOf("destinations", List.of()).forGetter(AdvancedDislocatorData::destinations),
            Codec.INT.optionalFieldOf("selected", 0).forGetter(AdvancedDislocatorData::selected),
            Codec.INT.optionalFieldOf("fuel", 0).forGetter(AdvancedDislocatorData::fuel)
    ).apply(instance, AdvancedDislocatorData::lenient));
    public static final StreamCodec<RegistryFriendlyByteBuf, AdvancedDislocatorData> STREAM_CODEC = StreamCodec.composite(
            Entry.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_DESTINATIONS)), AdvancedDislocatorData::destinations,
            ByteBufCodecs.VAR_INT, AdvancedDislocatorData::selected, ByteBufCodecs.VAR_INT, AdvancedDislocatorData::fuel, AdvancedDislocatorData::new);

    /** The selected entry, or null when the list is empty. */
    public Entry selectedEntry() { return entry(selected); }
    public Entry entry(int index) { return index >= 0 && index < destinations.size() ? destinations.get(index) : null; }
    public AdvancedDislocatorData withSelected(int selected) { return new AdvancedDislocatorData(destinations, selected, fuel); }
    public AdvancedDislocatorData withFuel(int fuel) { return new AdvancedDislocatorData(destinations, selected, fuel); }
    public AdvancedDislocatorData withDestinations(List<Entry> destinations) { return new AdvancedDislocatorData(destinations, selected, fuel); }
    public AdvancedDislocatorData with(int index, Entry entry) {
        List<Entry> copy = new ArrayList<>(destinations);
        copy.set(index, entry);
        return withDestinations(copy);
    }
}
