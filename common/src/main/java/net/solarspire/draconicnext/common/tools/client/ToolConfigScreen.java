package net.solarspire.draconicnext.common.tools.client;

import net.solarspire.draconicnext.common.client.ui.Button;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.Skins;
import net.solarspire.draconicnext.common.client.ui.UiScreen;
import net.solarspire.draconicnext.common.tools.ConfigurableItem;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;

/**
 * Tool and armor configuration hub: a dark panel with cyan edges holding the armor column, the player in a cyan frame
 * (following the pointer), the HUD layout button, the off-hand well and the inventory. Configurable items are framed
 * green and open {@link ConfigureToolScreen}; anything else is dimmed with a red frame.
 */
public final class ToolConfigScreen extends UiScreen {
    private static final int EDGE = 0xFF005555, FRAME = 0xFF00FFFF, CELL = 18;
    /** A clickable cell showing one player inventory slot (0-35 main, 36-39 armor, 40 off hand). */
    private record Cell(int slot, int x, int y) {}
    private final List<Cell> cells = new ArrayList<>();

    public ToolConfigScreen() { super(Component.translatable("gui.draconicnext.tool_config")); }

    private int cx() { return width / 2; }
    /** The layout hangs from a point 40px below the screen centre. */
    private int cy() { return height / 2 + 40; }
    private ItemStack stack(int slot) { return minecraft.player == null ? ItemStack.EMPTY : minecraft.player.getInventory().getItem(slot); }
    static boolean configurable(ItemStack stack) { return stack.getItem() instanceof ConfigurableItem; }

    @Override protected void init() {
        int cx = cx(), cy = cy();
        cells.clear();
        for (int piece = 0; piece < 4; piece++) cells.add(new Cell(Inventory.INVENTORY_SIZE + piece, cx - 81, cy - 52 - piece * CELL));
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            int row = slot / 9;
            cells.add(new Cell(slot, cx - 81 + slot % 9 * CELL, row == 0 ? cy + 31 : cy - 24 + (row - 1) * CELL));
        }
        cells.add(new Cell(Inventory.SLOT_OFFHAND, cx + 24, cy - 52));
        addRenderableWidget(new Button(cx + 23, cy - 107, 59, 16, Skins.violet(), Fmt.tr("gui.de.toolConfig.hud.txt"))
                .tooltip(Component.translatable("gui.de.toolConfig.hudDesc.txt")).tooltipDelay(0)
                .onPress(() -> minecraft.gui.setScreen(new HudConfigScreen(this))));
    }

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int cx = cx(), cy = cy();
        Paint.fill(g, cx - 90, cy - 115, 180, 173, 0xAF000000);
        Paint.edge(g, cx - 90, cy - 117, 180, 175, 2, EDGE);
        well(g, cx - 81, cy - 24, 162, 73);
        Paint.fill(g, cx - 82, cy + 30, 164, 1, FRAME);
        well(g, cx + 24, cy - 52, CELL, CELL);
        well(g, cx - 81, cy - 106, CELL, 72);
        int feet = cy - 42;
        well(g, cx - 20, feet - 64, 40, 72);
        if (minecraft.player != null) {
            int top = feet - 64, bottom = feet + 6;
            // Eyes follow the pointer as if the look target were 50px above the feet.
            InventoryScreen.extractEntityInInventoryFollowsMouse(g, cx - 20, top, cx + 20, bottom, 30, 0.0625F,
                    mouseX, mouseY + (top + bottom) / 2F - (feet - 50), minecraft.player);
        }
    }
    /** A black well with a 1px cyan frame around it. */
    private static void well(GuiGraphicsExtractor g, int x, int y, int w, int h) { Paint.box(g, x - 1, y - 1, w + 2, h + 2, 0xFF000000, FRAME); }

    @Override protected void paintFront(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        Cell tooltip = null;
        for (Cell cell : cells) {
            int x = cell.x(), y = cell.y();
            ItemStack stack = stack(cell.slot());
            boolean over = Paint.inside(mouseX, mouseY, x, y, CELL, CELL), editable = configurable(stack);
            if (!stack.isEmpty()) {
                if (over && editable) Paint.fill(g, x, y, CELL, CELL, 0x3000FFFF);
                g.item(stack, x + 1, y + 1);
                g.itemDecorations(font, stack, x + 1, y + 1);
            }
            if (editable) {
                Paint.edge(g, x, y, CELL, CELL, 1, 0x8800FF00);
                if (over) tooltip = cell;
            } else {
                Paint.fill(g, x, y, CELL, CELL, 0xB0000000);
                Paint.edge(g, x + 1, y + 1, CELL - 2, CELL - 2, 1, 0x55FF0000);
            }
        }
        if (tooltip != null) g.setTooltipForNextFrame(font, stack(tooltip.slot()), mouseX, mouseY);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT || minecraft.player == null) return false;
        for (Cell cell : cells) {
            if (!Paint.inside(event.x(), event.y(), cell.x(), cell.y(), CELL, CELL)) continue;
            ItemStack stack = stack(cell.slot());
            if (configurable(stack)) {
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1F));
                minecraft.gui.setScreen(new ConfigureToolScreen(this, cell.slot()));
            } else if (!stack.isEmpty()) {
                minecraft.player.sendSystemMessage(Component.translatable("chat.toolConfig.thatItemNotConfigurable.msg").withStyle(ChatFormatting.DARK_RED));
            }
            return true;
        }
        return false;
    }
    @Override public boolean keyPressed(KeyEvent event) {
        if (super.keyPressed(event)) return true;
        if (minecraft.options.keyInventory.matches(event)) { onClose(); return true; }
        return false;
    }
}
