package net.solarspire.draconicnext.common.transport;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;

/** Magnet item filter: a deny list (default) or an allow list of items. */
public record MagnetFilter(boolean allow, List<Item> items) {
    public static final int MAX_ITEMS = 9;
    public static final MagnetFilter EMPTY = new MagnetFilter(false, List.of());
    public MagnetFilter {
        items = List.copyOf(items.size() > MAX_ITEMS ? items.subList(0, MAX_ITEMS) : items);
    }
    public static final Codec<MagnetFilter> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("allow", false).forGetter(MagnetFilter::allow),
            BuiltInRegistries.ITEM.byNameCodec().listOf().optionalFieldOf("items", List.of()).forGetter(MagnetFilter::items)
    ).apply(instance, MagnetFilter::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, MagnetFilter> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, MagnetFilter::allow, ByteBufCodecs.registry(Registries.ITEM).apply(ByteBufCodecs.list(MAX_ITEMS)), MagnetFilter::items,
            MagnetFilter::new);

    public boolean accepts(ItemStack stack) {
        boolean listed = items.contains(stack.getItem());
        return allow ? listed : !listed;
    }
    /** Adds or removes {@code item}; returns null when the list is full and the item is new. */
    public MagnetFilter toggle(Item item, int slots) {
        List<Item> copy = new ArrayList<>(items);
        if (!copy.remove(item)) {
            if (copy.size() >= Math.min(slots, MAX_ITEMS)) return null;
            copy.add(item);
        }
        return new MagnetFilter(allow, copy);
    }
    public MagnetFilter flipped() { return new MagnetFilter(!allow, items); }
}
