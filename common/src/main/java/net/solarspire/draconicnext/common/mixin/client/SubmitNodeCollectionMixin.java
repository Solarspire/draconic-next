package net.solarspire.draconicnext.common.mixin.client;

import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the Draconic Next effect render types ({@link DERenderTypes#isAfterTerrain}) in vanilla's after-terrain phase,
 * with translucent particles, instead of before translucent terrain, so water no longer blends over glows in front of it.
 */
@Mixin(SubmitNodeCollection.class)
public abstract class SubmitNodeCollectionMixin {
    @Inject(method = "submitCustomGeometry", at = @At("HEAD"), cancellable = true)
    private void draconicnext$effectsAfterTerrain(PoseStack poseStack, RenderType renderType, SubmitNodeCollector.CustomGeometryRenderer renderer,
            CallbackInfo callback) {
        if (!DERenderTypes.isAfterTerrain(renderType)) return;
        ((SubmitNodeCollection) (Object) this).afterTerrain.submit(new CustomFeatureRenderer.Submit(poseStack.last().copy(), renderType, renderer));
        callback.cancel();
    }

    @Inject(method = "submitModel", at = @At("HEAD"), cancellable = true)
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void draconicnext$modelEffectsAfterTerrain(Model model, Object state, PoseStack poseStack, RenderType renderType, int lightCoords,
            int overlayCoords, int tintedColor, @Nullable TextureAtlasSprite sprite, int outlineColor,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay, CallbackInfo callback) {
        if (!DERenderTypes.isAfterTerrain(renderType)) return;
        ((SubmitNodeCollection) (Object) this).afterTerrain.submit(new ModelFeatureRenderer.Submit(renderType, poseStack.last().copy(), model, state,
                lightCoords, overlayCoords, tintedColor, sprite, null));
        callback.cancel();
    }
}
