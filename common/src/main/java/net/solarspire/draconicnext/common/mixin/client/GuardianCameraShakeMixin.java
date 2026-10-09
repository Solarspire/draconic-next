package net.solarspire.draconicnext.common.mixin.client;

import net.solarspire.draconicnext.common.guardian.client.GuardianDeathEffects;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A view-only camera
 * shake during the guardian's death sequence, applied per frame on top of the entity's view rotation. The player's
 * actual rotation is never touched.
 */
@Mixin(Camera.class)
public abstract class GuardianCameraShakeMixin {
    @Shadow private float xRot;
    @Shadow private float yRot;

    @Shadow protected abstract void setRotation(float yRot, float xRot);

    @Inject(method = "alignWithEntity(F)V", at = @At("TAIL"))
    private void draconicnext$guardianShake(float partialTicks, CallbackInfo callback) {
        float[] shake = GuardianDeathEffects.cameraShake(partialTicks);
        if (shake != null) setRotation(yRot + shake[0], xRot + shake[1]);
    }
}
