package net.solarspire.draconicnext.common.mixin.client;

import net.solarspire.draconicnext.common.client.shader.DeferredEffects;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the level depth from before water and stained glass for {@link DeferredEffects}. */
@Mixin(LevelRenderer.class)
public abstract class SolidDepthMixin {
    @Shadow @Final private LevelTargetBundle targets;
    @Unique private @Nullable RenderPass draconicnext$pass;

    @ModifyVariable(method = "executeClassicTransparency", at = @At("HEAD"), argsOnly = true)
    private RenderPass draconicnext$keepSolidDepth(RenderPass pass) {
        RenderPass next = DeferredEffects.beforeTranslucents(pass);
        draconicnext$pass = next == pass ? null : next;
        // The level binds this to its own pass, for translucent terrain.
        if (next != pass) next.setUniform("WaterMaskSampler", targets.waterMask.get().getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        return next;
    }

    @Inject(method = "executeClassicTransparency", at = @At("RETURN"))
    private void draconicnext$closePass(CallbackInfo callback) {
        if (draconicnext$pass != null) draconicnext$pass.close();
        draconicnext$pass = null;
    }
}
