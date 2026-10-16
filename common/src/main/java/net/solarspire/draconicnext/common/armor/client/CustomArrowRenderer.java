package net.solarspire.draconicnext.common.armor.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.armor.CustomArrow;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.obj.ObjModels;
import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.ArrowRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;

/**
 * Draws the {@code arrow_common.obj} mesh at 0.3 scale, as the original bow's arrow renderer did. Normal arrows use the
 * arrow palette texture. Energy bolts use the reactor core texture inside a slightly larger additive red sheath (unsorted,
 * so hundreds of them stay cheap), and shrink away as they fizzle out in a block. Past {@link #LOD_DISTANCE} blocks an
 * arrow is drawn with a 24-face stand-in of the same shape and colours instead of the 708-face mesh.
 */
public final class CustomArrowRenderer extends EntityRenderer<CustomArrow, CustomArrowRenderer.State> {
    private static final Identifier MESH = DraconicNext.id("models/obj/item/tools/arrow_common.obj");
    private static final Identifier ARROW = DraconicNext.id("textures/items/tools/obj/arrow_common.png");
    private static final Identifier ENERGY = DraconicNext.id("textures/models/reactor_core.png");
    public static final class State extends ArrowRenderState { public boolean energy, far; public float size = 1; }
    /** Beyond this many blocks the arrow is a few pixels long: draw the low-detail stand-in. */
    private static final double LOD_DISTANCE = 14;

    private final ObjModel mesh;
    private final java.util.List<ObjModel.Quad> lowDetail = lowDetail();

    public CustomArrowRenderer(EntityRendererProvider.Context context) {
        super(context);
        // This mesh is authored with V pointing down, so it is used as stored.
        mesh = ObjModels.load(context.getResourceManager(), MESH, false);
    }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(CustomArrow arrow, State state, float partialTicks) {
        super.extractRenderState(arrow, state, partialTicks);
        state.xRot = arrow.getXRot(partialTicks);
        state.yRot = arrow.getYRot(partialTicks);
        state.shake = arrow.shakeTime - partialTicks;
        state.energy = arrow.energyBolt();
        state.far = state.distanceToCameraSq > LOD_DISTANCE * LOD_DISTANCE;
        float left = CustomArrow.FIZZLE_TICKS - (arrow.groundTicks() + (arrow.groundTicks() > 0 ? partialTicks : 0));
        state.size = state.energy ? Math.clamp(left / CustomArrow.FIZZLE_SHRINK, 0F, 1F) : 1;
    }

    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(state.yRot - 90F));
        pose.mulPose(Axis.ZP.rotationDegrees(state.xRot));
        if (state.shake > 0) pose.mulPose(Axis.ZP.rotationDegrees(-Mth.sin(state.shake * 3F) * state.shake));
        pose.mulPose(Axis.YP.rotationDegrees(-90F));
        float scale = 0.3F * state.size;
        pose.scale(scale, scale, scale);
        int light = state.lightCoords;
        var quads = state.far ? lowDetail : mesh.quads();
        if (state.size <= 0) {
            // Fizzled out: nothing left to draw.
        } else if (state.energy) {
            ObjModels.submit(pose, collector, quads, RenderTypes.entityCutout(ENERGY), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);
            pose.translate(0, -0.05, 0);
            pose.scale(1.21F, 1.21F, 1.0404F);
            ObjModels.submit(pose, collector, state.far ? lowDetail : quads, DERenderTypes.glowUnsorted(ENERGY), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0x80FF2010);
        } else {
            ObjModels.submit(pose, collector, quads, RenderTypes.entityCutout(ARROW), light, OverlayTexture.NO_OVERLAY, -1);
        }
        pose.popPose();
        super.submit(state, pose, collector, camera);
    }

    /**
     * Low-detail arrow in the mesh's own frame and palette (length along z, tip at -z, centre line at y 0.28): a square
     * shaft, a cross-shaped head and crossed fletching, every face two-sided. 24 faces against the mesh's 708.
     */
    private static java.util.List<ObjModel.Quad> lowDetail() {
        java.util.List<ObjModel.Quad> quads = new java.util.ArrayList<>();
        float c = 0.28F;
        // Shaft (palette shaft colour), four sides.
        float sw = 0.07F, z0 = -0.85F, z1 = 1.05F, su = 0.875F, sv = 0.125F;
        both(quads, new float[][]{{-sw, c + sw, z0}, {sw, c + sw, z0}, {sw, c + sw, z1}, {-sw, c + sw, z1}}, su, sv);
        both(quads, new float[][]{{-sw, c - sw, z0}, {sw, c - sw, z0}, {sw, c - sw, z1}, {-sw, c - sw, z1}}, su, sv);
        both(quads, new float[][]{{sw, c - sw, z0}, {sw, c + sw, z0}, {sw, c + sw, z1}, {sw, c - sw, z1}}, su, sv);
        both(quads, new float[][]{{-sw, c - sw, z0}, {-sw, c + sw, z0}, {-sw, c + sw, z1}, {-sw, c - sw, z1}}, su, sv);
        // Head (palette head colour): a vertical and a thinner horizontal blade.
        float hu = 0.375F, hv = 0.375F;
        both(quads, new float[][]{{0, c, -1.47F}, {0, c + 0.22F, -1.1F}, {0, c, -0.8F}, {0, c - 0.22F, -1.1F}}, hu, hv);
        both(quads, new float[][]{{0, c, -1.47F}, {0.09F, c, -1.1F}, {0, c, -0.8F}, {-0.09F, c, -1.1F}}, hu, hv);
        // Fletching (palette fletching colour): crossed fins at the tail.
        float fu = 0.125F, fv = 0.125F;
        both(quads, new float[][]{{0, 0, 0.95F}, {0, 0.56F, 0.95F}, {0, 0.56F, 1.47F}, {0, 0, 1.47F}}, fu, fv);
        both(quads, new float[][]{{-0.28F, c, 0.95F}, {0.28F, c, 0.95F}, {0.28F, c, 1.47F}, {-0.28F, c, 1.47F}}, fu, fv);
        return java.util.List.copyOf(quads);
    }
    /** One flat face in both windings, one palette texel, with the face normal. */
    private static void both(java.util.List<ObjModel.Quad> quads, float[][] p, float u, float v) {
        float ax = p[1][0] - p[0][0], ay = p[1][1] - p[0][1], az = p[1][2] - p[0][2];
        float bx = p[2][0] - p[0][0], by = p[2][1] - p[0][1], bz = p[2][2] - p[0][2];
        float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
        float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        nx /= length; ny /= length; nz /= length;
        ObjModel.Vertex[] front = new ObjModel.Vertex[4], back = new ObjModel.Vertex[4];
        for (int i = 0; i < 4; i++) {
            front[i] = new ObjModel.Vertex(p[i][0], p[i][1], p[i][2], u, v, nx, ny, nz);
            back[3 - i] = new ObjModel.Vertex(p[i][0], p[i][1], p[i][2], u, v, -nx, -ny, -nz);
        }
        quads.add(new ObjModel.Quad(front[0], front[1], front[2], front[3]));
        quads.add(new ObjModel.Quad(back[0], back[1], back[2], back[3]));
    }
}
