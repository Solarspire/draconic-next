package net.solarspire.draconicnext.common.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * A modal pop-up hosted by {@link Overlays}: drawn above slots and items, sees input before the screen. Clicking outside
 * its area closes it (and the click is swallowed) unless {@link #dismissOnOutsideClick} is off; with
 * {@link #closeAfterUse} any click it handles also closes it. Buttons and hints added here belong to the overlay.
 */
public abstract class Overlay {
    public int x, y, width, height;
    public boolean dismissOnOutsideClick = true, closeAfterUse;
    protected final List<Button> buttons = new ArrayList<>();
    protected final Hints hints = new Hints();
    Overlays host;

    protected Overlay(int x, int y, int width, int height) { this.x = x; this.y = y; this.width = width; this.height = height; }

    protected <B extends Button> B button(B button) { buttons.add(button); return button; }
    public boolean covers(double mouseX, double mouseY) { return Paint.inside(mouseX, mouseY, x, y, width, height); }
    public void close() { if (host != null) host.close(this); }

    /** Background and custom content; buttons and hints are drawn afterwards. */
    protected abstract void paint(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick);
    protected void closed() {}
    protected void tick() {}
    /** A click inside the overlay ({@link #covers}) that no button took; return true when used. */
    protected boolean click(MouseButtonEvent event, boolean doubleClick) { return false; }
    public boolean drag(MouseButtonEvent event, double dx, double dy) { return false; }
    public boolean release(MouseButtonEvent event) { return false; }
    public boolean scroll(double mouseX, double mouseY, double notches) { return false; }
    public boolean key(KeyEvent event) { return false; }
    public boolean typed(CharacterEvent event) { return false; }

    final void render(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        paint(g, mouseX, mouseY, partialTick);
        for (Button button : buttons) if (button.visible) button.extractRenderState(g, mouseX, mouseY, partialTick);
        hints.paint(g, mouseX, mouseY, true);
    }
    final void tickAll() {
        for (Button button : buttons) button.tick();
        hints.tick();
        tick();
    }
    final boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        boolean inside = covers(event.x(), event.y());
        if (!inside && dismissOnOutsideClick) { close(); return true; }
        boolean used = false;
        for (Button button : List.copyOf(buttons)) if (button.mouseClicked(event, doubleClick)) { used = true; break; }
        if (!used && inside) used = click(event, doubleClick);
        if (used && closeAfterUse) close();
        return used || inside;
    }
}
