package net.solarspire.draconicnext.common.recipe;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.crafting.RecipeHolder;
import java.util.ArrayList;
import java.util.List;

/**
 * Every {@code draconicnext:fusion} recipe, sent to a player when the server syncs datapack contents (join and
 * {@code /reload}). Since 26.2 clients no longer receive full recipes, so recipe viewers read fusion recipes from
 * {@link SyncedFusionRecipes} instead of the client recipe manager. The client never uses these to craft.
 */
public record FusionRecipesPayload(List<RecipeHolder<FusionRecipe>> recipes) implements CustomPacketPayload {
    /** Far above any real recipe set; bounds what a malformed packet can make the client allocate. */
    public static final int MAX_RECIPES = 8192;
    public static final Type<FusionRecipesPayload> TYPE = new Type<>(DraconicNext.id("fusion_recipes"));
    private static final StreamCodec<io.netty.buffer.ByteBuf, ResourceKey<net.minecraft.world.item.crafting.Recipe<?>>> KEY_CODEC =
            ResourceKey.streamCodec(Registries.RECIPE);
    public static final StreamCodec<RegistryFriendlyByteBuf, FusionRecipesPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeVarInt(payload.recipes.size());
                for (RecipeHolder<FusionRecipe> holder : payload.recipes) {
                    KEY_CODEC.encode(buffer, holder.id());
                    FusionRecipe.STREAM_CODEC.encode(buffer, holder.value());
                }
            }, buffer -> {
                int size = buffer.readVarInt();
                if (size < 0 || size > MAX_RECIPES) throw new IllegalArgumentException("Invalid fusion recipe count " + size);
                List<RecipeHolder<FusionRecipe>> recipes = new ArrayList<>(size);
                for (int i = 0; i < size; i++) recipes.add(new RecipeHolder<>(KEY_CODEC.decode(buffer), FusionRecipe.STREAM_CODEC.decode(buffer)));
                return new FusionRecipesPayload(recipes);
            });

    public FusionRecipesPayload { recipes = List.copyOf(recipes); }
    @Override public Type<FusionRecipesPayload> type() { return TYPE; }

    /** Server side: sends the current fusion recipes to {@code player}. Loaders call this on datapack sync. */
    public static void send(ServerPlayer player) {
        var type = DraconicNext.content().fusionType.get();
        List<RecipeHolder<FusionRecipe>> list = new ArrayList<>();
        for (RecipeHolder<?> holder : player.level().recipeAccess().getRecipes()) {
            if (holder.value().getType() == type && holder.value() instanceof FusionRecipe recipe) list.add(new RecipeHolder<>(holder.id(), recipe));
        }
        if (list.size() > MAX_RECIPES) list = list.subList(0, MAX_RECIPES);
        DraconicNext.platform().sendToPlayer(player, new FusionRecipesPayload(list));
    }
    /** Client thread. */
    public static void handle(FusionRecipesPayload payload) { SyncedFusionRecipes.accept(payload.recipes); }
}
