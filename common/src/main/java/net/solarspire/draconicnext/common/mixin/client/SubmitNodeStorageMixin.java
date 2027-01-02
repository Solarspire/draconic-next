package net.solarspire.draconicnext.common.mixin.client;

import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import net.solarspire.draconicnext.common.client.shader.DeferredEffects;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sends Draconic Next effects to {@link DeferredEffects} under a shader pack. Here and not in {@link SubmitNodeCollection}:
 * Iris replaces the render types of block entities there, so ours could not be told apart.
 */
@Mixin(SubmitNodeStorage.class)
public abstract class SubmitNodeStorageMixin {
    @Inject(method = "submitCustomGeometry", at = @At("HEAD"), cancellable = true)
    private void draconicnext$holdEffects(PoseStack pose, RenderType type, SubmitNodeCollector.CustomGeometryRenderer renderer, CallbackInfo callback) {
        SubmitNodeCollection held = DeferredEffects.hold(type);
        if (held == null) return;
        draconicnext$hold(held, type, new CustomFeatureRenderer.Submit(pose.last().copy(), type, renderer));
        callback.cancel();
    }

    @Inject(method = "submitModel", at = @At("HEAD"), cancellable = true)
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void draconicnext$holdModelEffects(Model model, Object state, PoseStack pose, RenderType type, int light, int overlay, int tint,
            @Nullable TextureAtlasSprite sprite, int outline, ModelFeatureRenderer.@Nullable CrumblingOverlay crumbling, CallbackInfo callback) {
        SubmitNodeCollection held = DeferredEffects.hold(type);
        if (held == null) return;
        draconicnext$hold(held, type, new ModelFeatureRenderer.Submit(type, pose.last().copy(), model, state, light, overlay, tint, sprite, null));
        callback.cancel();
    }

    @Unique
    private static void draconicnext$hold(SubmitNodeCollection held, RenderType type, SubmitNode submit) {
        (DERenderTypes.isAfterTerrain(type) ? held.afterTerrain : held.solid).submit(submit);
    }
}
