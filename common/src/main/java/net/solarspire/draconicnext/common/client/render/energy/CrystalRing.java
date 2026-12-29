package net.solarspire.draconicnext.common.client.render.energy;

import net.solarspire.draconicnext.common.client.render.gpu.GpuDraw;
import net.solarspire.draconicnext.common.client.render.gpu.GpuMesh;
import net.solarspire.draconicnext.common.client.render.gpu.GpuMeshes;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The sparkle rings of every crystal from one persistent buffer: {@code core/crystal_ring.vsh} moves the sprites, so a
 * ring is one draw. The CPU path is {@code CrystalRenderer.submitRing}; both must keep the same formulas.
 */
final class CrystalRing {
    private static final int MAX_SPRITES = 40, INDICES_PER_SPRITE = 2 * 2 * 6;
    private static final GpuDraw.Type TYPE = new GpuDraw.Type(DEShaders.CRYSTAL_RING, EnergyFx.PARTICLE_SHEET, true);
    private static @Nullable GpuMesh mesh;

    private CrystalRing() {}

    /** False when the mesh cannot be uploaded. Pose at the block origin; {@code count} sprites per ring. */
    static boolean submit(PoseStack pose, SubmitNodeCollector collector, Quaternionf camera, float animTime, float mip, int count, float sheetU,
            int outerColour, boolean wireless) {
        if (mesh == null || mesh.isClosed()) mesh = GpuMeshes.bake("crystal ring", DefaultVertexFormat.POSITION_TEX, null, CrystalRing::bake);
        if (mesh == null) return false;
        Vector3f right = camera.transform(new Vector3f(1, 0, 0)), up = camera.transform(new Vector3f(0, 1, 0));
        Matrix4f values = new Matrix4f(
                turn(animTime / 90D), turn(animTime / 25D), turn(animTime / 13D), turn(animTime / 140D),
                right.x, right.y, right.z, count,
                up.x, up.y, up.z, mip,
                sheetU, wireless ? 1 : 0, 0, 0);
        new GpuDraw(TYPE, mesh, count * INDICES_PER_SPRITE, values, GpuDraw.colour(outerColour), pose.last().pose().getTranslation(new Vector3f())).submit(collector);
        return true;
    }

    /** An angle within one turn: the animation time is far too large for the shader's floats. */
    private static float turn(double angle) { return (float) (angle % (Math.PI * 2)); }

    /** Sprite by sprite, outer then inner ring, so a smaller count is a prefix. Both windings, like {@link EnergyFx.Billboard}. */
    private static void bake(VertexConsumer buffer) {
        for (int i = 0; i < MAX_SPRITES; i++) for (int ring = 0; ring < 2; ring++) for (int n = 0; n < 8; n++) {
            int corner = n < 4 ? n : 7 - n;
            buffer.addVertex(i, ring, 0).setUv(corner < 2 ? 1 : -1, corner == 1 || corner == 2 ? 1 : -1);
        }
    }
}
