package net.solarspire.draconicnext.common.integration.jei;

import net.solarspire.draconicnext.api.fusion.FusionRules;
import net.solarspire.draconicnext.api.tools.ToolUpgrade;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.machine.FusionArt;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.recipe.FusionRecipe;
import net.solarspire.draconicnext.common.tools.FusionTransform;
import net.solarspire.draconicnext.common.tools.UpgradableItem;
import com.mojang.serialization.Codec;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.ICodecHelper;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeHolderType;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import java.util.ArrayList;
import java.util.List;

/**
 * JEI category for {@code draconicnext:fusion}, drawn like the classic Draconic fusion page: a black card with a cyan
 * edge, the required injector tier as the title in the tier colour, the ingredients in purple columns on both sides,
 * the catalyst at the top and the result at the bottom of a cyan centre column with sparks flowing from the
 * ingredients to the centre and from the catalyst into the result, and the energy cost underneath. Two recipes fit on
 * a page. Upgrade-key recipes show every upgradable item the key fits, before and after; copy recipes say what carries
 * over; the title and energy cost explain reach, shares and timings on hover.
 */
final class FusionRecipeCategory implements IRecipeCategory<RecipeHolder<FusionRecipe>> {
    static final IRecipeHolderType<FusionRecipe> TYPE = IRecipeHolderType.create(DraconicNext.id("fusion"));
    /** Title colours by tier: basic, wyvern and draconic as on the original page, chaotic in a readable crimson. */
    private static final int[] TIER_COLOURS = {0x5050FF, 0x8000FF, 0xFF6600, 0xE0203C};
    private static final int WIDTH = 164, HEIGHT = 111, CX = WIDTH / 2;
    /** Ingredient column frames: top edge, single column inset, packed column inset. */
    private static final int COLUMN_TOP = 6, SINGLE_X = 8, OUTER_X = 2;
    /** Centre column frame and the catalyst/result item rows inside it. */
    private static final int CENTRE_TOP = 22, CENTRE_H = 66, CATALYST_Y = 24, RESULT_Y = 70;
    private static final int TITLE_Y = 5, COST_Y = HEIGHT - 20;

    private final IDrawable icon;

    FusionRecipeCategory(IGuiHelper guiHelper) {
        icon = guiHelper.createDrawableItemLike(DraconicNext.content().blocks.get("fusion_crafting_core").get());
    }

    @Override public IRecipeHolderType<FusionRecipe> getRecipeType() { return TYPE; }
    @Override public Component getTitle() { return Component.translatable("jei.draconicnext.fusion"); }
    @Override public int getWidth() { return WIDTH; }
    @Override public int getHeight() { return HEIGHT; }
    @Override public IDrawable getIcon() { return icon; }
    /** Bookmarks look recipes up by id among the synced recipes; the client has no recipe manager entry for them. */
    @Override public Codec<RecipeHolder<FusionRecipe>> getCodec(ICodecHelper codecHelper, IRecipeManager recipeManager) {
        return codecHelper.getSlowRecipeCategoryCodec(this, recipeManager);
    }

    private static int[] columns(FusionRecipe recipe) { return FusionArt.columns(recipe.ingredients().size(), WIDTH, SINGLE_X, OUTER_X); }
    private static int[][] spots(FusionRecipe recipe) { return FusionArt.spots(recipe.ingredients().size(), columns(recipe), COLUMN_TOP); }
    private static int colour(FusionRecipe recipe) { return TIER_COLOURS[Math.clamp(recipe.tier(), 0, TIER_COLOURS.length - 1)]; }
    private static Component title(FusionRecipe recipe) {
        return Component.translatable("gui.jeiFusion.tier." + Math.clamp(recipe.tier(), 0, TIER_COLOURS.length - 1));
    }
    private static Component cost(FusionRecipe recipe) {
        return Component.translatable("jei.draconicnext.fusion.energy_value", Fmt.grouped(recipe.energy()));
    }
    static Component tierName(int tier) {
        return Component.translatable("gui.draconicnext.fusion.tier." + FusionRecipe.TIER_NAMES.get(Math.clamp(tier, 0, FusionRecipe.TIER_NAMES.size() - 1)));
    }
    private static Component level(int level) { return Component.translatable("enchantment.level." + level); }

    @Override public void setRecipe(IRecipeLayoutBuilder builder, RecipeHolder<FusionRecipe> holder, IFocusGroup focuses) {
        FusionRecipe recipe = holder.value();
        IRecipeSlotBuilder catalyst = builder.addInputSlot(CX - 8, CATALYST_Y).setSlotName("catalyst");
        IRecipeSlotBuilder result = builder.addOutputSlot(CX - 8, RESULT_Y).setSlotName("result");
        var upgrade = recipe.transform().filter(transform -> transform.kind() == FusionTransform.Kind.UPGRADE);
        if (upgrade.isPresent()) {
            ToolUpgrade key = upgrade.get().upgrade().orElseThrow();
            int level = upgrade.get().level();
            List<ItemStack> before = new ArrayList<>(), after = new ArrayList<>();
            recipe.catalyst().items().forEach(item -> {
                ItemStack base = new ItemStack(item);
                if (!(base.getItem() instanceof UpgradableItem upgradable) || !upgradable.validUpgrades(base).contains(key)) return;
                ItemStack input = base.copy(), output = base.copy();
                if (level > 1) UpgradableItem.setLevel(input, key, level - 1);
                UpgradableItem.setLevel(output, key, level);
                before.add(input);
                after.add(output);
            });
            if (before.isEmpty()) {
                catalyst.add(recipe.catalyst());
                result.add(recipe.result());
            } else {
                catalyst.addItemStacks(before);
                result.addItemStacks(after);
                builder.createFocusLink(catalyst, result);
            }
            result.addRichTooltipCallback((view, tooltip) -> {
                tooltip.add(Component.translatable("jei.draconicnext.fusion.upgrade", Component.translatable("upgrade.de." + key.langKey() + ".name"), level(level))
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
                view.getDisplayedItemStack().ifPresent(stack -> upgradeTooltip(tooltip, stack, key, level));
            });
        } else {
            if (recipe.catalystCount() > 1) {
                catalyst.addItemStacks(recipe.catalyst().items().map(item -> new ItemStack(item, recipe.catalystCount())).toList());
            } else {
                catalyst.add(recipe.catalyst());
            }
            result.add(recipe.result());
            if (recipe.transform().isPresent()) {
                result.addRichTooltipCallback((view, tooltip) -> tooltip.add(Component.translatable("jei.draconicnext.fusion.copy").withStyle(ChatFormatting.GRAY)));
            }
        }
        catalyst.addRichTooltipCallback((view, tooltip) -> {
            tooltip.add(Component.translatable("jei.draconicnext.fusion.catalyst").withStyle(ChatFormatting.GRAY));
            if (recipe.catalystCount() > 1) tooltip.add(Component.translatable("jei.draconicnext.fusion.catalyst_count", recipe.catalystCount()).withStyle(ChatFormatting.GRAY));
        });

        int[][] spots = spots(recipe);
        for (int i = 0; i < recipe.ingredients().size(); i++) {
            Ingredient ingredient = recipe.ingredients().get(i);
            IRecipeSlotBuilder slot = builder.addInputSlot(spots[i][0], spots[i][1]);
            slot.setSlotName("ingredient_" + i).add(ingredient);
            boolean kept = ingredient.items().anyMatch(item -> recipe.keeps(new ItemStack(item)));
            slot.addRichTooltipCallback((view, tooltip) -> tooltip.add(Component.translatable(kept
                    ? "jei.draconicnext.fusion.kept" : "jei.draconicnext.fusion.ingredient").withStyle(ChatFormatting.GRAY)));
        }
    }

    private static void upgradeTooltip(ITooltipBuilder tooltip, ItemStack upgraded, ToolUpgrade key, int level) {
        var rules = DraconicNext.core().toolRules();
        if (upgraded.getItem() instanceof UpgradableItem item && item.maxUpgradeLevel(upgraded, key) < level) {
            tooltip.add(Component.translatable("upgrade.de.upgradeLevelToHigh.info").withStyle(ChatFormatting.RED));
        }
        boolean budgeted = upgraded.getItem() instanceof UpgradableItem item && item.upgradeBudget(upgraded) >= 0;
        if (budgeted) tooltip.add(Component.translatable("jei.draconicnext.fusion.upgrade_points", rules.upgradePoints(level) - rules.upgradePoints(level - 1))
                .withStyle(ChatFormatting.GRAY));
        if (level > 1) tooltip.add(Component.translatable("jei.draconicnext.fusion.upgrade_order",
                Component.translatable("upgrade.de." + key.langKey() + ".name"), level(level - 1)).withStyle(ChatFormatting.GRAY));
        if (upgraded.getItem() instanceof UpgradableItem item && item.upgradeBudget(upgraded) >= 0) {
            tooltip.add(Component.translatable("jei.draconicnext.fusion.upgrade_budget", UpgradableItem.pointsUsed(upgraded), item.upgradeBudget(upgraded))
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    @Override public void draw(RecipeHolder<FusionRecipe> holder, IRecipeSlotsView slots, GuiGraphicsExtractor g, double mouseX, double mouseY) {
        FusionRecipe recipe = holder.value();
        Paint.box(g, 0, 0, WIDTH, HEIGHT, 0xFF000000, FusionArt.CYAN);
        for (int column : columns(recipe)) FusionArt.column(g, column, COLUMN_TOP, FusionArt.SHADE);
        Paint.box(g, CX - 10, CENTRE_TOP, 20, CENTRE_H, FusionArt.SHADE, FusionArt.CYAN);

        Paint.centred(g, title(recipe), CX, TITLE_Y, colour(recipe), false);
        Paint.centred(g, Component.translatable("generic.de.energyCost.txt"), CX, COST_Y, 0x4444FF, false);
        Paint.centred(g, cost(recipe), CX, COST_Y + 10, 0x44AAFF, false);

        // Endless preview of the craft: sparks gather in the centre while the catalyst pours into the result.
        double time = System.currentTimeMillis() / 50D;
        long seed = holder.id().identifier().hashCode();
        FusionArt.gather(g, seed, time, spots(recipe), 0, 0, CX, HEIGHT / 2F);
        FusionArt.fuse(g, seed, time, CX, CATALYST_Y + 11, RESULT_Y + 8);
    }

    @Override public void getTooltip(ITooltipBuilder tooltip, RecipeHolder<FusionRecipe> holder, IRecipeSlotsView slots, double mouseX, double mouseY) {
        FusionRecipe recipe = holder.value();
        FusionRules rules = DraconicNext.core().fusionRules();
        int injectors = recipe.ingredients().size();
        int titleWidth = Paint.width(title(recipe));
        int costWidth = Math.max(Paint.width(Component.translatable("generic.de.energyCost.txt")), Paint.width(cost(recipe)));
        if (Paint.inside(mouseX, mouseY, CX - titleWidth / 2 - 2, TITLE_Y - 2, titleWidth + 4, 12)) {
            tooltip.add(Component.translatable("jei.draconicnext.fusion.tier_hint", tierName(recipe.tier())));
            tooltip.add(Component.translatable("jei.draconicnext.fusion.reach", rules.reach(recipe.tier())).withStyle(ChatFormatting.GRAY));
        } else if (Paint.inside(mouseX, mouseY, CX - costWidth / 2 - 2, COST_Y - 2, costWidth + 4, 22)) {
            long share = rules.share(recipe.energy(), injectors, 0);
            double chargeSeconds = Math.ceil((double) share / Math.max(1, rules.intakeRate(recipe.tier()))) / 20D;
            double fuseSeconds = rules.fusingTicks(recipe.tier(), recipe.tier()) / 20D;
            tooltip.add(Component.translatable("jei.draconicnext.fusion.energy_exact", Fmt.grouped(recipe.energy())));
            tooltip.add(Component.translatable("jei.draconicnext.fusion.share", injectors, Fmt.grouped(share)).withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("jei.draconicnext.fusion.charge_time", tierName(recipe.tier()), Fmt.decimal(chargeSeconds, 1)).withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("jei.draconicnext.fusion.fuse_time", tierName(recipe.tier()), Fmt.decimal(fuseSeconds, 1)).withStyle(ChatFormatting.GRAY));
        }
    }
}
