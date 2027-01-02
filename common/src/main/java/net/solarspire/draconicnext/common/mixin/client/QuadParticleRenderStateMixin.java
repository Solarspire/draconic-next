package net.solarspire.draconicnext.common.mixin.client;

import net.solarspire.draconicnext.common.client.shader.DeferredEffects;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sends particles on Draconic Next layers to {@link DeferredEffects} under a shader pack. */
@Mixin(QuadParticleRenderState.class)
public abstract class QuadParticleRenderStateMixin {
    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void draconicnext$hold(SingleQuadParticle.Layer layer, float x, float y, float z, float xRot, float yRot, float zRot, float wRot, float scale,
            float u0, float u1, float v0, float v1, int color, int lightCoords, CallbackInfo callback) {
        QuadParticleRenderState held = DeferredEffects.hold(layer, (QuadParticleRenderState) (Object) this);
        if (held == null) return;
        held.add(layer, x, y, z, xRot, yRot, zRot, wRot, scale, u0, u1, v0, v1, color, lightCoords);
        callback.cancel();
    }
}
