package net.solarspire.draconicnext.common.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * A text field drawn as a flat grey box with a dark edge (or frameless). Edits the {@link #accept} filter rejects are
 * rolled back before listeners see them.
 */
public class TextInput extends EditBox {
    public int fill = 0xFF5F5F60, edge = 0xFF000000;
    private final boolean framed;
    private Predicate<String> accept = text -> true;
    private Consumer<String> listener = text -> {};
    private String accepted = "";

    public TextInput(int x, int y, int width, int height, boolean framed) {
        super(Paint.font(), x, y, width, height, Component.empty());
        this.framed = framed;
        // The text layout of a bordered box is kept; the vanilla frame sprite is replaced (see isBordered).
        setBordered(framed);
        setTextColor(0xFFE0E0E0);
        setTextColorUneditable(0xFF707070);
        super.setResponder(this::changed);
    }
    public TextInput colours(int fill, int edge) { this.fill = fill; this.edge = edge; return this; }
    public TextInput accept(Predicate<String> accept) { this.accept = accept; return this; }
    public TextInput maxLength(int length) { setMaxLength(length); return this; }

    private void changed(String text) {
        if (!accept.test(text)) {
            int cursor = Math.min(getCursorPosition(), accepted.length());
            setValue(accepted);
            setCursorPosition(cursor);
            return;
        }
        accepted = text;
        listener.accept(text);
    }
    @Override public void setResponder(Consumer<String> listener) { this.listener = listener; }
    @Override public void setValue(String value) {
        super.setValue(value);
        accepted = getValue();
    }

    /** No vanilla sprite: the box below is the frame. */
    @Override public boolean isBordered() { return false; }
    @Override public int getInnerWidth() { return framed ? width - 8 : width; }
    @Override public void extractWidgetRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY();
        float partialTick = g.partialTicks();
        if (!isVisible()) return;
        if (framed) Paint.box(g, getX(), getY(), width, height, fill, edge);
        super.extractWidgetRenderState(g);
    }
}
