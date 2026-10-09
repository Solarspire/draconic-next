package net.solarspire.draconicnext.common.recipe;

import net.solarspire.draconicnext.api.fusion.FusionRules;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.tools.FusionTransform;
import com.mojang.serialization.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderSet;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * {@code draconicnext:fusion} datapack recipe (docs/next/fusion.md section 3). JSON: {@code catalyst},
 * {@code catalyst_count} (default 1), {@code ingredients} (1-64), {@code tier} ({@code basic}, {@code wyvern},
 * {@code draconic}, {@code chaotic}), {@code energy} (total craft energy in FE), {@code result} and an optional
 * {@code transform}.
 */
public record FusionRecipe(Ingredient catalyst, int catalystCount, List<Ingredient> ingredients, long energy, int tier,
        ItemStackTemplate resultTemplate, Optional<FusionTransform> transform) implements Recipe<FusionInput> {
    /** Recipe and injector tier names, by tier index. */
    public static final List<String> TIER_NAMES = List.of("basic", "wyvern", "draconic", "chaotic");

    public FusionRecipe(Ingredient catalyst, int catalystCount, List<Ingredient> ingredients, long energy, int tier, ItemStackTemplate resultTemplate) {
        this(catalyst, catalystCount, ingredients, energy, tier, resultTemplate, Optional.empty());
    }
    public FusionRecipe {
        ingredients = List.copyOf(ingredients);
        Objects.requireNonNull(transform);
        if (catalystCount < 1 || catalystCount > 64 || ingredients.isEmpty() || ingredients.size() > FusionRules.MAX_INGREDIENTS
                || energy <= 0 || tier < 0 || tier >= FusionRules.TIERS || resultTemplate == null || resultTemplate.count() < 1) {
            throw new IllegalArgumentException("Invalid fusion recipe");
        }
    }

    private static final Codec<Integer> TIER_CODEC = Codec.STRING.comapFlatMap(name -> {
        int tier = TIER_NAMES.indexOf(name.toLowerCase(Locale.ROOT));
        return tier < 0 ? DataResult.error(() -> "Unknown fusion tier " + name + ", expected one of " + TIER_NAMES) : DataResult.success(tier);
    }, TIER_NAMES::get);

    public static final MapCodec<FusionRecipe> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Ingredient.CODEC.fieldOf("catalyst").forGetter(FusionRecipe::catalyst),
            Codec.intRange(1, 64).optionalFieldOf("catalyst_count", 1).forGetter(FusionRecipe::catalystCount),
            Ingredient.CODEC.listOf().validate(list -> list.isEmpty() || list.size() > FusionRules.MAX_INGREDIENTS
                    ? DataResult.error(() -> "Fusion requires 1-" + FusionRules.MAX_INGREDIENTS + " ingredients") : DataResult.success(list))
                    .fieldOf("ingredients").forGetter(FusionRecipe::ingredients),
            Codec.LONG.validate(value -> value > 0 ? DataResult.success(value) : DataResult.error(() -> "Fusion energy must be positive"))
                    .fieldOf("energy").forGetter(FusionRecipe::energy),
            TIER_CODEC.fieldOf("tier").forGetter(FusionRecipe::tier),
            ItemStackTemplate.CODEC.fieldOf("result").forGetter(FusionRecipe::resultTemplate),
            FusionTransform.CODEC.optionalFieldOf("transform").forGetter(FusionRecipe::transform)
    ).apply(instance, FusionRecipe::new));

    // Fusion recipes arrive before client tags; send resolved items rather than references to those tags.
    private static final StreamCodec<RegistryFriendlyByteBuf, Ingredient> INGREDIENT_STREAM_CODEC = Ingredient.CONTENTS_STREAM_CODEC.map(
            ingredient -> ingredient, ingredient -> Ingredient.of(HolderSet.direct(ingredient.items().toList())));
    public static final StreamCodec<RegistryFriendlyByteBuf, FusionRecipe> STREAM_CODEC = StreamCodec.of(
            (buffer, recipe) -> {
                INGREDIENT_STREAM_CODEC.encode(buffer, recipe.catalyst);
                buffer.writeVarInt(recipe.catalystCount);
                buffer.writeVarInt(recipe.ingredients.size());
                for (Ingredient ingredient : recipe.ingredients) INGREDIENT_STREAM_CODEC.encode(buffer, ingredient);
                buffer.writeVarLong(recipe.energy);
                buffer.writeByte(recipe.tier);
                ItemStackTemplate.STREAM_CODEC.encode(buffer, recipe.resultTemplate);
                ByteBufCodecs.optional(FusionTransform.STREAM_CODEC).encode(buffer, recipe.transform);
            }, buffer -> {
                Ingredient catalyst = INGREDIENT_STREAM_CODEC.decode(buffer);
                int count = buffer.readVarInt(), size = buffer.readVarInt();
                if (size < 1 || size > FusionRules.MAX_INGREDIENTS) throw new IllegalArgumentException("Invalid fusion ingredient count");
                List<Ingredient> ingredients = new ArrayList<>(size);
                for (int i = 0; i < size; i++) ingredients.add(INGREDIENT_STREAM_CODEC.decode(buffer));
                long energy = buffer.readVarLong();
                int tier = buffer.readByte();
                ItemStackTemplate result = ItemStackTemplate.STREAM_CODEC.decode(buffer);
                return new FusionRecipe(catalyst, count, ingredients, energy, tier, result, ByteBufCodecs.optional(FusionTransform.STREAM_CODEC).decode(buffer));
            });

    /**
     * Ingredient-to-injector assignment for {@code input} ({@code result[ingredient] = injector index}), or null when the
     * input does not match: catalyst (and transform), count, injector tiers and a complete one-to-one matching.
     */
    public int[] matching(FusionInput input) {
        if (input.injectors().size() != ingredients.size() || input.catalyst().getCount() < catalystCount || !catalyst.test(input.catalyst())) return null;
        if (transform.isPresent() && !transform.get().accepts(input.catalyst())) return null;
        int size = ingredients.size();
        boolean[][] compatible = new boolean[size][size];
        for (int slot = 0; slot < size; slot++) {
            if (input.tiers().get(slot) < tier) return null;
            ItemStack stack = input.injectors().get(slot);
            for (int ingredient = 0; ingredient < size; ingredient++) compatible[ingredient][slot] = ingredients.get(ingredient).test(stack);
        }
        return DraconicNext.core().matchFusionIngredients(compatible);
    }
    @Override public boolean matches(FusionInput input, Level level) { return matching(input) != null; }
    /** Result for this input; transforms copy or upgrade the catalyst. */
    @Override public ItemStack assemble(FusionInput input) { return transform.map(t -> t.apply(input.catalyst(), resultTemplate.create())).orElseGet(resultTemplate::create); }
    /** Injector items returned rather than consumed (upgrade keys). */
    public boolean keeps(ItemStack stack) { return transform.isPresent() && transform.get().keeps(stack); }
    public ItemStack result() { return resultTemplate.create(); }
    @Override public boolean showNotification() { return false; }
    @Override public boolean isSpecial() { return true; }
    @Override public String group() { return ""; }
    @Override public RecipeSerializer<FusionRecipe> getSerializer() { return DraconicNext.content().fusionSerializer.get(); }
    @Override public RecipeType<FusionRecipe> getType() { return DraconicNext.content().fusionType.get(); }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override public RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
}
