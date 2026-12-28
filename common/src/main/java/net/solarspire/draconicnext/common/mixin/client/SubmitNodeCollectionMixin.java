package net.solarspire.draconicnext.common.mixin.client;

import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.phase.FeatureRenderPhase;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the Draconic Next effect render types ({@link DERenderTypes#isAfterTerrain}) in vanilla's after-terrain phase,
 * with translucent particles, instead of before translucent terrain, so water no longer blends over glows in front of it.
 * With improved transparency on, every translucent phase is the one OIT phase, so this changes nothing there.
 * Custom geometry with a forced solid type (enchantment glint) goes to the solid phase, as vanilla does for models:
 * glint has no OIT pipelines, so the game would crash drawing it in the OIT phase.
 */
@Mixin(SubmitNodeCollection.class)
public abstract class SubmitNodeCollectionMixin {
    @Inject(method = "submitCustomGeometry", at = @At("HEAD"), cancellable = true)
    private void draconicnext$effectsAfterTerrain(PoseStack poseStack, RenderType renderType, SubmitNodeCollector.CustomGeometryRenderer renderer,
            CallbackInfo callback) {
        SubmitNodeCollection self = (SubmitNodeCollection) (Object) this;
        FeatureRenderPhase<? super CustomFeatureRenderer.Submit> phase;
        if (renderType.forceSolidModelPhase()) phase = self.solid;
        else if (DERenderTypes.isAfterTerrain(renderType)) phase = self.afterTerrain;
        else return;
        phase.submit(new CustomFeatureRenderer.Submit(poseStack.last().copy(), renderType, renderer));
        callback.cancel();
    }

    /** Only the translucent model submit moves; vanilla's outline (glowing) submit after it is untouched. */
    @Redirect(method = "submitModel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/feature/phase/FeatureRenderPhase;submit(Lnet/minecraft/client/renderer/feature/submit/SubmitNode;)V"))
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void draconicnext$modelEffectsAfterTerrain(FeatureRenderPhase phase, SubmitNode submit) {
        if (submit instanceof ModelFeatureRenderer.Submit<?> model && DERenderTypes.isAfterTerrain(model.renderType())) {
            ((SubmitNodeCollection) (Object) this).afterTerrain.submit(submit);
        } else {
            phase.submit(submit);
        }
    }
}
