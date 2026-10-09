package net.solarspire.draconicnext.common.mixin.client;

import net.solarspire.draconicnext.common.reactor.client.ReactorCollapse;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The view-only rumble of a collapsing reactor, applied per frame on top of the view rotation; the player's rotation is untouched. */
@Mixin(Camera.class)
public abstract class ReactorCameraShakeMixin {
    @Shadow private float xRot;
    @Shadow private float yRot;

    @Shadow protected abstract void setRotation(float yRot, float xRot);

    @Inject(method = "alignWithEntity(F)V", at = @At("TAIL"))
    private void draconicnext$reactorShake(float partialTicks, CallbackInfo callback) {
        float[] shake = ReactorCollapse.cameraShake(partialTicks);
        if (shake != null) setRotation(yRot + shake[0], xRot + shake[1]);
    }
}
