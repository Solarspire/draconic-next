package net.solarspire.draconicnext.common.client.ui;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import java.util.List;

/** The shared Draconic panel art: grey panels, slot wells and the red energy gauge. */
public final class Chrome {
    private Chrome() {}
    public static final Sheet PANEL = Sheet.gui("bc/base_gui");
    public static final Sheet WIDGETS = Sheet.gui("bc/bc_widgets");
    public static final Sheet GAUGE = Sheet.gui("bc/energy_gui");
    public static final Sheet FRAMES = Sheet.gui("bc/modular_gui");
    /** Width of the energy gauge. */
    public static final int GAUGE_WIDTH = 14;
    private static final int CORNER = 4;

    /** The grey, dark-red edged panel at any size up to 256x256: corners and edges from the sheet's border. */
    public static void panel(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        int inner = width - CORNER * 2, innerH = height - CORNER * 2, far = 256 - CORNER;
        PANEL.draw(g, x, y, 0, 0, CORNER, CORNER);
        PANEL.draw(g, x + CORNER, y, CORNER, 0, inner, CORNER);
        PANEL.draw(g, x + width - CORNER, y, far, 0, CORNER, CORNER);
        PANEL.draw(g, x, y + CORNER, 0, CORNER, CORNER, innerH);
        PANEL.draw(g, x + CORNER, y + CORNER, CORNER, CORNER, inner, innerH);
        PANEL.draw(g, x + width - CORNER, y + CORNER, far, CORNER, CORNER, innerH);
        PANEL.draw(g, x, y + height - CORNER, 0, far, CORNER, CORNER);
        PANEL.draw(g, x + CORNER, y + height - CORNER, CORNER, far, inner, CORNER);
        PANEL.draw(g, x + width - CORNER, y + height - CORNER, far, far, CORNER, CORNER);
    }
    /** One 18x18 slot well. */
    public static void slot(GuiGraphicsExtractor g, int x, int y) { WIDGETS.draw(g, x, y, 138, 0, 18, 18); }
    /** The 3x9 inventory wells with the hotbar row 58px below the first row. */
    public static void inventory(GuiGraphicsExtractor g, int x, int y) {
        for (int index = 0; index < 36; index++) {
            int row = index / 9;
            slot(g, x + index % 9 * 18, row < 3 ? y + row * 18 : y + 58);
        }
    }
    /** {@link #inventory} centred on {@code centreX}. */
    public static void inventoryCentred(GuiGraphicsExtractor g, int centreX, int y) { inventory(g, centreX - 81, y); }
    /** The thin frame slot, scaled to the given size. */
    public static void frameSlot(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        FRAMES.stretch(g, x, y, width, height, 0, 0, 18, 18);
    }

    /**
     * The red energy gauge, {@link #GAUGE_WIDTH} wide and {@code length} long, filled to {@code fraction} from the
     * bottom (vertical) or from the left (horizontal).
     */
    public static void gauge(GuiGraphicsExtractor g, int x, int y, int length, boolean horizontal, float fraction) {
        int filled = Math.round(Math.clamp(fraction, 0F, 1F) * (length - 2));
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        if (horizontal) {
            pose.translate(length, 0);
            pose.rotate((float) (Math.PI / 2));
        }
        GAUGE.draw(g, 0, 0, 0, 0, GAUGE_WIDTH, length - 1);
        GAUGE.draw(g, 0, length - 1, 0, 255, GAUGE_WIDTH, 1);
        GAUGE.draw(g, 1, length - 1 - filled, 14, length - 1 - filled, 12, filled);
        pose.popMatrix();
    }
    public static float fraction(long amount, long capacity) {
        return capacity <= 0 ? 0 : (float) Math.clamp((double) amount / (double) capacity, 0, 1);
    }
    /** Hover text of an energy gauge. */
    public static List<Component> gaugeText(long energy, long capacity) {
        return List.of(Component.literal(Fmt.LABEL + Fmt.tr("gui.de.energyStorage.txt")),
                Component.literal(Fmt.VALUE + Fmt.compact(energy) + " / " + Fmt.compact(capacity)),
                Component.literal(ChatFormatting.GRAY + "[" + Fmt.grouped(energy) + " RF]"));
    }
}
