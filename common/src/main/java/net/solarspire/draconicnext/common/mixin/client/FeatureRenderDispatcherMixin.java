package net.solarspire.draconicnext.common.mixin.client;

import net.solarspire.draconicnext.common.client.render.gpu.GpuDrawRenderer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.feature.FeatureRendererMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds {@link GpuDrawRenderer} to the feature renderers. NeoForge has an event for this, Fabric does not. */
@Mixin(FeatureRenderDispatcher.class)
public abstract class FeatureRenderDispatcherMixin {
    @Shadow @Final private FeatureRendererMap featureRenderers;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void draconicnext$staticMeshes(CallbackInfo callback) { GpuDrawRenderer.register(featureRenderers); }
}
