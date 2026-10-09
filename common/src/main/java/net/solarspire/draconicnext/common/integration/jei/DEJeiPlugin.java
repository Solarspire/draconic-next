package net.solarspire.draconicnext.common.integration.jei;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.machine.FusionCraftingScreen;
import net.solarspire.draconicnext.common.client.ui.UiMenuScreen;
import net.solarspire.draconicnext.common.item.EnergyItem;
import net.solarspire.draconicnext.common.item.PortableEnergyData;
import net.solarspire.draconicnext.common.machines.DraconiumChestBlockEntity;
import net.solarspire.draconicnext.common.machines.DraconiumChestMenu;
import net.solarspire.draconicnext.common.machines.MachinesContent;
import net.solarspire.draconicnext.common.machines.client.DraconiumChestScreen;
import net.solarspire.draconicnext.common.recipe.FusionRecipe;
import net.solarspire.draconicnext.common.recipe.SyncedFusionRecipes;
import net.solarspire.draconicnext.common.tools.UpgradableItem;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.handlers.IGuiClickableArea;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.recipe.IFocusFactory;
import mezz.jei.api.recipe.transfer.IRecipeTransferInfo;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import mezz.jei.api.runtime.IRecipesGui;
import net.minecraft.ChatFormatting;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Optional JEI integration, loaded only when JEI is installed (NeoForge annotation scan, Fabric entrypoint
 * {@code jei_mod_plugin}); nothing else references it. Adds the fusion crafting category (recipes come from the
 * server through {@link SyncedFusionRecipes}), its catalysts (the core and every injector tier) and "show recipes"
 * areas on the fusion screen (title, and the "R" button while no recipe matches), the draconium chest as a
 * crafting/smelting station with grid transfer, information pages explaining DE's multiblocks and special items, and
 * exclusion areas for screen side panels. Energy and upgrade components make the empty, charged and upgraded variants
 * separate ingredient entries; recipe lookups ignore this mutable state.
 */
@JeiPlugin
public final class DEJeiPlugin implements IModPlugin {
    /** Client thread only. JEI's current runtime and the fusion recipes it was given, by id. */
    private static IJeiRuntime runtime;
    private static final Map<ResourceKey<Recipe<?>>, RecipeHolder<FusionRecipe>> SHOWN = new HashMap<>(), HIDDEN = new HashMap<>();
    private static boolean listening;

    @Override public Identifier getPluginUid() { return DraconicNext.id("jei"); }

    @Override public void registerItemSubtypes(ISubtypeRegistration registration) {
        var energy = DraconicNext.content().portableEnergy.get();
        for (var entry : DraconicNext.content().items.values()) {
            var item = entry.get();
            if (item instanceof EnergyItem) registration.registerSubtypeInterpreter(item, (stack, context) -> context == UidContext.Recipe ? null
                    : List.of(stack.getOrDefault(energy, PortableEnergyData.EMPTY), UpgradableItem.upgrades(stack)));
        }
    }

    @Override public void registerCategories(IRecipeCategoryRegistration registration) {
        registration.addRecipeCategories(new FusionRecipeCategory(registration.getJeiHelpers().getGuiHelper()));
    }

    @Override public void registerRecipes(IRecipeRegistration registration) {
        List<RecipeHolder<FusionRecipe>> recipes = SyncedFusionRecipes.get();
        registration.addRecipes(FusionRecipeCategory.TYPE, recipes);
        SHOWN.clear();
        HIDDEN.clear();
        for (var recipe : recipes) SHOWN.put(recipe.id(), recipe);
        JeiInfoPages.register(registration);
    }

    @Override public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        for (String name : List.of("fusion_crafting_core", "fusion_crafting_injector_basic", "fusion_crafting_injector_wyvern",
                "fusion_crafting_injector_draconic", "fusion_crafting_injector_chaotic")) {
            item(name).ifPresent(item -> registration.addCraftingStation(FusionRecipeCategory.TYPE, item));
        }
        item("draconium_chest").ifPresent(chest -> {
            registration.addCraftingStation(RecipeTypes.CRAFTING, chest);
            registration.addCraftingStation(RecipeTypes.SMELTING, chest);
        });
    }

    @Override public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        // The fusion screen's title always shows the fusion recipes; so does its "R" button while no recipe matches.
        registration.addGuiContainerHandler(FusionCraftingScreen.class, new IGuiContainerHandler<FusionCraftingScreen>() {
            @Override public Collection<IGuiClickableArea> getGuiClickableAreas(FusionCraftingScreen screen, double mouseX, double mouseY) {
                int[] title = FusionCraftingScreen.titleArea();
                IGuiClickableArea titleArea = IGuiClickableArea.createBasic(title[0], title[1], title[2], title[3], FusionRecipeCategory.TYPE);
                if (!screen.showsRecipeButton()) return List.of(titleArea);
                int[] button = FusionCraftingScreen.recipeButtonArea();
                return List.of(titleArea, new IGuiClickableArea() {
                    @Override public Rect2i getArea() { return new Rect2i(button[0], button[1], button[2], button[3]); }
                    @Override public void getTooltip(ITooltipBuilder tooltip) {
                        tooltip.add(Component.translatable("gui.draconicnext.fusion.no_recipe"));
                        tooltip.add(Component.translatable("jei.draconicnext.fusion.show_recipes").withStyle(ChatFormatting.GRAY));
                    }
                    @Override public void onClick(IFocusFactory focusFactory, IRecipesGui recipesGui) { recipesGui.showTypes(List.of(FusionRecipeCategory.TYPE)); }
                });
            }
        });
        // Side panels that slide out of DE screens (celestial redstone modes, reactor comparator signals) keep JEI's
        // ingredient list clear.
        registration.addGenericGuiContainerHandler(UiMenuScreen.class, new IGuiContainerHandler<UiMenuScreen<?>>() {
            @Override public List<Rect2i> getGuiExtraAreas(UiMenuScreen<?> screen) {
                return screen.extraAreas().stream().map(area -> new Rect2i(area[0], area[1], area[2], area[3])).toList();
            }
        });
        // The chest sheet's crafting arrow and smelting cycle arrow.
        registration.addRecipeClickArea(DraconiumChestScreen.class, 394, 216, 22, 15, RecipeTypes.CRAFTING);
        registration.addRecipeClickArea(DraconiumChestScreen.class, 139, 202, 16, 22, RecipeTypes.SMELTING);
    }

    @Override public void registerRecipeTransferHandlers(IRecipeTransferRegistration registration) {
        registration.addRecipeTransferHandler(new ChestCraftingTransfer());
    }

    @Override public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
        FusionCraftingScreen.recipeViewer = true;
        if (!listening) {
            listening = true;
            SyncedFusionRecipes.listen(DEJeiPlugin::recipesChanged);
        }
        recipesChanged(SyncedFusionRecipes.get());
    }
    @Override public void onRuntimeUnavailable() {
        runtime = null;
        FusionCraftingScreen.recipeViewer = false;
    }

    /**
     * Fusion recipes arrive just before the vanilla recipe and tag packets that (re)start JEI, so they are normally in
     * place for {@link #registerRecipes}. If JEI is already running, add, hide and unhide by recipe id instead.
     */
    private static void recipesChanged(List<RecipeHolder<FusionRecipe>> recipes) {
        if (runtime == null) return;
        var manager = runtime.getRecipeManager();
        Map<ResourceKey<Recipe<?>>, RecipeHolder<FusionRecipe>> current = new LinkedHashMap<>();
        for (var recipe : recipes) current.put(recipe.id(), recipe);
        List<RecipeHolder<FusionRecipe>> hide = new ArrayList<>(), unhide = new ArrayList<>(), add = new ArrayList<>();
        for (var shown : SHOWN.values()) if (!current.containsKey(shown.id())) hide.add(shown);
        for (var recipe : current.values()) {
            if (SHOWN.containsKey(recipe.id())) continue;
            RecipeHolder<FusionRecipe> hidden = HIDDEN.remove(recipe.id());
            if (hidden != null) { unhide.add(hidden); SHOWN.put(hidden.id(), hidden); }
            else { add.add(recipe); SHOWN.put(recipe.id(), recipe); }
        }
        for (var recipe : hide) { SHOWN.remove(recipe.id()); HIDDEN.put(recipe.id(), recipe); }
        if (!hide.isEmpty()) manager.hideRecipes(FusionRecipeCategory.TYPE, hide);
        if (!unhide.isEmpty()) manager.unhideRecipes(FusionRecipeCategory.TYPE, unhide);
        if (!add.isEmpty()) manager.addRecipes(FusionRecipeCategory.TYPE, add);
    }

    static Optional<Item> item(String name) { return BuiltInRegistries.ITEM.getOptional(DraconicNext.id(name)); }

    /** Moves crafting ingredients into the chest's 3x3 grid from the chest and the player's inventory. */
    private static final class ChestCraftingTransfer implements IRecipeTransferInfo<DraconiumChestMenu, RecipeHolder<CraftingRecipe>> {
        @Override public Class<? extends DraconiumChestMenu> getContainerClass() { return DraconiumChestMenu.class; }
        @Override public Optional<MenuType<DraconiumChestMenu>> getMenuType() { return Optional.of(MachinesContent.get().chestMenu.get()); }
        @Override public IRecipeType<RecipeHolder<CraftingRecipe>> getRecipeType() { return RecipeTypes.CRAFTING; }
        @Override public boolean canHandle(DraconiumChestMenu menu, RecipeHolder<CraftingRecipe> recipe) { return true; }
        @Override public List<Slot> getRecipeSlots(DraconiumChestMenu menu, RecipeHolder<CraftingRecipe> recipe) {
            return menu.slots.subList(DraconiumChestMenu.GRID, DraconiumChestMenu.GRID + 9);
        }
        @Override public List<Slot> getInventorySlots(DraconiumChestMenu menu, RecipeHolder<CraftingRecipe> recipe) {
            List<Slot> slots = new ArrayList<>(menu.slots.subList(0, DraconiumChestBlockEntity.CHEST_SLOTS));
            slots.addAll(menu.slots.subList(DraconiumChestMenu.PLAYER, DraconiumChestMenu.END));
            return slots;
        }
    }
}
