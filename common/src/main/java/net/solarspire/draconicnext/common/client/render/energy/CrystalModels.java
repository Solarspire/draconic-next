package net.solarspire.draconicnext.common.client.render.energy;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.obj.ObjModels;
import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import java.util.List;

/**
 * Crystal meshes ({@code crystal.obj}, {@code crystal_half.obj} groups {@code Crystal}/{@code Base}; their UVs are
 * V-flipped) and the crystal shader look shared by block and item renderers.
 */
final class CrystalModels {
    /** {@code energy_crystal} repeats after 300 time units ({@code time / 15}, {@code time * 0.01}). */
    private static final double SHADER_PERIOD = 300;
    /** The non-shader crystal body. */
    private static final RenderType NO_SHADER = RenderTypes.beaconBeam(EnergyFx.texture("models/crystal_no_shader"), false);
    /** Non-shader translucent pass over the body. */
    private static final RenderType NO_SHADER_OVERLAY = DERenderTypes.translucentBeam(EnergyFx.CRYSTAL_BASE);
    /** Non-shader tints per tier for placed crystals and (slightly darker) items. */
    private static final float[] TILE_R = {0.18F, 0.6F, 0.95F, 0.5F}, TILE_G = {0.55F, 0.25F, 0.6F, 0.04F}, TILE_B = {0.85F, 0.95F, 0.2F, 0.16F};
    private static final float ITEM_SHADE = 0.8F;

    final List<ObjModel.Quad> full, half, base;

    CrystalModels() {
        full = ObjModels.load(DraconicNext.id("models/obj/crystal.obj"), true).quads();
        ObjModel halfModel = ObjModels.load(DraconicNext.id("models/obj/crystal_half.obj"), true);
        half = halfModel.quads("Crystal");
        base = halfModel.quads("Base");
    }

    /** Crystal spin: one turn about Y every 100 seconds. */
    static void spin(PoseStack pose, float time) { pose.mulPose(Axis.YP.rotation(time * (float) (Math.PI * 2 / 2000))); }

    /**
     * The {@code energy_crystal} shader ({@code time = ticks / 50}, {@code type = tier}, {@code mipmap} fading to the
     * flat colour with distance) on the GPU. With {@code shader} false the non-shader look is drawn instead: {@code crystal_no_shader} tinted per tier, and when {@code overlay} (the shader
     * toggles are off) the translucent {@code crystal_purple_transparent} pass on top.
     *
     * @param ticks client ticks plus partial tick
     */
    static void body(PoseStack pose, SubmitNodeCollector collector, List<ObjModel.Quad> quads, int tier, float ticks, float mip, boolean shader,
            boolean overlay, boolean item) {
        if (shader) {
            float time = DEShaders.wrap(ticks / 50D, SHADER_PERIOD);
            collector.submitCustomGeometry(pose, DEShaders.ENERGY_CRYSTAL_TYPE, (matrix, buffer) -> {
                for (ObjModel.Quad quad : quads) {
                    for (ObjModel.Vertex v : new ObjModel.Vertex[]{quad.a(), quad.b(), quad.c(), quad.d()}) {
                        DEShaders.params(buffer.addVertex(matrix, v.x(), v.y(), v.z()).setColor(-1).setUv(v.u(), v.v()), time, mip, tier);
                    }
                }
            });
            return;
        }
        float shade = item ? ITEM_SHADE : 1;
        int tint = EnergyFx.argb(1, TILE_R[tier] * shade, TILE_G[tier] * shade, TILE_B[tier] * shade);
        collector.submitCustomGeometry(pose, NO_SHADER, (matrix, buffer) -> EnergyFx.mesh(matrix, buffer, quads, 0, 0, tint, EnergyFx.FULL_BRIGHT, true));
        if (overlay) {
            pose.pushPose();
            pose.scale(1.001F, 1.001F, 1.001F);
            collector.submitCustomGeometry(pose, NO_SHADER_OVERLAY, (matrix, buffer) -> EnergyFx.mesh(matrix, buffer, quads, 0, 0, -1, EnergyFx.FULL_BRIGHT, true));
            pose.popPose();
        }
    }

    /** Direct crystal base: the dark socket of {@code crystal_purple_transparent.png}, world lit. */
    static void base(PoseStack pose, SubmitNodeCollector collector, List<ObjModel.Quad> quads, int light) {
        collector.submitCustomGeometry(pose, RenderTypes.entityCutout(EnergyFx.CRYSTAL_BASE),
                (matrix, buffer) -> EnergyFx.mesh(matrix, buffer, quads, 0, 0, -1, light, true));
    }
}
