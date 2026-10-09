package net.solarspire.draconicnext.common.client.ui;

/**
 * Scroll position of a list in pixels. The wheel moves {@link #step} pixels per notch (a page with shift); the offset
 * always stays within {@code 0..content - viewport}.
 */
public final class Scroller {
    private int content, viewport, step = 36;
    private double offset;

    public Scroller(int viewport) { this.viewport = viewport; }

    /** Sets the content height and wheel step (usually three rows). */
    public Scroller content(int content, int step) {
        this.content = Math.max(0, content);
        this.step = Math.max(1, step);
        clamp();
        return this;
    }
    public Scroller viewport(int viewport) { this.viewport = Math.max(1, viewport); clamp(); return this; }
    public int contentHeight() { return content; }
    public int viewport() { return viewport; }
    public int range() { return Math.max(0, content - viewport); }
    public boolean scrollable() { return range() > 0; }
    /** Pixels the content is moved up. */
    public int offset() { return (int) Math.round(offset); }
    /** 0 at the top, 1 at the bottom. */
    public double fraction() { return range() == 0 ? 0 : offset / range(); }
    public void fraction(double fraction) { offset = fraction * range(); clamp(); }
    public void scrollTo(double pixels) { offset = pixels; clamp(); }
    public void scrollBy(double pixels) { scrollTo(offset + pixels); }
    /** Makes the band {@code top..top + height} (content pixels) visible. */
    public void reveal(int top, int height) {
        if (top < offset) scrollTo(top);
        else if (top + height > offset + viewport) scrollTo(top + height - viewport);
    }
    /** Wheel input; returns false when there is nothing to scroll. */
    public boolean wheel(double notches, boolean page) {
        if (!scrollable() || notches == 0) return false;
        scrollBy(-Math.signum(notches) * (page ? Math.max(step, viewport - step) : step));
        return true;
    }
    private void clamp() { offset = Math.clamp(offset, 0, range()); }
}
