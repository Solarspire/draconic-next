package net.solarspire.draconicnext.common.recipe;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.storage.LevelResource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** Fusion recipes made in the recipe builder: their JSON and the world data pack they are saved in. */
public final class CustomFusionPack {
    /** Data pack folder and recipe namespace. */
    public static final String NAME = "draconicnext_custom";
    public static final int MAX_NAME = 64;
    private CustomFusionPack() {}

    /** A recipe file name: lower case letters, digits, underscore and minus. */
    public static boolean validName(String name) {
        if (name.isEmpty() || name.length() > MAX_NAME) return false;
        return name.chars().allMatch(c -> c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_' || c == '-');
    }
    /**
     * The recipe as datapack JSON. Stack sizes of the catalyst and result count, every ingredient stack is one item.
     * With {@code tags}, items with a specific common tag such as {@code c:ingots/iron} are written as that tag.
     *
     * @throws IllegalArgumentException when the recipe is incomplete or invalid
     */
    public static String json(HolderLookup.Provider registries, ItemStack catalyst, ItemStack result, List<ItemStack> ingredients, long energy, int tier, boolean tags) {
        List<Ingredient> parts = ingredients.stream().filter(stack -> !stack.isEmpty()).map(stack -> ingredient(registries, stack, tags)).toList();
        if (catalyst.isEmpty() || result.isEmpty() || parts.isEmpty()) throw new IllegalArgumentException("Incomplete fusion recipe");
        var recipe = new FusionRecipe(ingredient(registries, catalyst, tags), catalyst.getCount(), parts, energy, tier, ItemStackTemplate.fromNonEmptyStack(result));
        JsonObject body = FusionRecipe.CODEC.codec().encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), recipe)
                .getOrThrow(IllegalArgumentException::new).getAsJsonObject();
        JsonObject json = new JsonObject();
        json.addProperty("type", "draconicnext:fusion");
        body.entrySet().forEach(entry -> json.add(entry.getKey(), entry.getValue()));
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(json) + "\n";
    }
    private static Ingredient ingredient(HolderLookup.Provider registries, ItemStack stack, boolean tags) {
        if (tags) {
            var items = registries.lookupOrThrow(Registries.ITEM);
            Optional<Ingredient> tagged = stack.typeHolder().tags()
                    .filter(tag -> tag.location().getNamespace().equals("c") && tag.location().getPath().indexOf('/') > 0)
                    .min(Comparator.comparing(tag -> tag.location().getPath()))
                    .flatMap(items::get).map(Ingredient::of);
            if (tagged.isPresent()) return tagged.get();
        }
        return Ingredient.of(stack.getItem());
    }

    public static Path directory(MinecraftServer server) { return server.getWorldPath(LevelResource.DATAPACK_DIR).resolve(NAME); }
    /** Writes the recipe into the world's custom data pack, creating the pack first; returns whether a recipe was replaced. */
    public static boolean save(MinecraftServer server, String name, String json) throws IOException {
        if (!validName(name)) throw new IllegalArgumentException("Invalid recipe name");
        Path pack = directory(server), file = pack.resolve("data").resolve(NAME).resolve("recipe").resolve(name + ".json");
        Files.createDirectories(file.getParent());
        Path meta = pack.resolve("pack.mcmeta");
        if (Files.notExists(meta)) Files.writeString(meta, meta(), StandardCharsets.UTF_8);
        boolean replaced = Files.exists(file);
        Files.writeString(file, json, StandardCharsets.UTF_8);
        return replaced;
    }
    private static String meta() {
        var format = SharedConstants.getCurrentVersion().packVersion(PackType.SERVER_DATA);
        var min = new JsonArray();
        min.add(format.major());
        min.add(format.minor());
        JsonObject pack = new JsonObject(), root = new JsonObject();
        pack.addProperty("description", "Fusion recipes made in the Draconic Next recipe builder");
        pack.add("min_format", min);
        pack.addProperty("max_format", 9999);
        root.add("pack", pack);
        return new GsonBuilder().setPrettyPrinting().create().toJson(root) + "\n";
    }
    /** Reloads the data packs with the custom pack enabled. */
    public static CompletableFuture<Void> reload(MinecraftServer server) {
        var packs = server.getPackRepository();
        packs.reload();
        var selected = new LinkedHashSet<>(packs.getSelectedIds());
        String id = "file/" + NAME;
        if (packs.isAvailable(id)) selected.add(id);
        return server.reloadResources(selected);
    }
    /** Parses builder JSON back, as the data pack loader will. */
    public static FusionRecipe parse(HolderLookup.Provider registries, String json) {
        return FusionRecipe.CODEC.codec().parse(registries.createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(json)).getOrThrow(IllegalArgumentException::new);
    }
}
