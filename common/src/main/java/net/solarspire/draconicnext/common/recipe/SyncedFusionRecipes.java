package net.solarspire.draconicnext.common.recipe;

import net.minecraft.world.item.crafting.RecipeHolder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Client copy of the server's fusion recipes ({@link FusionRecipesPayload}), for recipe viewers only. Accessed on the
 * client thread. Holds no world or client classes, so optional integrations can read it without loading either.
 */
public final class SyncedFusionRecipes {
    private static List<RecipeHolder<FusionRecipe>> recipes = List.of();
    private static final List<Consumer<List<RecipeHolder<FusionRecipe>>>> LISTENERS = new ArrayList<>();

    public static List<RecipeHolder<FusionRecipe>> get() { return recipes; }
    /** {@code listener} runs on the client thread whenever a new recipe set arrives. */
    public static void listen(Consumer<List<RecipeHolder<FusionRecipe>>> listener) { LISTENERS.add(listener); }
    static void accept(List<RecipeHolder<FusionRecipe>> received) {
        recipes = List.copyOf(received);
        for (var listener : List.copyOf(LISTENERS)) listener.accept(recipes);
    }
    private SyncedFusionRecipes() {}
}
