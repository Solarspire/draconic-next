package net.solarspire.draconicnext.common.client.machine;

import net.solarspire.draconicnext.api.fusion.FusionController;
import net.solarspire.draconicnext.common.block.FusionCoreBlockEntity;
import net.solarspire.draconicnext.common.client.MachineScreen;
import net.solarspire.draconicnext.common.client.ui.Button;
import net.solarspire.draconicnext.common.client.ui.Chrome;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Hint;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.Skins;
import net.solarspire.draconicnext.common.menu.MachineMenu;
import net.solarspire.draconicnext.common.recipe.FusionRecipe;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Fusion core screen in the classic Draconic layout: a black field with a cyan edge and title, the catalyst slot above
 * the output slot in the middle, the ingredients of the matched recipe in purple columns either side, and the player
 * inventory below. While a recipe can run, the middle turns into a cyan column with sparks drawn in from the
 * ingredients; charging raises blue bolts in the ingredient columns, fusing pours cyan sparks from the catalyst into
 * the result. The phase line (charging / crafting percentage, tier too low, output obstructed) sits under the column,
 * the Start button replaces it when a craft can begin, and the energy figures and "no recipe" show on hover between
 * the slots. Everything comes from the server preview synchronized by {@link MachineMenu}.
 */
public final class FusionCraftingScreen extends MachineScreen {
    /** Set by the JEI plugin while its runtime is up: an empty core then shows the "R" recipe button between the slots. */
    public static boolean recipeViewer;
    private static final int WIDTH = 180, HEIGHT = 200, CX = WIDTH / 2, FIELD = 110, COLUMN_TOP = 7;
    private static final int CATALYST_Y = 25, OUTPUT_Y = 69, STATUS_Y = 95;
    private static final int GAP_X = 81, GAP_Y = 45, GAP_W = 18, GAP_H = 22;
    private Button start;

    public FusionCraftingScreen(MachineMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, WIDTH, HEIGHT); }

    /** Screen-relative {x, y, width, height} of the title; recipe viewers make it a "show recipes" area. */
    public static int[] titleArea() {
        int width = Paint.width(Fmt.tr("gui.de.fusionCraftingCore.name"));
        return new int[]{CX - width / 2 - 2, 4, width + 4, 11};
    }
    /** Screen-relative {x, y, width, height} of the "R" button between the slots (shown while no recipe matches). */
    public static int[] recipeButtonArea() { return new int[]{GAP_X, GAP_Y, GAP_W, GAP_H}; }
    /** True while no recipe matches, i.e. while the "R" button is up. */
    public boolean showsRecipeButton() { return !hasRecipe(); }

    private int status() { return menu.fusionStatus(); }
    private boolean hasRecipe() { return status() != FusionCoreBlockEntity.NO_RECIPE; }
    private FusionController.Phase phase() {
        FusionController.Phase[] phases = FusionController.Phase.values();
        return phases[Mth.clamp(menu.fusionPhase(), 0, phases.length - 1)];
    }
    private boolean running() { return phase() != FusionController.Phase.IDLE; }
    /** The middle shows the cyan column and sparks: a craft can start or is under way. */
    private boolean live() { return hasRecipe() && (running() || status() == FusionCoreBlockEntity.CAN_CRAFT); }
    private float progress() { return Mth.clamp(menu.progress() / 1000F, 0, 1); }

    @Override protected void init() {
        super.init();
        start = addRenderableWidget(new Button(leftPos + CX - 40, topPos + 93, 80, 14, Skins.outlined(0xFF000000, 0xFF8800BB, 0xFF009999),
                Fmt.tr("gui.de.button.start")).onPress(() -> sendButton(0)));
        start.visible = false;
        hints.add(new Hint(leftPos + GAP_X, topPos + GAP_Y - 1, GAP_W, GAP_H + 2, this::centreLines).delay(0)
                .when(() -> hasRecipe() || !recipeViewer));
        refresh();
    }
    private List<Component> centreLines() {
        List<Component> lines = new ArrayList<>();
        if (!hasRecipe()) {
            lines.add(Component.translatable("gui.draconicnext.fusion.no_recipe"));
            return lines;
        }
        if (!running()) lines.add(Component.translatable(statusKey()));
        lines.add(Component.translatable("gui.draconicnext.fusion.energy", Fmt.grouped(menu.energy()), Fmt.grouped(menu.capacity())).withStyle(ChatFormatting.GRAY));
        if (menu.fusionRecipeTier() >= 0) lines.add(Component.translatable("gui.draconicnext.fusion.recipe_tier", tierName(menu.fusionRecipeTier())).withStyle(ChatFormatting.GRAY));
        if (menu.fusionInjectorTier() >= 0) lines.add(Component.translatable("gui.draconicnext.fusion.injector_tier", tierName(menu.fusionInjectorTier())).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("gui.draconicnext.fusion.injectors", menu.fusionIngredients()).withStyle(ChatFormatting.GRAY));
        return lines;
    }
    private String statusKey() {
        return switch (status()) {
            case FusionCoreBlockEntity.CAN_CRAFT -> "gui.draconicnext.fusion.ready";
            case FusionCoreBlockEntity.TIER_LOW -> "gui.draconicnext.fusion.tier_low";
            case FusionCoreBlockEntity.OUTPUT_OBSTRUCTED -> "gui.draconicnext.fusion.output_obstructed";
            default -> "gui.draconicnext.fusion.no_recipe";
        };
    }
    private static Component tierName(int tier) {
        return Component.translatable("gui.draconicnext.fusion.tier." + FusionRecipe.TIER_NAMES.get(Math.clamp(tier, 0, FusionRecipe.TIER_NAMES.size() - 1)));
    }

    @Override protected void refresh() {
        start.visible = hasRecipe() && status() == FusionCoreBlockEntity.CAN_CRAFT && !running();
        start.disabled = !start.visible;
    }

    private int ingredientCount() { return hasRecipe() ? Math.min(menu.fusionIngredients(), MachineMenu.FUSION_DISPLAY - 1) : 0; }
    private int[] columns() { return FusionArt.columns(ingredientCount(), WIDTH, 15, 6); }
    /** Panel-relative item corners of the ingredients. */
    private int[][] spots() { return FusionArt.spots(ingredientCount(), columns(), COLUMN_TOP); }

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos, y = topPos;
        Chrome.panel(g, x, y, imageWidth, imageHeight);
        Paint.box(g, x + 3, y + 3, imageWidth - 6, FIELD, 0xFF000000, FusionArt.CYAN);
        Paint.centred(g, Fmt.tr("gui.de.fusionCraftingCore.name"), x + CX, y + 5, Fmt.TITLE, true);
        Chrome.inventoryCentred(g, x + CX, y + 115);
        if (live()) {
            Paint.box(g, x + CX - 10, y + CATALYST_Y - 1, 20, OUTPUT_Y - CATALYST_Y + 19, 0xFF000000, FusionArt.CYAN);
        } else {
            Chrome.slot(g, x + CX - 9, y + CATALYST_Y);
            Chrome.slot(g, x + CX - 9, y + OUTPUT_Y);
        }
        if (!hasRecipe()) {
            if (recipeViewer) {
                Paint.box(g, x + GAP_X, y + GAP_Y, GAP_W, GAP_H, 0xFF101010, 0xFF303030);
                Paint.text(g, "R", x + GAP_X + 6, y + GAP_Y + 7, 0xA0A0A0, false);
            }
            return;
        }
        for (int column : columns()) FusionArt.column(g, x + column, y + COLUMN_TOP, 0);
        int[][] spots = spots();
        for (int i = 0; i < spots.length; i++) {
            int[] spot = spots[i];
            if (Paint.inside(mouseX, mouseY, x + spot[0], y + spot[1], 16, 16)) Paint.fill(g, x + spot[0], y + spot[1], 16, 16, 0x60FFFFFF);
            Paint.item(g, menu.displayStack(1 + i), x + spot[0], y + spot[1]);
        }
        // The recipe's result waits in the empty output slot, as in the original screen.
        if (menu.getSlot(1).getItem().isEmpty()) Paint.item(g, menu.displayStack(0), x + CX - 8, y + OUTPUT_Y + 1);
    }

    @Override protected void paintFront(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos, y = topPos;
        if (!hasRecipe()) return;
        double time = ticks + partialTick;
        long seed = menu.containerId * 31L + 17;
        int[][] spots = spots();
        FusionController.Phase phase = phase();
        if (running()) {
            // Charge bolts rise in every ingredient column, reaching the top as the injectors fill.
            float charge = phase == FusionController.Phase.CHARGING ? progress() : 1F;
            float tip = y + COLUMN_TOP + 1 + (1 - charge) * (FusionArt.COLUMN_H - 2);
            int[] columns = columns();
            for (int c = 0; c < columns.length; c++) {
                for (int b = 0; b < 2; b++) {
                    long shape = FusionArt.mix(seed, c * 2 + b, ticks);
                    float foot = x + columns[c] + 1 + Math.floorMod(shape, 18), head = x + columns[c] + 1 + Math.floorMod(shape >> 8, 18);
                    FusionArt.bolt(g, shape, foot, y + COLUMN_TOP + FusionArt.COLUMN_H - 1, head, tip, charge);
                }
            }
        }
        if (live()) {
            FusionArt.gather(g, seed, time, spots, x, y, x + CX, y + 55);
            if (phase == FusionController.Phase.FUSING || phase == FusionController.Phase.READY) {
                FusionArt.fuse(g, seed, time, x + CX, y + CATALYST_Y + 10, y + OUTPUT_Y + 9);
            }
        }
        paintStatus(g);

        if (Paint.inside(mouseX, mouseY, x + GAP_X, y + GAP_Y - 1, GAP_W, GAP_H + 2)) return;
        for (int i = 0; i < spots.length; i++) {
            if (!Paint.inside(mouseX, mouseY, x + spots[i][0], y + spots[i][1], 16, 16)) continue;
            g.setTooltipForNextFrame(font, menu.displayStack(1 + i), mouseX, mouseY);
            return;
        }
        ItemStack result = menu.displayStack(0);
        if (menu.getSlot(1).getItem().isEmpty() && !result.isEmpty() && Paint.inside(mouseX, mouseY, x + CX - 8, y + OUTPUT_Y + 1, 16, 16)) {
            g.setTooltipForNextFrame(font, result, mouseX, mouseY);
        }
    }

    /** The phase line under the column: green while charging, cyan while crafting, violet when blocked. */
    private void paintStatus(GuiGraphicsExtractor g) {
        int x = leftPos + CX, y = topPos + STATUS_Y;
        switch (phase()) {
            case CHARGING -> {
                String percent = minecraft.hasShiftDown() && menu.capacity() > 0
                        ? String.format(Locale.ROOT, "%.3f%%", Math.min(100D, 100D * menu.energy() / menu.capacity()))
                        : Math.round(progress() * 100) + "%";
                Paint.centred(g, Fmt.tr("gui.fusionCrafting.charging.info") + ": " + ChatFormatting.GOLD + percent, x, y, 0x00FF00, true);
            }
            case FUSING, READY -> Paint.centred(g, Fmt.tr("gui.fusionCrafting.crafting.info") + ": " + ChatFormatting.GOLD
                    + Math.round(progress() * 100) + "%", x, y, 0x00FFFF, true);
            case IDLE -> {
                if (status() == FusionCoreBlockEntity.TIER_LOW || status() == FusionCoreBlockEntity.OUTPUT_OBSTRUCTED) {
                    Paint.centred(g, Component.translatable(statusKey()), x, y, 0xAA00FF, false);
                }
            }
        }
    }
}
