package net.solarspire.draconicnext.common.client.ui;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** A GUI texture and its pixel size; regions are given in texels. */
public record Sheet(Identifier id, int width, int height) {
    /** {@code textures/gui/<path>.png}, 256x256. */
    public static Sheet gui(String path) { return gui(path, 256, 256); }
    public static Sheet gui(String path, int width, int height) {
        return new Sheet(DraconicNext.id("textures/gui/" + path + ".png"), width, height);
    }

    /** Copies a {@code w x h} region at (u, v) to (x, y) without scaling. */
    public void draw(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        if (w > 0 && h > 0) g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, u, v, w, h, width, height);
    }
    public void draw(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h, int tint) {
        if (w > 0 && h > 0) g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, u, v, w, h, width, height, tint);
    }
    /** Draws the {@code uw x vh} region at (u, v) stretched to {@code w x h}. */
    public void stretch(GuiGraphicsExtractor g, int x, int y, int w, int h, float u, float v, int uw, int vh, int tint) {
        if (w > 0 && h > 0) g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, u, v, w, h, uw, vh, width, height, tint);
    }
    public void stretch(GuiGraphicsExtractor g, int x, int y, int w, int h, float u, float v, int uw, int vh) {
        stretch(g, x, y, w, h, u, v, uw, vh, 0xFFFFFFFF);
    }
}
