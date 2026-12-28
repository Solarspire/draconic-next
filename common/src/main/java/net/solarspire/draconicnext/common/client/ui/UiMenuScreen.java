package net.solarspire.draconicnext.common.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import java.util.Optional;

/**
 * Base of the container screens. Subclasses paint in two passes with absolute coordinates: {@link #paintBack} under
 * widgets, slots and items, {@link #paintFront} above them. {@link #hints} and {@link #overlays} are drawn and fed input
 * automatically; {@link #refresh} runs every client tick after the buttons and hints have been ticked.
 */
public abstract class UiMenuScreen<M extends AbstractContainerMenu> extends AbstractContainerScreen<M> {
    protected final Hints hints = new Hints();
    protected final Overlays overlays = new Overlays();
    /** Client ticks since the screen opened. */
    protected int ticks;
    /** True while the pointer is over an open overlay, set at the start of each frame. */
    private boolean overlayCovered;

    protected UiMenuScreen(M menu, Inventory inventory, Component title, int width, int height) {
        super(menu, inventory, title, width, height);
    }

    protected abstract void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick);
    protected void paintFront(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {}
    protected void refresh() {}

    @Override protected void init() {
        super.init();
        hints.clear();
        overlays.closeAll();
    }
    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        overlayCovered = overlays.covers(g.mouseX(), g.mouseY());
        paintBack(g, g.mouseX(), g.mouseY(), g.partialTicks());
    }
    @Override public void extractContents(GuiGraphicsExtractor g) {
        super.extractContents(g);
        int mouseX = g.mouseX(), mouseY = g.mouseY();
        float partialTick = g.partialTicks();
        paintFront(g, mouseX, mouseY, partialTick);
        overlays.paint(g, mouseX, mouseY, partialTick);
        hints.paint(g, mouseX, mouseY, !overlays.isOpen());
    }
    @Override protected void extractLabels(GuiGraphicsExtractor g) {}
    /** Vanilla slot widgets, except that a slot under an open overlay shows no tooltip. */
    @Override protected void updateSlotWidgets() {
        var vanilla = SlotWidget.defaultTooltip(minecraft);
        setSlotWidgets(menu.slots.stream().map(slot -> new SlotWidget(slot, minecraft, imageWidth, leftPos, topPos, new SlotWidget.TooltipProvider() {
            @Override public Tooltip forFilledSlot(Slot slot, ItemStack contents) { return vanilla.forFilledSlot(slot, contents); }
            @Override public @Nullable Tooltip forSlot(Slot slot) { return overlayCovered ? null : SlotWidget.TooltipProvider.super.forSlot(slot); }
        })).toList());
    }
    @Override protected void containerTick() {
        super.containerTick();
        ticks++;
        for (var child : children()) if (child instanceof Button button) button.tick();
        hints.tick();
        overlays.tick();
        refresh();
    }
    @Override public boolean isPauseScreen() { return false; }

    // region input

    /**
     * Buttons and fields get the pointer before the slots. A slot group covers the whole rectangle around its slots, also
     * where they are hidden or far apart, and would swallow the clicks of every button inside it.
     */
    @Override public Optional<GuiEventListener> getChildAt(double x, double y) {
        for (GuiEventListener child : children()) if (!(child instanceof SlotGroup) && child.isMouseOver(x, y)) return Optional.of(child);
        return super.getChildAt(x, y);
    }
    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return overlays.mouseClicked(event, doubleClick) || super.mouseClicked(event, doubleClick);
    }
    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        return overlays.mouseDragged(event, dx, dy) || super.mouseDragged(event, dx, dy);
    }
    @Override public boolean mouseReleased(MouseButtonEvent event) {
        return overlays.mouseReleased(event) || super.mouseReleased(event);
    }
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return overlays.mouseScrolled(mouseX, mouseY, scrollY) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
    /** A focused text field takes every key except escape, so typing never closes the screen. */
    @Override public boolean keyPressed(KeyEvent event) {
        if (overlays.keyPressed(event)) return true;
        if (getFocused() instanceof EditBox box && box.isVisible() && box.canConsumeInput() && !event.isEscape()) {
            box.keyPressed(event);
            return true;
        }
        return super.keyPressed(event);
    }
    @Override public boolean charTyped(CharacterEvent event) { return overlays.charTyped(event) || super.charTyped(event); }

    // endregion
    // region helpers

    /** Pointer test against a rectangle given relative to the panel origin. */
    protected boolean over(int x, int y, int width, int height, double mouseX, double mouseY) {
        return Paint.inside(mouseX, mouseY, leftPos + x, topPos + y, width, height);
    }
    /**
     * Screen rectangles {x, y, width, height} drawn outside the panel (sliding side panels); recipe viewers keep their
     * overlays clear of them.
     */
    public java.util.List<int[]> extraAreas() { return java.util.List.of(); }
    /** Sends a menu button id ({@code clickMenuButton}) to the server. */
    protected void sendButton(int id) {
        if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    // endregion
}
