package net.solarspire.draconicnext.common.mixin.client;

import net.solarspire.draconicnext.common.client.shader.DeferredEffects;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the level depth from before water and stained glass for {@link DeferredEffects}. */
@Mixin(FeatureRenderDispatcher.PreparedFrame.class)
public abstract class SolidDepthMixin {
    @Inject(method = "executeTranslucent", at = @At("HEAD"))
    private void draconicnext$keepSolidDepth(CallbackInfo callback) {
        DeferredEffects.beforeTranslucents();
    }
}
