package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.api.guardian.GuardianTimeline;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.monster.dragon.EnderDragonModel;
import net.minecraft.client.renderer.entity.state.EnderDragonRenderState;
import net.minecraft.util.Mth;

/**
 * The guardian body: the vanilla dragon layer (the guardian texture shares its UV layout) plus the death's body language
 * from the original mod. Through the spiral and the suspension the wings twitch out of rhythm and sag further as the
 * flight fails; during the disintegration parts drop out of the model: the tail shrinks from the tip the whole way, the
 * right wing goes first, then the left, the legs, the neck, the head and finally the body.
 */
public final class ChaosGuardianModel extends EnderDragonModel {
    private final ModelPart head;
    private final ModelPart body;
    private final ModelPart[] neck = new ModelPart[5];
    private final ModelPart[] tail = new ModelPart[12];
    private final ModelPart leftWing, leftWingTip, rightWing, rightWingTip;
    private final ModelPart[] legs;

    public ChaosGuardianModel(ModelPart root) {
        super(root);
        head = root.getChild("head");
        body = root.getChild("body");
        for (int i = 0; i < neck.length; i++) neck[i] = root.getChild("neck" + i);
        for (int i = 0; i < tail.length; i++) tail[i] = root.getChild("tail" + i);
        leftWing = body.getChild("left_wing");
        leftWingTip = leftWing.getChild("left_wing_tip");
        rightWing = body.getChild("right_wing");
        rightWingTip = rightWing.getChild("right_wing_tip");
        legs = new ModelPart[]{body.getChild("left_front_leg"), body.getChild("right_front_leg"), body.getChild("left_hind_leg"), body.getChild("right_hind_leg")};
    }

    @Override
    public void setupAnim(EnderDragonRenderState state) {
        super.setupAnim(state);
        float unravel = 0F, deathTicks = 0F;
        if (state instanceof DraconicGuardianRenderer.State guardian) {
            unravel = guardian.disintegration;
            deathTicks = guardian.deathTicks;
        }

        if (deathTicks > 0F) {
            // Each wing twitches on its own beat, sagging further as the flight fails. The left wing is drawn mirrored,
            // so its roll is inverted.
            float failure = GuardianTimeline.progress(deathTicks, 0, GuardianTimeline.SUSPENSION_END);
            float right = Mth.sin(deathTicks * 0.55F) * failure, left = Mth.sin(deathTicks * 0.72F) * failure;
            rightWing.xRot += right * 0.28F;
            rightWing.zRot += right * 0.45F + failure * 0.22F;
            rightWingTip.zRot -= right * 0.65F;
            leftWing.xRot += left * 0.28F;
            leftWing.zRot -= left * 0.45F - failure * 0.22F;
            leftWingTip.zRot += left * 0.65F;
        }

        int tailShown = (int) Math.ceil(tail.length * (1F - unravel));
        for (int i = 0; i < tail.length; i++) tail[i].visible = i < tailShown;
        rightWing.visible = unravel < 0.48F;
        leftWing.visible = unravel < 0.68F;
        for (ModelPart leg : legs) leg.visible = unravel < 0.82F;
        int neckShown = unravel < 0.78F ? neck.length : (int) Math.ceil(neck.length * (1F - (unravel - 0.78F) / 0.22F));
        for (int i = 0; i < neck.length; i++) neck[i].visible = i < neckShown;
        head.visible = unravel < 0.96F;
        body.visible = unravel < 1F;
    }
}
