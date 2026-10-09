package net.solarspire.draconicnext.common.transport;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.item.DislocatorDestination;
import net.solarspire.draconicnext.common.item.DislocatorItem;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import java.util.ArrayList;
import java.util.List;

/**
 * Dislocator + dislocator: the first is the source and is returned unchanged, the second receives its destinations. A
 * basic target copies the bound or selected location; an advanced target gains every destination it lacks, up to its limit.
 */
public final class DislocatorCloneRecipe extends CustomRecipe {
    public static final DislocatorCloneRecipe INSTANCE = new DislocatorCloneRecipe();
    public static final RecipeSerializer<DislocatorCloneRecipe> SERIALIZER = new RecipeSerializer<>(MapCodec.unit(INSTANCE), StreamCodec.<RegistryFriendlyByteBuf, DislocatorCloneRecipe>unit(INSTANCE));
    private static final String COPY_NAME = "Copied";
    private DislocatorCloneRecipe() {}

    private static boolean copyable(ItemStack stack) {
        return stack.getItem() instanceof DislocatorItem && !(stack.getItem() instanceof BoundDislocatorItem);
    }
    @Override public boolean matches(CraftingInput input, Level level) {
        return input.ingredientCount() == 2 && input.size() >= 2 && copyable(input.getItem(0)) && copyable(input.getItem(1));
    }
    @Override public ItemStack assemble(CraftingInput input) {
        if (input.ingredientCount() != 2 || input.size() < 2) return ItemStack.EMPTY;
        ItemStack source = input.getItem(0), target = input.getItem(1);
        if (!copyable(source) || !copyable(target)) return ItemStack.EMPTY;
        List<AdvancedDislocatorData.Entry> entries = new ArrayList<>();
        DislocatorDestination single;
        if (source.getItem() instanceof AdvancedDislocatorItem) {
            var data = AdvancedDislocatorItem.data(source);
            entries.addAll(data.destinations());
            single = data.selectedEntry() == null ? null : data.selectedEntry().destination();
        } else {
            single = source.get(DraconicNext.content().dislocatorDestination.get());
            if (single != null) entries.add(new AdvancedDislocatorData.Entry(COPY_NAME, single, false));
        }
        ItemStack output = target.copyWithCount(1);
        if (target.getItem() instanceof AdvancedDislocatorItem) {
            if (entries.isEmpty()) return ItemStack.EMPTY;
            var data = AdvancedDislocatorItem.data(output);
            List<AdvancedDislocatorData.Entry> merged = new ArrayList<>(data.destinations());
            for (var entry : entries) {
                boolean present = merged.stream().anyMatch(existing -> existing.destination().equals(entry.destination()));
                if (!present && merged.size() < AdvancedDislocatorData.MAX_DESTINATIONS) merged.add(entry);
            }
            AdvancedDislocatorItem.setData(output, data.withDestinations(merged));
        } else {
            if (single == null) return ItemStack.EMPTY;
            output.set(DraconicNext.content().dislocatorDestination.get(), single);
        }
        return output;
    }
    @Override public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        NonNullList<ItemStack> remaining = NonNullList.withSize(input.size(), ItemStack.EMPTY);
        if (input.size() > 0 && !input.getItem(0).isEmpty()) remaining.set(0, input.getItem(0).copyWithCount(1));
        return remaining;
    }
    @Override public RecipeSerializer<DislocatorCloneRecipe> getSerializer() { return SERIALIZER; }
}
