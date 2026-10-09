package net.solarspire.draconicnext.common.client.render.energy;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * Ring model of a large energy core stabilizer (32x16 texture {@code stabilizer_large.png}), converted from the
 * mod's Tabula model asset; drawn by {@link LargeStabilizerRenderer} on formed rings. The ring lies in the XY
 * plane around the Z axis, in 1/16 block units.
 */
@SuppressWarnings("unused")
final class LargeStabilizerModel {
    private LargeStabilizerModel() {}

    static ModelPart create() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition cubeRightF = root.addOrReplaceChild("cubeRightF", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(22.0F, 0.0F, -6.0F, 0.0F, 0.0F, -1.5707963267948966F));
        PartDefinition bar_7 = cubeRightF.addOrReplaceChild("bar_7", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, -0.2617993877991494F));
        PartDefinition barCubeCountF_3 = bar_7.addOrReplaceChild("barCubeCountF_3", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(11.5F, 0.0F, 0.0F, 0.0F, 0.0F, -0.2617993877991494F));
        PartDefinition linkBar_10 = barCubeCountF_3.addOrReplaceChild("linkBar_10", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, -1.5707963267948966F, 0.0F));
        PartDefinition bar2_7 = cubeRightF.addOrReplaceChild("bar2_7", CubeListBuilder.create().texOffs(0, 0).addBox(-12.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition barCubeClockF_3 = bar2_7.addOrReplaceChild("barCubeClockF_3", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(-11.5F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition linkBar_11 = barCubeClockF_3.addOrReplaceChild("linkBar_11", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, -1.5707963267948966F, 0.0F));
        PartDefinition connectBar_7 = barCubeClockF_3.addOrReplaceChild("connectBar_7", CubeListBuilder.create().texOffs(0, 0).addBox(-12.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition linkBar_9 = cubeRightF.addOrReplaceChild("linkBar_9", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, -1.5707963267948966F, 0.0F));
        PartDefinition cubeBottomF = root.addOrReplaceChild("cubeBottomF", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(0.0F, 22.0F, -6.0F, 0F, 0F, 0F));
        PartDefinition bar2 = cubeBottomF.addOrReplaceChild("bar2", CubeListBuilder.create().texOffs(0, 0).addBox(-12.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition barCubeClockF = bar2.addOrReplaceChild("barCubeClockF", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(-11.5F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition connectBar = barCubeClockF.addOrReplaceChild("connectBar", CubeListBuilder.create().texOffs(0, 0).addBox(-12.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition linkBar_2 = barCubeClockF.addOrReplaceChild("linkBar_2", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, -1.5707963267948966F, 0.0F));
        PartDefinition linkBar = cubeBottomF.addOrReplaceChild("linkBar", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, -1.5707963267948966F, 0.0F));
        PartDefinition bar = cubeBottomF.addOrReplaceChild("bar", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, -0.2617993877991494F));
        PartDefinition barCubeCountF = bar.addOrReplaceChild("barCubeCountF", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(11.5F, 0.0F, 0.0F, 0.0F, 0.0F, -0.2617993877991494F));
        PartDefinition linkBar_1 = barCubeCountF.addOrReplaceChild("linkBar_1", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, -1.5707963267948966F, 0.0F));
        PartDefinition cubeLeftB = root.addOrReplaceChild("cubeLeftB", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(-22.0F, 0.0F, 6.0F, 0.0F, 0.0F, 1.5707963267948966F));
        PartDefinition bar_5 = cubeLeftB.addOrReplaceChild("bar_5", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, -0.2617993877991494F));
        PartDefinition barCubeCountB_2 = bar_5.addOrReplaceChild("barCubeCountB_2", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(11.5F, 0.0F, 0.0F, 0.0F, 0.0F, -0.2617993877991494F));
        PartDefinition bar2_5 = cubeLeftB.addOrReplaceChild("bar2_5", CubeListBuilder.create().texOffs(0, 0).addBox(-12.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition barCubeClockB_2 = bar2_5.addOrReplaceChild("barCubeClockB_2", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(-11.5F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition connectBar_5 = barCubeClockB_2.addOrReplaceChild("connectBar_5", CubeListBuilder.create().texOffs(0, 0).addBox(-12.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition cubeRightB = root.addOrReplaceChild("cubeRightB", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(22.0F, 0.0F, 6.0F, 0.0F, 0.0F, -1.5707963267948966F));
        PartDefinition bar_6 = cubeRightB.addOrReplaceChild("bar_6", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, -0.2617993877991494F));
        PartDefinition barCubeCountB_3 = bar_6.addOrReplaceChild("barCubeCountB_3", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(11.5F, 0.0F, 0.0F, 0.0F, 0.0F, -0.2617993877991494F));
        PartDefinition bar2_6 = cubeRightB.addOrReplaceChild("bar2_6", CubeListBuilder.create().texOffs(0, 0).addBox(-12.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition barCubeClockB_3 = bar2_6.addOrReplaceChild("barCubeClockB_3", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(-11.5F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition connectBar_6 = barCubeClockB_3.addOrReplaceChild("connectBar_6", CubeListBuilder.create().texOffs(0, 0).addBox(-12.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition cubeTopB = root.addOrReplaceChild("cubeTopB", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(0.0F, -22.0F, 6.0F, 0.0F, 0.0F, 3.141592653589793F));
        PartDefinition bar_2 = cubeTopB.addOrReplaceChild("bar_2", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, -0.2617993877991494F));
        PartDefinition barCubeCountB_1 = bar_2.addOrReplaceChild("barCubeCountB_1", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(11.5F, 0.0F, 0.0F, 0.0F, 0.0F, -0.2617993877991494F));
        PartDefinition bar2_2 = cubeTopB.addOrReplaceChild("bar2_2", CubeListBuilder.create().texOffs(0, 0).addBox(-12.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition barCubeClockB_1 = bar2_2.addOrReplaceChild("barCubeClockB_1", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(-11.5F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition connectBar_2 = barCubeClockB_1.addOrReplaceChild("connectBar_2", CubeListBuilder.create().texOffs(0, 0).addBox(-12.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition cubeLeftF = root.addOrReplaceChild("cubeLeftF", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(-22.0F, 0.0F, -6.0F, 0.0F, 0.0F, 1.5707963267948966F));
        PartDefinition bar_4 = cubeLeftF.addOrReplaceChild("bar_4", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, -0.2617993877991494F));
        PartDefinition barCubeCountF_2 = bar_4.addOrReplaceChild("barCubeCountF_2", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(11.5F, 0.0F, 0.0F, 0.0F, 0.0F, -0.2617993877991494F));
        PartDefinition linkBar_7 = barCubeCountF_2.addOrReplaceChild("linkBar_7", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, -1.5707963267948966F, 0.0F));
        PartDefinition bar2_4 = cubeLeftF.addOrReplaceChild("bar2_4", CubeListBuilder.create().texOffs(0, 0).addBox(-12.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition barCubeClockF_2 = bar2_4.addOrReplaceChild("barCubeClockF_2", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(-11.5F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition connectBar_4 = barCubeClockF_2.addOrReplaceChild("connectBar_4", CubeListBuilder.create().texOffs(0, 0).addBox(-12.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition linkBar_8 = barCubeClockF_2.addOrReplaceChild("linkBar_8", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, -1.5707963267948966F, 0.0F));
        PartDefinition linkBar_6 = cubeLeftF.addOrReplaceChild("linkBar_6", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, -1.5707963267948966F, 0.0F));
        PartDefinition cubeTopF = root.addOrReplaceChild("cubeTopF", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(0.0F, -22.0F, -6.0F, 0.0F, 0.0F, 3.141592653589793F));
        PartDefinition linkBar_3 = cubeTopF.addOrReplaceChild("linkBar_3", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, -1.5707963267948966F, 0.0F));
        PartDefinition bar2_3 = cubeTopF.addOrReplaceChild("bar2_3", CubeListBuilder.create().texOffs(0, 0).addBox(-12.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition barCubeClockF_1 = bar2_3.addOrReplaceChild("barCubeClockF_1", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(-11.5F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition linkBar_5 = barCubeClockF_1.addOrReplaceChild("linkBar_5", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, -1.5707963267948966F, 0.0F));
        PartDefinition connectBar_3 = barCubeClockF_1.addOrReplaceChild("connectBar_3", CubeListBuilder.create().texOffs(0, 0).addBox(-12.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition bar_3 = cubeTopF.addOrReplaceChild("bar_3", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, -0.2617993877991494F));
        PartDefinition barCubeCountF_1 = bar_3.addOrReplaceChild("barCubeCountF_1", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(11.5F, 0.0F, 0.0F, 0.0F, 0.0F, -0.2617993877991494F));
        PartDefinition linkBar_4 = barCubeCountF_1.addOrReplaceChild("linkBar_4", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, -1.5707963267948966F, 0.0F));
        PartDefinition cubeBottomB = root.addOrReplaceChild("cubeBottomB", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(0.0F, 22.0F, 6.0F, 0F, 0F, 0F));
        PartDefinition bar_1 = cubeBottomB.addOrReplaceChild("bar_1", CubeListBuilder.create().texOffs(0, 0).addBox(0.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, -0.2617993877991494F));
        PartDefinition barCubeCountB = bar_1.addOrReplaceChild("barCubeCountB", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(11.5F, 0.0F, 0.0F, 0.0F, 0.0F, -0.2617993877991494F));
        PartDefinition bar2_1 = cubeBottomB.addOrReplaceChild("bar2_1", CubeListBuilder.create().texOffs(0, 0).addBox(-12.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition barCubeClockB = bar2_1.addOrReplaceChild("barCubeClockB", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -2.0F, -2.0F, 4F, 4F, 4F), PartPose.offsetAndRotation(-11.5F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        PartDefinition connectBar_1 = barCubeClockB.addOrReplaceChild("connectBar_1", CubeListBuilder.create().texOffs(0, 0).addBox(-12.0F, -1.0F, -1.0F, 12F, 2F, 2F), PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.2617993877991494F));
        return LayerDefinition.create(mesh, 32, 16).bakeRoot();
    }
}
