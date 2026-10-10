package net.solarspire.draconicnext.common.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import java.util.function.IntConsumer;

/**
 * Full-spectrum colour picker overlay (140x120): a saturation/brightness square for the chosen hue, a hue strip, a
 * preview, preset swatches, a hex field for those who want one, an optional "Default" and "Done". No numbers are
 * needed: click or drag anywhere in the square and strip. Every change is reported live through {@code onChange};
 * {@code -1} stands for the caller's default colour.
 */
public final class ColourPicker extends Overlay {
    public static final int WIDTH = 140, HEIGHT = 120;
    private static final int SQUARE_W = 96, SQUARE_H = 64, HUE_W = 10, GAP = 4;
    private static final int[] PRESETS = {0x8C4DFF, 0x3D6BFF, 0x2EDDFF, 0x3DFF7A, 0xFFE03D, 0xFF8C26, 0xFF3355, 0xFFFFFF};
    private final IntConsumer onChange;
    private final int fallback;
    private final TextInput hex;
    /** Hue, saturation and value, each 0..1. */
    private float hue, saturation, value;
    /** The picked colour, or -1 for the default. */
    private int colour;
    /** 1 while dragging in the square, 2 in the hue strip. */
    private int dragging;
    private boolean echo;

    /**
     * @param colour   the current colour, or -1 for the default
     * @param fallback the colour the default looks like (where the picker starts when the default is set)
     * @param allowDefault whether to offer a "Default" button
     */
    public ColourPicker(int x, int y, int colour, int fallback, boolean allowDefault, IntConsumer onChange) {
        super(x, y, WIDTH, HEIGHT);
        this.onChange = onChange;
        this.fallback = fallback & 0xFFFFFF;
        this.colour = colour < 0 ? -1 : colour & 0xFFFFFF;
        loadHsv(this.colour < 0 ? this.fallback : this.colour);
        int rowY = y + GAP + SQUARE_H + GAP + 12 + GAP;
        hex = new TextInput(x + GAP, rowY, 52, 12, true).maxLength(7).accept(text -> text.matches("#?[0-9a-fA-F]{0,6}"));
        showHex();
        hex.setResponder(this::hexEdited);
        int buttonY = rowY + 12 + GAP;
        if (allowDefault) {
            button(Button.solid(x + GAP, buttonY, 64, 12, Fmt.tr("gui.draconicnext.colour_picker.default")).onPress(() -> {
                this.colour = -1;
                loadHsv(this.fallback);
                showHex();
                onChange.accept(-1);
            }));
        }
        button(Button.solid(x + WIDTH - GAP - 64, buttonY, 64, 12, Fmt.tr("gui.draconicnext.colour_picker.done")).onPress(this::close));
    }

    // region colour maths

    /** RGB (0xRRGGBB) of a hue, saturation and value, each 0..1. */
    public static int hsv(float h, float s, float v) {
        float hh = (h - (float) Math.floor(h)) * 6;
        int sector = (int) hh % 6;
        float f = hh - (int) hh, p = v * (1 - s), q = v * (1 - s * f), t = v * (1 - s * (1 - f));
        float r, g, b;
        switch (sector) {
            case 0 -> { r = v; g = t; b = p; }
            case 1 -> { r = q; g = v; b = p; }
            case 2 -> { r = p; g = v; b = t; }
            case 3 -> { r = p; g = q; b = v; }
            case 4 -> { r = t; g = p; b = v; }
            default -> { r = v; g = p; b = q; }
        }
        return Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255);
    }
    private void loadHsv(int rgb) {
        float r = (rgb >> 16 & 0xFF) / 255F, g = (rgb >> 8 & 0xFF) / 255F, b = (rgb & 0xFF) / 255F;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), delta = max - min;
        value = max;
        saturation = max <= 0 ? 0 : delta / max;
        // Grey keeps the hue it had, so dragging back out of the grey axis returns to the same colour.
        if (delta <= 0) return;
        float h = max == r ? (g - b) / delta : max == g ? 2 + (b - r) / delta : 4 + (r - g) / delta;
        hue = (h / 6 + 1) % 1;
    }
    private void pickHsv() {
        colour = hsv(hue, saturation, value);
        showHex();
        onChange.accept(colour);
    }

    // endregion
    // region input

    private int squareX() { return x + GAP; }
    private int squareY() { return y + GAP; }
    private int hueX() { return squareX() + SQUARE_W + GAP; }
    private int previewX() { return hueX() + HUE_W + GAP; }
    private int presetY() { return squareY() + SQUARE_H + GAP; }
    private int presetX(int i) { return x + GAP + i * 16; }

    private void showHex() {
        echo = true;
        hex.setValue(colour < 0 ? "" : String.format("#%06X", colour));
        echo = false;
    }
    private void hexEdited(String text) {
        if (echo) return;
        String digits = text.startsWith("#") ? text.substring(1) : text;
        if (digits.length() != 6) return;
        colour = Integer.parseInt(digits, 16);
        loadHsv(colour);
        onChange.accept(colour);
    }
    private void dragTo(double mouseX, double mouseY) {
        if (dragging == 1) {
            saturation = (float) Math.clamp((mouseX - squareX()) / (SQUARE_W - 1), 0, 1);
            value = 1 - (float) Math.clamp((mouseY - squareY()) / (SQUARE_H - 1), 0, 1);
        } else if (dragging == 2) {
            hue = (float) Math.clamp((mouseY - squareY()) / (SQUARE_H - 1), 0, 0.9999);
        } else return;
        pickHsv();
    }
    @Override protected boolean click(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        boolean inField = hex.isMouseOver(mx, my);
        hex.setFocused(inField);
        if (inField) { hex.mouseClicked(event, doubleClick); return true; }
        if (Paint.inside(mx, my, squareX(), squareY(), SQUARE_W, SQUARE_H)) dragging = 1;
        else if (Paint.inside(mx, my, hueX(), squareY(), HUE_W, SQUARE_H)) dragging = 2;
        if (dragging != 0) { dragTo(mx, my); return true; }
        for (int i = 0; i < PRESETS.length; i++) {
            if (!Paint.inside(mx, my, presetX(i), presetY(), 12, 12)) continue;
            colour = PRESETS[i];
            loadHsv(colour);
            showHex();
            onChange.accept(colour);
            return true;
        }
        return false;
    }
    @Override public boolean drag(MouseButtonEvent event, double dx, double dy) {
        if (dragging == 0) return false;
        dragTo(event.x(), event.y());
        return true;
    }
    @Override public boolean release(MouseButtonEvent event) {
        boolean was = dragging != 0;
        dragging = 0;
        return was;
    }
    @Override public boolean scroll(double mouseX, double mouseY, double notches) {
        if (notches != 0 && Paint.inside(mouseX, mouseY, hueX(), squareY(), HUE_W, SQUARE_H)) {
            hue = (float) ((hue + (notches > 0 ? -0.01 : 0.01) + 1) % 1);
            pickHsv();
            return true;
        }
        return covers(mouseX, mouseY);
    }
    @Override public boolean key(KeyEvent event) {
        return hex.isFocused() && !event.isEscape() && (hex.keyPressed(event) || hex.canConsumeInput());
    }
    @Override public boolean typed(CharacterEvent event) { return hex.isFocused() && hex.charTyped(event); }

    // endregion
    // region paint

    @Override protected void paint(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        Paint.box(g, x, y, width, height, 0xFF1A1A22, 0xFF6E5AA8);
        // Saturation left to right, brightness top to bottom, for the chosen hue.
        for (int column = 0; column < SQUARE_W; column++) {
            int top = 0xFF000000 | hsv(hue, column / (float) (SQUARE_W - 1), 1);
            Paint.gradient(g, squareX() + column, squareY(), 1, SQUARE_H, top, 0xFF000000);
        }
        Paint.edge(g, squareX() - 1, squareY() - 1, SQUARE_W + 2, SQUARE_H + 2, 1, 0xFF000000);
        int knobX = squareX() + Math.round(saturation * (SQUARE_W - 1)), knobY = squareY() + Math.round((1 - value) * (SQUARE_H - 1));
        Paint.edge(g, knobX - 2, knobY - 2, 5, 5, 1, value > 0.6F && saturation < 0.4F ? 0xFF000000 : 0xFFFFFFFF);
        // Every hue, top to bottom.
        for (int row = 0; row < SQUARE_H; row++) Paint.fill(g, hueX(), squareY() + row, HUE_W, 1, 0xFF000000 | hsv(row / (float) SQUARE_H, 1, 1));
        Paint.edge(g, hueX() - 1, squareY() - 1, HUE_W + 2, SQUARE_H + 2, 1, 0xFF000000);
        int hueY = squareY() + Math.round(hue * (SQUARE_H - 1));
        Paint.edge(g, hueX() - 2, hueY - 1, HUE_W + 4, 3, 1, 0xFFFFFFFF);
        // Preview: the picked colour, or the default with its label.
        int previewW = x + width - GAP - previewX();
        int shown = colour < 0 ? fallback : colour;
        Paint.box(g, previewX(), squareY(), previewW, SQUARE_H, 0xFF000000 | shown, 0xFF000000);
        if (colour < 0) Paint.turned(g, Fmt.tr("gui.draconicnext.colour_picker.default"), previewX() + previewW / 2F, squareY() + SQUARE_H / 2F, true, 0xFFFFFFFF, true);
        for (int i = 0; i < PRESETS.length; i++) {
            boolean picked = colour == PRESETS[i];
            Paint.box(g, presetX(i), presetY(), 12, 12, 0xFF000000 | PRESETS[i], picked ? 0xFFFFFFFF : 0xFF000000);
        }
        hex.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    // endregion
}
