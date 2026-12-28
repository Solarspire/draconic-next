package net.solarspire.draconicnext.common.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

/**
 * Vertical scroll bar for a {@link Scroller}: a framed track with a handle sized by the visible share of the content.
 * Clicking the track centres the handle on the pointer; dragging moves it. Without anything to scroll the bar hides,
 * unless {@link #keepTrack} is set (then the empty track stays).
 */
public class ScrollTrack extends AbstractWidget {
    public int back = 0xFF000000, edge = 0xFFFFFFFF, handle = 0xFF777777;
    public boolean keepTrack;
    private final Scroller scroller;
    private double grabOffset = -1;

    public ScrollTrack(int x, int y, int width, int height, Scroller scroller) {
        super(x, y, width, height, Component.empty());
        this.scroller = scroller;
    }
    public ScrollTrack colours(int back, int edge, int handle) { this.back = back; this.edge = edge; this.handle = handle; return this; }
    public Scroller scroller() { return scroller; }
    /** Visible when there is something to scroll (or the track is kept). */
    public boolean shown() { return visible && (keepTrack || scroller.scrollable()); }

    private int inner() { return height - 2; }
    private int handleSize() {
        if (!scroller.scrollable()) return inner();
        return Math.max(4, (int) ((long) inner() * scroller.viewport() / Math.max(1, scroller.contentHeight())));
    }
    private int handleTop() { return getY() + 1 + (int) Math.round(scroller.fraction() * (inner() - handleSize())); }

    @Override protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY();
        float partialTick = g.partialTicks();
        if (!shown()) return;
        Paint.box(g, getX(), getY(), width, height, back, edge);
        if (scroller.scrollable()) Paint.fill(g, getX() + 1, handleTop(), width - 2, handleSize(), handle);
    }
    @Override public boolean isMouseOver(double mouseX, double mouseY) { return shown() && super.isMouseOver(mouseX, mouseY); }
    @Override public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (!scroller.scrollable()) return;
        int top = handleTop(), size = handleSize();
        grabOffset = event.y() >= top && event.y() < top + size ? event.y() - top : size / 2D;
        follow(event.y());
    }
    @Override protected void onDrag(MouseButtonEvent event, double dx, double dy) { if (grabOffset >= 0) follow(event.y()); }
    @Override public void onRelease(MouseButtonEvent event) { grabOffset = -1; }
    private void follow(double mouseY) {
        int travel = inner() - handleSize();
        if (travel > 0) scroller.fraction((mouseY - grabOffset - getY() - 1) / travel);
    }
    @Override public void playDownSound(SoundManager sounds) {}
    @Override protected void updateWidgetNarration(NarrationElementOutput output) {}
}
