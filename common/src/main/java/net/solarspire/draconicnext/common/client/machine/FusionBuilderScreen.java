package net.solarspire.draconicnext.common.client.machine;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ui.Button;
import net.solarspire.draconicnext.common.client.ui.Chrome;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.TextInput;
import net.solarspire.draconicnext.common.client.ui.UiMenuScreen;
import net.solarspire.draconicnext.common.menu.FusionBuilderMenu;
import net.solarspire.draconicnext.common.menu.FusionBuilderPayload;
import net.solarspire.draconicnext.common.recipe.CustomFusionPack;
import net.solarspire.draconicnext.common.recipe.FusionRecipe;

/** Fusion recipe builder: lay out a recipe with item copies, then save it to the world's data pack or copy its JSON. */
public final class FusionBuilderScreen extends UiMenuScreen<FusionBuilderMenu> {
    private static final int LABEL = 0x2C2C2C;
    private TextInput name, energy;
    private String nameText = "", energyText = "1000000";
    private int tier;
    private boolean tags;
    /** Outcome of the last copy, shown on the button for a moment. */
    private String copied;
    private int copiedUntil;

    public FusionBuilderScreen(FusionBuilderMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, 200, 224); }

    @Override protected void init() {
        super.init();
        name = addRenderableWidget(new TextInput(leftPos + 58, topPos + 84, 123, 14, true)
                .accept(text -> text.isEmpty() || CustomFusionPack.validName(text)).maxLength(CustomFusionPack.MAX_NAME));
        name.setValue(nameText);
        energy = addRenderableWidget(new TextInput(leftPos + 58, topPos + 100, 123, 14, true).accept(FusionBuilderScreen::isEnergy).maxLength(19));
        energy.setValue(energyText);
        addRenderableWidget(Button.vanilla(leftPos + 19, topPos + 118, 52, 14, "").fitLabel()
                .label(() -> Fmt.tr("gui.draconicnext.fusion_builder.tier." + FusionRecipe.TIER_NAMES.get(tier)))
                .onPress(() -> tier = (tier + 1) % FusionRecipe.TIER_NAMES.size())
                .tooltip(Component.translatable("gui.draconicnext.fusion_builder.tier.info")));
        addRenderableWidget(Button.vanilla(leftPos + 72, topPos + 118, 44, 14, "").fitLabel()
                .label(() -> Fmt.tr(tags ? "gui.draconicnext.fusion_builder.tags" : "gui.draconicnext.fusion_builder.items"))
                .onPress(() -> tags = !tags).tooltip(Component.translatable("gui.draconicnext.fusion_builder.tags.info")));
        addRenderableWidget(Button.vanilla(leftPos + 117, topPos + 118, 31, 14, "").fitLabel()
                .label(() -> ticks < copiedUntil ? copied : Fmt.tr("gui.draconicnext.fusion_builder.copy"))
                .onPress(this::copy).tooltip(Component.translatable("gui.draconicnext.fusion_builder.copy.info")));
        addRenderableWidget(Button.vanilla(leftPos + 149, topPos + 118, 32, 14, Fmt.tr("gui.button.save")).fitLabel()
                .onPress(() -> DraconicNext.platform().sendToServer(new FusionBuilderPayload(menu.containerId, name.getValue(), energy(), tier, tags)))
                .tooltip(Component.translatable("gui.draconicnext.fusion_builder.save.info")));
        hints.add(new net.solarspire.draconicnext.common.client.ui.Hint(leftPos + 18, topPos + 4, 164, 12,
                () -> java.util.List.of(Component.translatable("gui.draconicnext.fusion_builder.info"))));
    }
    @Override protected void refresh() { nameText = name.getValue(); energyText = energy.getValue(); }
    private static boolean isEnergy(String text) {
        if (!text.chars().allMatch(c -> c >= '0' && c <= '9')) return false;
        try { return text.isEmpty() || Long.parseLong(text) >= 0; } catch (NumberFormatException tooLarge) { return false; }
    }
    private long energy() { return energy.getValue().isEmpty() ? 0 : Long.parseLong(energy.getValue()); }
    private void copy() {
        try {
            minecraft.keyboardHandler.setClipboard(CustomFusionPack.json(minecraft.level.registryAccess(), menu.catalyst(), menu.result(), menu.ingredients(), energy(), tier, tags));
            copied = ChatFormatting.GREEN + Fmt.tr("gui.draconicnext.fusion_builder.copied");
        } catch (IllegalArgumentException incomplete) { copied = ChatFormatting.RED + Fmt.tr("gui.draconicnext.fusion_builder.incomplete"); }
        copiedUntil = ticks + 40;
    }

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos, y = topPos;
        Chrome.panel(g, x, y, imageWidth, imageHeight);
        Paint.centred(g, title.getString(), x + imageWidth / 2, y + 5, Fmt.TITLE, true);
        for (var slot : menu.slots.subList(0, FusionBuilderMenu.RECIPE_SLOTS)) Chrome.slot(g, x + slot.x - 1, y + slot.y - 1);
        Chrome.inventoryCentred(g, x + imageWidth / 2, y + 141);
        Paint.text(g, Fmt.tr("gui.draconicnext.fusion_builder.catalyst"), x + 19, y + 24, LABEL, false);
        Paint.text(g, Fmt.tr("gui.draconicnext.fusion_builder.result"), x + 143, y + 24, LABEL, false);
        Paint.centred(g, "->", x + imageWidth / 2, y + 24, LABEL, false);
        Paint.text(g, Fmt.tr("gui.draconicnext.fusion_builder.name"), x + 19, y + 87, LABEL, false);
        Paint.text(g, Fmt.tr("gui.draconicnext.fusion_builder.energy"), x + 19, y + 103, LABEL, false);
    }
}
