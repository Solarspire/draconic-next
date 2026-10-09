package net.solarspire.draconicnext.common.tools.client;

import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.UiMenuScreen;
import net.solarspire.draconicnext.common.tools.JunkFilterMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * Junk filter: translucent panel with a dark cyan border, red-framed filter cells over white-framed inventory cells.
 * Closing returns to the {@link ConfigureToolScreen} it was opened from.
 */
public final class JunkFilterScreen extends UiMenuScreen<JunkFilterMenu> {
    private static final int CELL = 18, CELL_FILL = 0xFF8B8B8B;
    private final Screen parent;

    public JunkFilterScreen(JunkFilterMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 112 + CELL * menu.rows());
        this.parent = Minecraft.getInstance().gui.screen() instanceof ConfigureToolScreen configure ? configure : null;
    }

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos, y = topPos;
        Paint.box(g, x, y, imageWidth, imageHeight, 2, 0xAF000000, 0xFF005555);
        Paint.centred(g, title, x + imageWidth / 2, y + 5, Fmt.TITLE, true);
        for (int i = 0; i < menu.rows() * 9; i++) Paint.box(g, x + 7 + i % 9 * CELL, y + 20 + i / 9 * CELL, CELL, CELL, CELL_FILL, 0xFFFF0000);
        int inventoryTop = y + imageHeight - 84;
        for (int i = 0; i < 36; i++) {
            int row = i / 9;
            Paint.box(g, x + 7 + i % 9 * CELL, inventoryTop + row * CELL + (row == 3 ? 4 : 0), CELL, CELL, CELL_FILL, 0xFFFFFFFF);
        }
    }
    @Override public void onClose() {
        super.onClose();
        if (parent != null) minecraft.gui.setScreen(parent);
    }
}
