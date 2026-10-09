package net.solarspire.draconicnext.common.recipe;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeInput;
import java.util.List;

public record FusionInput(ItemStack catalyst, List<ItemStack> injectors, List<Integer> tiers) implements RecipeInput {
    public FusionInput {
        injectors = List.copyOf(injectors);
        tiers = List.copyOf(tiers);
        if (injectors.size() != tiers.size()) throw new IllegalArgumentException("Injector item/tier counts differ");
    }
    @Override public ItemStack getItem(int index) { return index == 0 ? catalyst : injectors.get(index - 1); }
    @Override public int size() { return 1 + injectors.size(); }
}
