package net.solarspire.draconicnext.verification;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.DraconiumOreBlock;
import net.solarspire.draconicnext.common.block.FlowGateBlock;
import net.solarspire.draconicnext.common.block.FlowGateBlockEntity;
import net.solarspire.draconicnext.common.config.DEConfig;
import net.solarspire.draconicnext.common.item.CapacitorItem;
import net.solarspire.draconicnext.common.item.EnergyItem;
import net.solarspire.draconicnext.common.menu.FusionBuilderMenu;
import net.solarspire.draconicnext.common.recipe.CustomFusionPack;
import net.solarspire.draconicnext.common.recipe.FusionRecipe;
import net.solarspire.draconicnext.common.world.OreRetroGen;
import java.nio.file.Files;
import java.util.List;
import java.util.function.BiConsumer;

/** Features brought back from the original mod: hard mode, wipe recipes, pack settings, retro generation, builder. */
final class ClassicFeatureChecks {
    private ClassicFeatureChecks() {}

    static void run(ServerLevel level, BiConsumer<Boolean, String> require) {
        config(require);
        recipes(level, require);
        gateOverride(level, require);
        retroGen(level, require);
        wornCharging(level, require);
        try { builder(level, require); } catch (java.io.IOException failure) { throw new AssertionError("Fusion builder files", failure); }
    }
    private static ItemStack item(String name) { return new ItemStack(DraconicNext.content().items.get(name).get()); }

    private static void config(BiConsumer<Boolean, String> require) {
        var pack = DEConfig.DEFAULTS.tweaks().pack();
        for (int tier = 1; tier <= 8; tier++) {
            require.accept(DraconicNext.core().createEnergyCore(tier, false).energy().limits().capacity() == pack.coreCapacities()[tier - 1], "Default core capacity must match the engine at tier " + tier);
        }
        for (int tier = 0; tier < 2; tier++) {
            require.accept(DraconicNext.core().capacitorRules().create(tier, 0).limits().capacity() == pack.capacitorCapacity(tier), "Default capacitor capacity must match the engine at tier " + tier);
        }
        String old = "{\"tweaks\":{\"grinderEnergyPerHeart\":5,\"hardMode\":true,\"otherMod\":7},\"world\":{\"oreGenDimensionBlacklist\":[\"minecraft:the_end\"]}}";
        DEConfig config = DEConfig.parse(old);
        require.accept(config.tweaks().pack().hardMode() && !config.tweaks().pack().clearDataRecipes() && !config.world().oreGen().enableRetroGen(), "New settings must default off next to configured ones");
        require.accept(!config.world().oreGen().allows(Identifier.parse("minecraft:the_end")) && config.world().oreGen().allows(Identifier.parse("minecraft:overworld")), "The dimension blacklist must only block its own entries");
        String completed = DEConfig.complete(old, config);
        var tweaks = JsonParser.parseString(completed).getAsJsonObject().getAsJsonObject("tweaks");
        require.accept(DEConfig.parse(completed).equals(config) && tweaks.get("otherMod").getAsInt() == 7 && tweaks.has("coreCapacity"), "Completing an old file must add options and keep its values");
        require.accept(DEConfig.complete(completed, config) == null, "A complete file must not be rewritten");
        for (String invalid : new String[]{"{\"tweaks\":{\"coreCapacity\":[5]}}", "{\"tweaks\":{\"wyvernFluxCapBaseCap\":0}}", "{\"world\":{\"oreGenDimensionBlacklist\":[\"No Dimension\"]}}"}) {
            boolean rejected = false;
            try { DEConfig.parse(invalid); } catch (IllegalArgumentException expected) { rejected = true; }
            require.accept(rejected, "Invalid pack setting must be rejected: " + invalid);
        }
    }
    private static void recipes(ServerLevel level, BiConsumer<Boolean, String> require) {
        var server = level.getServer();
        var options = DraconicNext.config().tweaks().pack();
        var ops = level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        int hard = 0, clear = 0;
        for (var entry : server.getResourceManager().listResources("recipe", id -> id.getNamespace().equals(DraconicNext.MOD_ID) && id.getPath().endsWith(".json")).entrySet()) {
            String path = entry.getKey().getPath().substring("recipe/".length()).replace(".json", "");
            boolean hardFile = path.startsWith("hard_mode/"), clearFile = path.startsWith("clear_data/");
            if (!hardFile && !clearFile) continue;
            if (hardFile) hard++; else clear++;
            require.accept(loaded(server, path) == (hardFile ? options.hardMode() : options.clearDataRecipes()), "Recipe " + path + " must follow its setting");
            if (hardFile) require.accept(loaded(server, path.substring("hard_mode/".length())) != options.hardMode(), "The normal recipe must swap with " + path);
            try (var reader = entry.getValue().openAsReader()) {
                Recipe.CODEC.parse(ops, JsonParser.parseReader(reader)).getOrThrow(message -> new AssertionError("Recipe " + path + " is invalid: " + message));
            } catch (java.io.IOException failure) { throw new AssertionError(path, failure); }
        }
        require.accept(hard == 65 && clear == 15, "Expected 65 hard mode and 15 wipe recipes, found " + hard + " and " + clear);
    }
    private static boolean loaded(net.minecraft.server.MinecraftServer server, String path) {
        return server.getRecipeManager().byKey(ResourceKey.create(Registries.RECIPE, DraconicNext.id(path))).isPresent();
    }
    private static void gateOverride(ServerLevel level, BiConsumer<Boolean, String> require) {
        BlockPos pos = new BlockPos(6, 260, 0);
        level.setBlock(pos, DraconicNext.content().blocks.get("flux_gate").get().defaultBlockState().setValue(FlowGateBlock.FACING, Direction.EAST), 3);
        var gate = (FlowGateBlockEntity) level.getBlockEntity(pos);
        gate.configure(100, 200);
        gate.setOverride(true, 750);
        require.accept(gate.controller().target(0) == 750 && gate.controller().target(15) == 750 && gate.controller().low() == 100, "An override must replace both rates and keep them stored");
        var restored = (FlowGateBlockEntity) BlockEntity.loadStatic(pos, gate.getBlockState(), gate.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
        require.accept(restored.overridden() && restored.overrideFlow() == 750 && restored.controller().target(0) == 750, "An override must survive a reload");
        gate.setOverride(false, 750);
        require.accept(gate.controller().target(0) == 100 && gate.controller().target(15) == 200, "Switching the override off must return to the redstone rates");
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }
    /** In the Nether: the test overworld is flat, and flat worlds have no ore features. */
    private static void retroGen(ServerLevel overworld, BiConsumer<Boolean, String> require) {
        ServerLevel level = overworld.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        // Finished chunks are remembered in the test world, so every run needs its own spot.
        int baseX = 100 + level.getRandom().nextInt(4000) * 8, baseZ = 40, natural = 0, generated = 0;
        for (int x = -1; x <= 30; x++) for (int z = -1; z <= 1; z++) {
            level.getChunk(baseX + x, baseZ + z);
        }
        // Make the chunks look like ones generated before the mod was installed.
        for (int x = -1; x <= 30; x++) for (int z = -1; z <= 1; z++) natural += ore(level, baseX + x, baseZ + z, true);
        require.accept(natural > 0, "The Nether must generate draconium ore by itself");
        var own = level.getChunk(baseX + 29, baseZ);
        level.setBlock(new BlockPos(own.getPos().getMinBlockX() + 8, 60, own.getPos().getMinBlockZ() + 8), DraconicNext.content().blocks.get("nether_draconium_ore").get().defaultBlockState(), 2);
        require.accept(OreRetroGen.process(level, own) == OreRetroGen.Result.SKIPPED && ore(level, baseX + 29, baseZ, false) == 1, "A chunk with its own ore must be left alone");
        for (int c = 0; c < 29; c++) {
            require.accept(OreRetroGen.process(level, level.getChunk(baseX + c, baseZ)) == OreRetroGen.Result.GENERATED, "An old chunk must be generated once, also after a neighbour spilled ore into it");
        }
        for (int c = 0; c < 29; c++) generated += ore(level, baseX + c, baseZ, true);
        require.accept(generated > 0 && generated < 29 * 40, "Retro generation must place a natural amount of draconium ore, placed " + generated + " in 29 chunks where " + natural + " grew in 96");
        System.out.println("Retro generation placed " + generated + " ore in 29 chunks; world generation placed " + natural + " in 96");
        for (int c = 0; c < 29; c++) {
            require.accept(OreRetroGen.process(level, level.getChunk(baseX + c, baseZ)) == OreRetroGen.Result.SKIPPED && ore(level, baseX + c, baseZ, false) == 0, "A finished chunk must never generate again, even mined out");
        }
        ore(level, baseX + 400, baseZ, true);
        require.accept(OreRetroGen.process(level, level.getChunk(baseX + 400, baseZ)) == OreRetroGen.Result.WAIT, "A chunk without loaded neighbours must wait");
    }
    /** Counts the draconium ore of a chunk, optionally turning it back into netherrack. */
    private static int ore(ServerLevel level, int chunkX, int chunkZ, boolean remove) {
        int count = 0;
        var pos = level.getChunk(chunkX, chunkZ).getPos();
        for (BlockPos at : BlockPos.betweenClosed(pos.getMinBlockX(), level.getMinY(), pos.getMinBlockZ(), pos.getMaxBlockX(), 127, pos.getMaxBlockZ())) {
            if (!(level.getBlockState(at).getBlock() instanceof DraconiumOreBlock)) continue;
            count++;
            if (remove) level.setBlock(at, Blocks.NETHERRACK.defaultBlockState(), 2);
        }
        return count;
    }
    private static net.minecraft.server.level.ServerPlayer player(ServerLevel level) {
        return new net.minecraft.server.level.ServerPlayer(level.getServer(), level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DEClassic"),
                net.minecraft.server.level.ClientInformation.createDefault());
    }
    private static void wornCharging(ServerLevel level, BiConsumer<Boolean, String> require) {
        var player = player(level);
        ItemStack capacitor = item("wyvern_capacitor");
        var rules = (CapacitorItem) capacitor.getItem();
        rules.energy(capacitor).insert(1_000_000, false);
        capacitor.set(DraconicNext.content().portableEnergy.get(), CapacitorItem.data(capacitor).withMode(1));
        ItemStack[] worn = {item("wyvern_pick")};
        ItemStack before = worn[0];
        var hook = CapacitorItem.wornElsewhere;
        CapacitorItem.wornElsewhere = owner -> List.of(new CapacitorItem.WornSlot(worn[0], stack -> worn[0] = stack), new CapacitorItem.WornSlot(capacitor, stack -> { throw new AssertionError("A capacitor must not charge itself"); }));
        try { rules.charge(capacitor, player); } finally { CapacitorItem.wornElsewhere = hook; }
        long gained = ((EnergyItem) worn[0].getItem()).detachedEnergy(worn[0]).amount() - ((EnergyItem) before.getItem()).detachedEnergy(before).amount();
        require.accept(gained > 0 && rules.detachedEnergy(capacitor).amount() == 1_000_000 - gained, "A capacitor must charge items worn in modded slots and pay for it, moved " + gained);
    }
    private static void builder(ServerLevel level, BiConsumer<Boolean, String> require) throws java.io.IOException {
        var player = player(level);
        var menu = new FusionBuilderMenu(1, player.getInventory());
        menu.setCarried(new ItemStack(Items.IRON_INGOT, 5));
        menu.clicked(FusionBuilderMenu.CATALYST, 0, ContainerInput.PICKUP, player);
        menu.clicked(FusionBuilderMenu.INGREDIENTS, 0, ContainerInput.PICKUP, player);
        require.accept(menu.getCarried().getCount() == 5 && menu.catalyst().getCount() == 5 && menu.ingredients().getFirst().getCount() == 1, "Builder slots must copy the held stack without taking it");
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(FusionBuilderMenu.INGREDIENTS, 0, ContainerInput.QUICK_MOVE, player);
        require.accept(menu.getCarried().isEmpty() && player.getInventory().isEmpty() && menu.ingredients().getFirst().isEmpty(), "Builder copies must never reach the player");
        var registries = level.registryAccess();
        for (long energy : new long[]{0, 1000}) {
            boolean rejected = false;
            try { CustomFusionPack.json(registries, new ItemStack(Items.STICK), energy == 0 ? new ItemStack(Items.APPLE) : ItemStack.EMPTY, List.of(new ItemStack(Items.DIRT)), energy, 0, false); }
            catch (IllegalArgumentException expected) { rejected = true; }
            require.accept(rejected, "Incomplete builder recipes must be rejected");
        }
        String json = CustomFusionPack.json(registries, new ItemStack(Items.STICK, 2), new ItemStack(Items.APPLE, 3), List.of(new ItemStack(Items.IRON_INGOT), ItemStack.EMPTY, item("draconic_core")), 1000, 2, true);
        FusionRecipe recipe = CustomFusionPack.parse(registries, json);
        require.accept(json.contains("#c:ingots/iron") && recipe.catalystCount() == 2 && recipe.resultTemplate().count() == 3 && recipe.ingredients().size() == 2 && recipe.tier() == 2 && recipe.energy() == 1000,
                "Builder JSON must read back as the same recipe: " + json);
        for (String name : new String[]{"", "../x", "a/b", "A", "a.b"}) require.accept(!CustomFusionPack.validName(name), "Unsafe recipe name must be rejected: " + name);
        var server = level.getServer();
        require.accept(!CustomFusionPack.save(server, "check", json) && CustomFusionPack.save(server, "check", json), "Saving twice must report the replacement");
        try {
            var packs = server.getPackRepository();
            packs.reload();
            var pack = packs.getPack("file/" + CustomFusionPack.NAME);
            require.accept(pack != null && pack.getCompatibility().isCompatible(), "The custom data pack must be found and compatible");
        } finally {
            try (var files = Files.walk(CustomFusionPack.directory(server))) {
                for (var file : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(file);
            }
            server.getPackRepository().reload();
        }
    }
}
