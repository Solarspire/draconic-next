package net.solarspire.draconicnext.common.machines;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;

/**
 * Draconium chest inventory carried by the chest item. The vanilla container component is limited to 256 slots,
 * the chest has 267, so this stores slot-indexed stacks itself.
 */
public record ChestContents(List<ItemStack> items) {
    public static final ChestContents EMPTY = new ChestContents(List.of());
    private record Entry(int slot, ItemStack item) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(0, 1023).fieldOf("slot").forGetter(Entry::slot),
                ItemStack.CODEC.fieldOf("item").forGetter(Entry::item)).apply(instance, Entry::new));
    }
    public static final Codec<ChestContents> CODEC = Entry.CODEC.listOf().xmap(ChestContents::fromEntries, ChestContents::entries);
    public static final StreamCodec<RegistryFriendlyByteBuf, ChestContents> STREAM_CODEC =
            ItemStack.OPTIONAL_LIST_STREAM_CODEC.map(ChestContents::new, ChestContents::items);

    public ChestContents {
        var copy = new ArrayList<ItemStack>(items.size());
        for (ItemStack stack : items) copy.add(stack.copy());
        items = java.util.Collections.unmodifiableList(copy);
    }
    public static ChestContents of(List<ItemStack> inventory) {
        return inventory.stream().allMatch(ItemStack::isEmpty) ? EMPTY : new ChestContents(inventory);
    }
    private static ChestContents fromEntries(List<Entry> entries) {
        int size = entries.stream().mapToInt(Entry::slot).max().orElse(-1) + 1;
        var list = NonNullList.withSize(size, ItemStack.EMPTY);
        for (Entry entry : entries) list.set(entry.slot(), entry.item());
        return new ChestContents(list);
    }
    private List<Entry> entries() {
        var entries = new ArrayList<Entry>();
        for (int slot = 0; slot < items.size(); slot++) if (!items.get(slot).isEmpty()) entries.add(new Entry(slot, items.get(slot)));
        return entries;
    }
    public boolean isEmpty() { return items.stream().allMatch(ItemStack::isEmpty); }
    public void copyInto(NonNullList<ItemStack> target) {
        for (int slot = 0; slot < target.size(); slot++) target.set(slot, slot < items.size() ? items.get(slot).copy() : ItemStack.EMPTY);
    }
    @Override public boolean equals(Object other) {
        return this == other || other instanceof ChestContents contents && ItemStack.listMatches(items, contents.items);
    }
    @Override public int hashCode() { return ItemStack.hashStackList(items); }
}
