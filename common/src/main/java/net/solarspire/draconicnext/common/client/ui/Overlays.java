package net.solarspire.draconicnext.common.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import java.util.ArrayDeque;
import java.util.Deque;

/** The overlay stack of a screen. Only the top overlay receives input; all are drawn bottom to top. */
public final class Overlays {
    private final Deque<Overlay> stack = new ArrayDeque<>();

    public <O extends Overlay> O open(O overlay) {
        overlay.host = this;
        stack.push(overlay);
        return overlay;
    }
    /** Replaces whatever is open. */
    public <O extends Overlay> O openOnly(O overlay) { closeAll(); return open(overlay); }
    public void close(Overlay overlay) {
        if (stack.remove(overlay)) overlay.closed();
    }
    public void closeAll() { while (!stack.isEmpty()) close(stack.peek()); }
    public boolean isOpen() { return !stack.isEmpty(); }
    public Overlay top() { return stack.peek(); }
    /** True when an overlay lies under the pointer (screens hide their own tooltips there). */
    public boolean covers(double mouseX, double mouseY) {
        for (Overlay overlay : stack) if (overlay.covers(mouseX, mouseY)) return true;
        return false;
    }

    public void paint(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        if (stack.isEmpty()) return;
        var order = stack.descendingIterator();
        while (order.hasNext()) {
            g.nextStratum();
            order.next().render(g, mouseX, mouseY, partialTick);
        }
    }
    public void tick() { for (Overlay overlay : stack.toArray(Overlay[]::new)) overlay.tickAll(); }
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) { Overlay top = top(); return top != null && top.mouseClicked(event, doubleClick); }
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) { Overlay top = top(); return top != null && top.drag(event, dx, dy); }
    public boolean mouseReleased(MouseButtonEvent event) { Overlay top = top(); return top != null && top.release(event); }
    public boolean mouseScrolled(double mouseX, double mouseY, double notches) { Overlay top = top(); return top != null && top.scroll(mouseX, mouseY, notches); }
    public boolean keyPressed(KeyEvent event) { Overlay top = top(); return top != null && top.key(event); }
    public boolean charTyped(CharacterEvent event) { Overlay top = top(); return top != null && top.typed(event); }
}
