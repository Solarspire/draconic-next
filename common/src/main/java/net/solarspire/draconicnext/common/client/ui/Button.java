package net.solarspire.draconicnext.common.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * The mod's button. Appearance comes from a {@link Skin}; behaviour is configured fluently. A disabled button is drawn
 * but ignores clicks; a latch shows its {@link #pressed} state with the highlighted art. Tooltips show after the pointer
 * rests over the button for {@link #tooltipDelay} client ticks (screens built on {@link UiScreen}/{@link UiMenuScreen}
 * tick their buttons automatically).
 */
public class Button extends AbstractWidget {
    /** Draws a button's frame and label. */
    public interface Skin {
        void frame(GuiGraphicsExtractor g, Button button, boolean hovered);
        /** Default label: centred, shadowed, in the button's text colour. */
        default void label(GuiGraphicsExtractor g, Button button, String text, boolean hovered) {
            Paint.centred(g, text, button.getX() + button.getWidth() / 2, button.getY() + (button.getHeight() - 8) / 2, button.textColour(hovered), true);
        }
    }
    /** Text colours of the plain, hovered and disabled states. */
    public static final int TEXT = 0xE0E0E0, TEXT_HOVER = 0xFFFFA0, TEXT_DISABLED = 0xA0A0A0;

    private Skin skin;
    private Supplier<String> label;
    private Consumer<Button> action = button -> {};
    private Supplier<List<Component>> tooltip = () -> null;
    private IntSupplier textColour;
    public boolean disabled, latch, pressed;
    /** Shortens long labels with ".." instead of overflowing. */
    public boolean fitLabel;
    public int tooltipDelay = 10;
    private boolean anyMouseButton;
    private int restTicks, lastMouseButton;

    public Button(int x, int y, int width, int height, Skin skin, String label) {
        super(x, y, width, height, Component.literal(label));
        this.skin = skin;
        this.label = () -> label;
    }
    public static Button vanilla(int x, int y, int width, int height, String label) { return new Button(x, y, width, height, Skins.vanilla(), label); }
    public static Button solid(int x, int y, int width, int height, String label) { return new Button(x, y, width, height, Skins.solid(), label); }

    public Button skin(Skin skin) { this.skin = skin; return this; }
    public Skin skin() { return skin; }
    public Button onPress(Runnable action) { this.action = button -> action.run(); return this; }
    public Button onPress(Consumer<Button> action) { this.action = action; return this; }
    public Button label(String label) { this.label = () -> label; return this; }
    public Button label(Supplier<String> label) { this.label = label; return this; }
    public Button tooltip(Supplier<List<Component>> tooltip) { this.tooltip = tooltip; return this; }
    public Button tooltip(Component... lines) { List<Component> list = List.of(lines); this.tooltip = () -> list; return this; }
    public Button tooltipDelay(int ticks) { this.tooltipDelay = ticks; return this; }
    public Button textColour(IntSupplier colour) { this.textColour = colour; return this; }
    public Button latch() { this.latch = true; return this; }
    public Button disabled(boolean disabled) { this.disabled = disabled; return this; }
    public Button anyMouseButton() { this.anyMouseButton = true; return this; }
    public Button fitLabel() { this.fitLabel = true; return this; }

    public String label() { return label.get(); }
    /** Runs the action as if clicked (scripted use). */
    public void press() { action.accept(this); }
    /** The mouse button of the last click, one of {@code InputConstants.MOUSE_BUTTON_*}. */
    public int lastMouseButton() { return lastMouseButton; }
    public void moveTo(int x, int y) { setX(x); setY(y); }

    public int textColour(boolean hovered) {
        if (textColour != null) return textColour.getAsInt();
        return disabled ? TEXT_DISABLED : hovered ? TEXT_HOVER : TEXT;
    }
    public boolean customTextColour() { return textColour != null; }
    /** True when the art should show the highlighted state. */
    public boolean lit(boolean hovered) { return latch ? pressed : hovered; }

    /** Counts how long the pointer has rested; call once per client tick. */
    public void tick() { restTicks = visible && isHovered ? restTicks + 1 : 0; }

    @Override protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY();
        float partialTick = g.partialTicks();
        boolean hovered = isHovered;
        skin.frame(g, this, hovered);
        String text = label.get();
        if (fitLabel) text = Paint.fit(text, width - 6, "..");
        if (!text.isEmpty()) skin.label(g, this, text, hovered);
        if (hovered && restTicks >= tooltipDelay) {
            List<Component> lines = tooltip.get();
            if (lines != null && !lines.isEmpty()) g.setComponentTooltipForNextFrame(Paint.font(), lines, mouseX, mouseY);
        }
    }

    @Override public boolean isActive() { return visible && !disabled; }
    @Override protected boolean isValidClickButton(MouseButtonInfo info) { return anyMouseButton || info.button() == InputConstants.MOUSE_BUTTON_LEFT; }
    @Override public void onClick(MouseButtonEvent event, boolean doubleClick) {
        lastMouseButton = event.button();
        action.accept(this);
    }
    @Override public void playDownSound(SoundManager sounds) { sounds.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1F, 0.25F)); }
    @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
    @Override public Component getMessage() { return Component.literal(label.get()); }
}
