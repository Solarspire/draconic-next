package net.solarspire.draconicnext.common.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** Button looks used across the mod. */
public final class Skins {
    private Skins() {}
    private static final Identifier SPRITE = Identifier.withDefaultNamespace("widget/button");
    private static final Identifier SPRITE_OFF = Identifier.withDefaultNamespace("widget/button_disabled");
    private static final Identifier SPRITE_LIT = Identifier.withDefaultNamespace("widget/button_highlighted");
    private static final Button.Skin VANILLA = (g, button, hovered) -> {
        Identifier sprite = button.disabled ? SPRITE_OFF : button.lit(hovered) ? SPRITE_LIT : SPRITE;
        g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, button.getX(), button.getY(), button.getWidth(), button.getHeight());
    };

    /** The vanilla stone button sprite (stretched to any size). */
    public static Button.Skin vanilla() { return VANILLA; }
    /** Black fill with a grey edge that lightens on hover. */
    public static Solid solid() { return new Solid(0xFF000000, 0xFF555555, 0xFF777777); }
    public static Solid solid(int fill, int edge, int edgeHover) { return new Solid(fill, edge, edgeHover); }
    /** Like {@link #solid} with white, unshadowed, true-centred text (the HUD and tool config buttons). */
    public static Solid outlined(int fill, int edge, int edgeHover) {
        return new Solid(fill, edge, edgeHover) {
            @Override public void label(GuiGraphicsExtractor g, Button button, String text, boolean hovered) {
                int colour = button.customTextColour() ? button.textColour(hovered) : 0xFFFFFF;
                Paint.centred(g, text, button.getX() + button.getWidth() / 2, button.getY() + button.getHeight() / 2 - Paint.font().lineHeight / 2, colour, false);
            }
        };
    }
    /** The purple-edged, translucent button of the tool configuration and HUD layout screens. */
    public static Solid violet() { return outlined(0x88000000, 0xFF440066, 0xFF009900); }
    /** A solid button whose label reads bottom to top. */
    public static Solid vertical(int fill, int edge, int edgeHover) {
        return new Solid(fill, edge, edgeHover) {
            @Override public void label(GuiGraphicsExtractor g, Button button, String text, boolean hovered) {
                Paint.turned(g, text, button.getX() + button.getWidth() / 2F, button.getY() + button.getHeight() / 2F, true, button.textColour(hovered), true);
            }
        };
    }

    /** A filled rectangle with a 1px edge; subclasses may compute colours from the button state. */
    public static class Solid implements Button.Skin {
        public int fill, edge, edgeHover;
        public Solid(int fill, int edge, int edgeHover) { this.fill = fill; this.edge = edge; this.edgeHover = edgeHover; }
        public int fill(Button button, boolean hovered) { return fill; }
        public int edge(Button button, boolean hovered) { return hovered ? edgeHover : edge; }
        @Override public void frame(GuiGraphicsExtractor g, Button button, boolean hovered) {
            Paint.box(g, button.getX(), button.getY(), button.getWidth(), button.getHeight(), fill(button, hovered), edge(button, hovered));
        }
    }
}
