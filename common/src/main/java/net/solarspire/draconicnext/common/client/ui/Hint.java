package net.solarspire.draconicnext.common.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Hover help for a rectangle: it shows once the pointer has rested on the area for {@link #delay} client ticks and the
 * enable condition holds. Lines may carry section-sign formatting. A {@link Hints} set ticks and draws hints.
 */
public final class Hint {
    public int x, y, width, height;
    private int delay = 10;
    private final Supplier<List<Component>> lines;
    private BooleanSupplier enabled = () -> true;
    private int rest;
    private boolean over;

    public Hint(int x, int y, int width, int height, Supplier<List<Component>> lines) {
        this.x = x; this.y = y; this.width = width; this.height = height; this.lines = lines;
    }
    /** Fixed lines; strings may use section-sign codes. */
    public static Hint text(int x, int y, int width, int height, String... lines) {
        List<Component> list = new ArrayList<>(lines.length);
        for (String line : lines) list.add(Component.literal(line));
        return new Hint(x, y, width, height, () -> list);
    }
    /** Lines computed when shown. */
    public static Hint strings(int x, int y, int width, int height, Supplier<List<String>> lines) {
        return new Hint(x, y, width, height, () -> {
            List<String> strings = lines.get();
            if (strings == null) return null;
            List<Component> list = new ArrayList<>(strings.size());
            for (String line : strings) list.add(Component.literal(line));
            return list;
        });
    }
    public Hint delay(int ticks) { delay = ticks; return this; }
    public Hint when(BooleanSupplier enabled) { this.enabled = enabled; return this; }
    public void place(int x, int y) { this.x = x; this.y = y; }

    void tick() { rest = over ? rest + 1 : 0; }
    /** Updates the hover state; draws and returns true when this hint is showing. */
    boolean paint(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean allowed) {
        over = allowed && enabled.getAsBoolean() && Paint.inside(mouseX, mouseY, x, y, width, height);
        if (!over || rest < delay) return false;
        List<Component> text = lines.get();
        if (text == null || text.isEmpty()) return false;
        show(g, text, mouseX, mouseY);
        return true;
    }

    /**
     * Queues a tooltip. It is wrapped only when it fits on neither side of the pointer, to the wider of the two sides.
     */
    public static void show(GuiGraphicsExtractor g, List<Component> lines, int mouseX, int mouseY) {
        var font = Paint.font();
        int screen = g.guiWidth(), widest = 0;
        for (Component line : lines) widest = Math.max(widest, font.width(line));
        boolean fitsRight = mouseX + 16 + widest <= screen, fitsLeft = mouseX - 16 - widest >= 4;
        if (fitsRight || fitsLeft) {
            g.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
            return;
        }
        int wrap = Math.max(10, Math.max(mouseX - 20, screen - mouseX - 16));
        List<FormattedCharSequence> wrapped = new ArrayList<>();
        for (Component line : lines) {
            if (line.getString().isEmpty()) wrapped.add(FormattedCharSequence.EMPTY);
            else wrapped.addAll(font.split(line, wrap));
        }
        g.setTooltipForNextFrame(font, wrapped, mouseX, mouseY);
    }
    public static void showStrings(GuiGraphicsExtractor g, List<String> lines, int mouseX, int mouseY) {
        List<Component> list = new ArrayList<>(lines.size());
        for (String line : lines) list.add(Component.literal(line));
        show(g, list, mouseX, mouseY);
    }
}
