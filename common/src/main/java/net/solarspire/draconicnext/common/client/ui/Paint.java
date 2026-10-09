package net.solarspire.draconicnext.common.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import java.util.List;

/**
 * Immediate-mode drawing on a {@link GuiGraphicsExtractor}. Every shape takes {@code x, y, width, height}; colours are
 * {@code 0xAARRGGBB}. Text colours given without an alpha byte are treated as opaque, so {@code 0x00FFFF} is cyan.
 */
public final class Paint {
    private Paint() {}

    public static Font font() { return Minecraft.getInstance().font; }

    // region colour

    /** Adds full alpha to colours written as plain {@code 0xRRGGBB}. */
    public static int solid(int colour) { return (colour >>> 24) == 0 ? colour | 0xFF000000 : colour; }
    /** Replaces the alpha byte with {@code alpha} (0..1). */
    public static int alpha(int colour, float alpha) {
        return Math.clamp(Math.round(alpha * 255F), 0, 255) << 24 | colour & 0xFFFFFF;
    }
    /** Scales the existing alpha byte by {@code factor} (0..1). */
    public static int fade(int colour, float factor) {
        return Math.clamp(Math.round((colour >>> 24) * factor), 0, 255) << 24 | colour & 0xFFFFFF;
    }
    /** Raises each of R, G and B by {@code amount}, saturating; alpha is kept. */
    public static int lighten(int colour, int amount) { return shiftChannels(colour, amount); }
    /** Lowers each of R, G and B by {@code amount}, saturating; alpha is kept. */
    public static int darken(int colour, int amount) { return shiftChannels(colour, -amount); }
    private static int shiftChannels(int colour, int amount) {
        int r = Math.clamp((colour >> 16 & 0xFF) + amount, 0, 255);
        int g = Math.clamp((colour >> 8 & 0xFF) + amount, 0, 255);
        int b = Math.clamp((colour & 0xFF) + amount, 0, 255);
        return colour & 0xFF000000 | r << 16 | g << 8 | b;
    }

    // endregion
    // region shapes

    public static boolean inside(double px, double py, int x, int y, int width, int height) {
        return px >= x && py >= y && px < x + width && py < y + height;
    }
    public static void fill(GuiGraphicsExtractor g, int x, int y, int width, int height, int colour) {
        if (width > 0 && height > 0) g.fill(x, y, x + width, y + height, colour);
    }
    /** Sub-pixel fill: a 1x1 quad scaled into place (for hairline accents). */
    public static void fill(GuiGraphicsExtractor g, double x, double y, double width, double height, int colour) {
        if (width <= 0 || height <= 0) return;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate((float) x, (float) y);
        pose.scale((float) width, (float) height);
        g.fill(0, 0, 1, 1, colour);
        pose.popMatrix();
    }
    /** Only the edge of a rectangle, {@code thickness} pixels wide. */
    public static void edge(GuiGraphicsExtractor g, int x, int y, int width, int height, int thickness, int colour) {
        fill(g, x, y, width, thickness, colour);
        fill(g, x, y + height - thickness, width, thickness, colour);
        fill(g, x, y + thickness, thickness, height - thickness * 2, colour);
        fill(g, x + width - thickness, y + thickness, thickness, height - thickness * 2, colour);
    }
    /** A filled rectangle with a 1px edge. */
    public static void box(GuiGraphicsExtractor g, int x, int y, int width, int height, int fill, int edge) {
        box(g, x, y, width, height, 1, fill, edge);
    }
    public static void box(GuiGraphicsExtractor g, int x, int y, int width, int height, int thickness, int fill, int edge) {
        fill(g, x + thickness, y + thickness, width - thickness * 2, height - thickness * 2, fill);
        edge(g, x, y, width, height, thickness, edge);
    }
    /** Sub-pixel variant of {@link #box}. */
    public static void box(GuiGraphicsExtractor g, double x, double y, double width, double height, double thickness, int fill, int edge) {
        fill(g, x + thickness, y + thickness, width - thickness * 2, height - thickness * 2, fill);
        fill(g, x, y, width, thickness, edge);
        fill(g, x, y + height - thickness, width, thickness, edge);
        fill(g, x, y + thickness, thickness, height - thickness * 2, edge);
        fill(g, x + width - thickness, y + thickness, thickness, height - thickness * 2, edge);
    }
    public static void gradient(GuiGraphicsExtractor g, int x, int y, int width, int height, int top, int bottom) {
        if (width > 0 && height > 0) g.fillGradient(x, y, x + width, y + height, top, bottom);
    }
    /** A one pixel line between two points, drawn as a rotated fill. */
    public static void line(GuiGraphicsExtractor g, float x0, float y0, float x1, float y1, int colour) {
        float dx = x1 - x0, dy = y1 - y0;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        if (length < 0.5F) return;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x0, y0);
        pose.rotate((float) Math.atan2(dy, dx));
        g.fill(0, 0, Math.round(length), 1, colour);
        pose.popMatrix();
    }
    public static void item(GuiGraphicsExtractor g, ItemStack stack, int x, int y) {
        if (!stack.isEmpty()) g.item(stack, x, y);
    }
    /** An item icon drawn {@code scale} times larger with its top left corner at (x, y). */
    public static void item(GuiGraphicsExtractor g, ItemStack stack, int x, int y, float scale) {
        if (stack.isEmpty()) return;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(scale, scale);
        g.item(stack, 0, 0);
        pose.popMatrix();
    }

    // endregion
    // region text

    public static int width(String text) { return font().width(text); }
    public static int width(FormattedText text) { return font().width(text); }

    /** Draws a string and returns the x just after it. */
    public static int text(GuiGraphicsExtractor g, String text, int x, int y, int colour, boolean shadow) {
        g.text(font(), text, x, y, solid(colour), shadow);
        return x + font().width(text);
    }
    public static void text(GuiGraphicsExtractor g, Component text, int x, int y, int colour, boolean shadow) {
        g.text(font(), text, x, y, solid(colour), shadow);
    }
    public static void text(GuiGraphicsExtractor g, FormattedCharSequence text, int x, int y, int colour, boolean shadow) {
        g.text(font(), text, x, y, solid(colour), shadow);
    }
    public static void centred(GuiGraphicsExtractor g, String text, int centreX, int y, int colour, boolean shadow) {
        text(g, text, centreX - font().width(text) / 2, y, colour, shadow);
    }
    public static void centred(GuiGraphicsExtractor g, Component text, int centreX, int y, int colour, boolean shadow) {
        text(g, text, centreX - font().width(text) / 2, y, colour, shadow);
    }
    public static void centred(GuiGraphicsExtractor g, FormattedCharSequence text, int centreX, int y, int colour, boolean shadow) {
        text(g, text, centreX - font().width(text) / 2, y, colour, shadow);
    }
    public static void right(GuiGraphicsExtractor g, String text, int rightX, int y, int colour, boolean shadow) {
        text(g, text, rightX - font().width(text), y, colour, shadow);
    }
    /** Lines of {@code text} wrapped to {@code width}. */
    public static List<FormattedCharSequence> wrap(FormattedText text, int width) { return font().split(text, Math.max(1, width)); }
    /** Draws wrapped lines one font line apart, left aligned or centred on {@code x}; returns the y below the last line. */
    public static int paragraph(GuiGraphicsExtractor g, FormattedText text, int x, int y, int width, int colour, boolean shadow, boolean centred) {
        for (FormattedCharSequence line : wrap(text, width)) {
            if (centred) centred(g, line, x, y, colour, shadow);
            else text(g, line, x, y, colour, shadow);
            y += font().lineHeight;
        }
        return y;
    }
    /**
     * Wrapped text vertically centred in a box: lines are {@code width - 10} wide, inset 5px (or centred) and the block
     * sits on the box's middle, keeping sub-pixel accuracy.
     */
    public static void block(GuiGraphicsExtractor g, String text, int x, int y, int width, int height, int colour, boolean shadow, boolean centred) {
        List<FormattedCharSequence> lines = wrap(Component.literal(text), width - 10);
        int lineHeight = font().lineHeight;
        float top = y + (height - lineHeight * lines.size()) / 2F;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(0, top - (int) top);
        for (int i = 0; i < lines.size(); i++) {
            FormattedCharSequence line = lines.get(i);
            int lineX = centred ? x + (width - font().width(line)) / 2 : x + 5;
            text(g, line, lineX, (int) top + i * lineHeight, colour, shadow);
        }
        pose.popMatrix();
    }
    /** Text turned a quarter: {@code upward} reads bottom to top. Centred on (cx, cy). */
    public static void turned(GuiGraphicsExtractor g, String text, float cx, float cy, boolean upward, int colour, boolean shadow) {
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx, cy);
        pose.rotate((float) (upward ? -Math.PI / 2 : Math.PI / 2));
        text(g, text, -font().width(text) / 2, -font().lineHeight / 2, colour, shadow);
        pose.popMatrix();
    }
    /** Shortens {@code text} with {@code ellipsis} so it fits in {@code width}. */
    public static String fit(String text, int width, String ellipsis) {
        if (font().width(text) <= width) return text;
        return font().plainSubstrByWidth(text, Math.max(0, width - font().width(ellipsis))) + ellipsis;
    }

    // endregion
}
