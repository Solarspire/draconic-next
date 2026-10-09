package net.solarspire.draconicnext.common.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import java.util.ArrayList;
import java.util.List;

/** The hover hints of one screen or overlay; at most one is drawn per frame (the first one showing). */
public final class Hints {
    private final List<Hint> hints = new ArrayList<>();

    public Hint add(Hint hint) { hints.add(hint); return hint; }
    public void remove(Hint hint) { hints.remove(hint); }
    public void clear() { hints.clear(); }
    public void tick() { for (Hint hint : hints) hint.tick(); }
    /** {@code allowed = false} keeps every hint hidden this frame (for example while an overlay covers the pointer). */
    public boolean paint(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean allowed) {
        boolean shown = false;
        for (Hint hint : hints) shown |= hint.paint(g, mouseX, mouseY, allowed && !shown);
        return shown;
    }
}
