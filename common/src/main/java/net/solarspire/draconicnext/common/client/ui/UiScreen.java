package net.solarspire.draconicnext.common.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Base of the menu-less screens: {@link #paintBack} under the widgets, {@link #paintFront} above them, with
 * {@link #hints}, {@link #overlays}, a tick counter and {@link #refresh} as in {@link UiMenuScreen}. Does not pause.
 */
public abstract class UiScreen extends Screen {
    protected final Hints hints = new Hints();
    protected final Overlays overlays = new Overlays();
    protected int ticks;

    protected UiScreen(Component title) { super(title); }

    protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {}
    protected void paintFront(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {}
    protected void refresh() {}

    @Override protected void rebuildWidgets() {
        hints.clear();
        overlays.closeAll();
        super.rebuildWidgets();
    }
    @Override public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        paintBack(g, mouseX, mouseY, partialTick);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        paintFront(g, mouseX, mouseY, partialTick);
        overlays.paint(g, mouseX, mouseY, partialTick);
        hints.paint(g, mouseX, mouseY, !overlays.isOpen());
    }
    @Override public void tick() {
        super.tick();
        ticks++;
        for (var child : children()) if (child instanceof Button button) button.tick();
        hints.tick();
        overlays.tick();
        refresh();
    }
    @Override public boolean isPauseScreen() { return false; }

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
    @Override public boolean keyPressed(KeyEvent event) {
        if (overlays.keyPressed(event)) return true;
        if (getFocused() instanceof EditBox box && box.isVisible() && box.canConsumeInput() && !event.isEscape() && box.keyPressed(event)) return true;
        return super.keyPressed(event);
    }
    @Override public boolean charTyped(CharacterEvent event) { return overlays.charTyped(event) || super.charTyped(event); }
}
