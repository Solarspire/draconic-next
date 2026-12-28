package net.solarspire.draconicnext.common.client.shader;

import net.solarspire.draconicnext.common.mixin.client.GuiGraphicsExtractorAccessor;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.jspecify.annotations.Nullable;

/**
 * A GUI element made of arbitrary quads in GUI coordinates (floats, so it is drawn at the full window resolution),
 * with a colour, texture coordinates and the three {@link DEShaders} parameters per vertex. Used for the DE shader
 * pipelines in GUIs, sheared/gradient shapes and projected 3D models. Vertex order is kept within one element, so a
 * painter-sorted model can be emitted as a single element.
 */
public record GuiMesh(GuiPipeline pipeline, TextureSetup textureSetup, Matrix3x2fc pose, float[] data, int[] colors,
        @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) implements GuiElementRenderState {
    private static final int STRIDE = 7;

    @Override
    public void buildVertices(VertexConsumer consumer) {
        for (int i = 0; i < colors.length; i++) {
            int o = i * STRIDE;
            consumer.addVertexWith2DPose(pose, data[o], data[o + 1]).setColor(colors[i]).setUv(data[o + 2], data[o + 3])
                    .setOverlay(DEShaders.bits(data[o + 4])).setLight(DEShaders.bits(data[o + 5])).setLineWidth(data[o + 6]);
        }
    }

    /** Adds a GUI element to the graphics' render state (loader-neutral {@code submitGuiElementRenderState}). */
    public static void submit(GuiGraphicsExtractor graphics, GuiElementRenderState element) {
        ((GuiGraphicsExtractorAccessor) graphics).draconicnext$guiRenderState().addGuiElement(element);
    }

    public static Builder builder() { return new Builder(); }

    public static final class Builder {
        private final FloatArrayList data = new FloatArrayList();
        private final IntArrayList colors = new IntArrayList();
        private float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        private float p0, p1, p2;

        private Builder() {}

        /** Shader parameters for the following vertices. */
        public Builder params(float p0, float p1, float p2) {
            this.p0 = p0;
            this.p1 = p1;
            this.p2 = p2;
            return this;
        }

        public Builder vertex(float x, float y, float u, float v, int colour) {
            data.add(x); data.add(y); data.add(u); data.add(v); data.add(p0); data.add(p1); data.add(p2);
            colors.add(colour);
            minX = Math.min(minX, x); minY = Math.min(minY, y); maxX = Math.max(maxX, x); maxY = Math.max(maxY, y);
            return this;
        }

        /** Untextured quad with a colour per corner. */
        public Builder quad(float ax, float ay, int ca, float bx, float by, int cb, float cx, float cy, int cc, float dx, float dy, int cd) {
            return vertex(ax, ay, 0, 0, ca).vertex(bx, by, 0, 0, cb).vertex(cx, cy, 0, 0, cc).vertex(dx, dy, 0, 0, cd);
        }

        public boolean isEmpty() { return colors.isEmpty(); }

        /** Submits the collected quads as one element drawn with {@code pipeline}. */
        public void submit(GuiGraphicsExtractor graphics, RenderPipeline pipeline, TextureSetup textures) {
            if (colors.isEmpty()) return;
            int x0 = (int) Math.floor(minX), y0 = (int) Math.floor(minY);
            int x1 = Math.max(x0 + 1, (int) Math.ceil(maxX)), y1 = Math.max(y0 + 1, (int) Math.ceil(maxY));
            Matrix3x2f pose = new Matrix3x2f(graphics.pose());
            ScreenRectangle bounds = new ScreenRectangle(x0, y0, x1 - x0, y1 - y0).transformMaxBounds(pose);
            GuiMesh.submit(graphics, new GuiMesh(DEShaders.gui(pipeline), textures, pose, data.toFloatArray(), colors.toIntArray(), null, bounds));
        }
    }
}
