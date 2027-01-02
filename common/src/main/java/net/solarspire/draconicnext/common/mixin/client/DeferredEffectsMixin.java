package net.solarspire.draconicnext.common.mixin.client;

import net.solarspire.draconicnext.common.client.shader.DeferredEffects;
import net.solarspire.draconicnext.common.reactor.client.ReactorCollapsePass;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.state.GameRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws what was held back under a shader pack, between the level (the pack's image is finished) and the hand and HUD. */
@Mixin(GameRenderer.class)
public abstract class DeferredEffectsMixin {
    @Shadow @Final private FogRenderer fogRenderer;
    @Shadow @Final private GameRenderState gameRenderState;

    @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;render", shift = At.Shift.AFTER))
    private void draconicnext$effectsAfterShaderPack(CallbackInfo callback) {
        DeferredEffects.draw(fogRenderer.getBuffer(FogRenderer.FogMode.WORLD), gameRenderState.levelRenderState.cameraRenderState.viewRotationMatrix);
        ReactorCollapsePass.afterShaderPack();
    }
}
