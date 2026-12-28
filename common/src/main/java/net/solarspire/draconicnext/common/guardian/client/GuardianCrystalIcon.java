package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.GuiMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.Arrays;

/**
 * The guardian crystal model turning beside the boss bar: a slow precessing spin with a gentle bob, the rings and the
 * nested cores animated independently, lit by a key light from the upper left plus ambient. With no crystals left it is
 * drawn dimmed and still.
 * <p>
 * The GUI has no depth buffer, so the transformed faces are sorted back to front and drawn as one GUI element at the
 * full window resolution.
 */
final class GuardianCrystalIcon {
    private static final Vector3f KEY_LIGHT = new Vector3f(-0.45F, 1.0F, 0.55F).normalize();
    private static final Vector3f TUMBLE_AXIS = new Vector3f(1F, 1F, 0.3F).normalize();
    private static final float SCALE = 3.2F;
    private static final int STRIDE = 8;
    private static GuardianCrystalRenderer.Parts parts;

    private GuardianCrystalIcon() {}

    static void draw(GuiGraphicsExtractor graphics, int x, int y, float time, boolean dimmed) {
        if (parts == null) parts = new GuardianCrystalRenderer.Parts();
        float t = dimmed ? 0F : time;
        Capture capture = new Capture();
        PoseStack pose = new PoseStack();
        pose.translate(x, y + Mth.sin(t * 0.08F) * 0.6F, 100F);
        pose.scale(SCALE, -SCALE, SCALE);
        pose.rotate(Axis.XP.rotationDegrees(200F));
        pose.rotate(Axis.ZP.rotationDegrees(Mth.sin(t * 0.03F) * 8F));
        pose.rotate(Axis.YP.rotationDegrees(t * 1.5F + Mth.sin(t * 0.05F) * 12F));
        model(pose, capture, t);

        // Back to front: in the GUI eye space +z points towards the viewer.
        int quads = capture.data.size() / (STRIDE * 4);
        float[] data = capture.data.elements();
        Integer[] order = new Integer[quads];
        float[] depth = new float[quads];
        for (int q = 0; q < quads; q++) {
            order[q] = q;
            for (int k = 0; k < 4; k++) depth[q] += data[(q * 4 + k) * STRIDE + 2];
        }
        Arrays.sort(order, (a, b) -> Float.compare(depth[a], depth[b]));

        GuiMesh.Builder mesh = GuiMesh.builder();
        Vector3f normal = new Vector3f();
        float dim = dimmed ? 0.4F : 1F;
        for (int q : order) {
            int o = q * 4 * STRIDE;
            normal.set(data[o + 5], data[o + 6], data[o + 7]);
            if (normal.lengthSquared() > 0) normal.normalize();
            float light = Math.min(1F, 0.35F + 0.7F * Math.max(0F, normal.dot(KEY_LIGHT)) + 0.15F * Math.abs(normal.z)) * dim;
            int grey = (int) (light * 255F);
            int colour = 0xFF000000 | grey << 16 | grey << 8 | grey;
            for (int k = 0; k < 4; k++) {
                int v = o + k * STRIDE;
                mesh.vertex(data[v], data[v + 1], data[v + 3], data[v + 4], colour);
            }
        }
        AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(GuardianCrystalRenderer.TEXTURE);
        mesh.submit(graphics, DEShaders.GUI_TEXTURED, TextureSetup.singleTexture(texture.getTextureView(), texture.getSampler()));
    }

    /** Base, counter-rotating ring pair, then two tumbling glass shells around the core. */
    private static void model(PoseStack pose, Capture capture, float t) {
        pose.scale(1.8F, 1.8F, 1.8F);
        pose.translate(0.0F, -0.45F, 0.0F);
        render(parts.base, pose, capture);

        pose.pushPose();
        float breathe = 1.05F + Mth.sin(t * 0.06F) * 0.08F;
        pose.translate(0.0F, 0.15F, 0.0F);
        pose.rotate(Axis.YP.rotationDegrees(-t * 2.4F));
        pose.rotate(Axis.XP.rotationDegrees(8F));
        pose.scale(breathe, breathe, breathe);
        render(parts.rings, pose, capture);
        pose.popPose();

        pose.translate(0.0F, 0.75F, 0.0F);
        pose.rotate(new Quaternionf().rotateAxis(t * 1.1F * Mth.DEG_TO_RAD, TUMBLE_AXIS));
        render(parts.glass, pose, capture);
        pose.scale(0.82F, 0.82F, 0.82F);
        pose.rotate(new Quaternionf().rotateAxis(-t * 2.2F * Mth.DEG_TO_RAD, TUMBLE_AXIS));
        render(parts.glass, pose, capture);
        pose.scale(0.8F, 0.8F, 0.8F);
        pose.rotate(Axis.YP.rotationDegrees(t * 3F));
        render(parts.cube, pose, capture);
    }

    private static void render(ModelPart part, PoseStack pose, Capture capture) {
        part.render(pose, capture, 0xF000F0, OverlayTexture.NO_OVERLAY);
    }

    /** Collects transformed model vertices: x, y, z, u, v, normal x, y, z. */
    private static final class Capture implements VertexConsumer {
        final FloatArrayList data = new FloatArrayList();

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny, float nz) {
            data.add(x); data.add(y); data.add(z); data.add(u); data.add(v); data.add(nx); data.add(ny); data.add(nz);
        }

        @Override public VertexConsumer addVertex(float x, float y, float z) { throw new UnsupportedOperationException(); }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setColor(int color) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setUv3(float u, float v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
        @Override public VertexConsumer setLineWidth(float width) { return this; }
    }
}
