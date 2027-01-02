package net.solarspire.draconicnext.common.mixin.client;

import net.solarspire.draconicnext.common.client.shader.DeferredEffects;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.renderer.LevelRenderer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the level depth from before water and stained glass for {@link DeferredEffects}. */
@Mixin(LevelRenderer.class)
public abstract class SolidDepthMixin {
    @Unique private @Nullable RenderPass draconicnext$pass;

    @ModifyVariable(method = "executeClassicTransparency", at = @At("HEAD"), argsOnly = true)
    private RenderPass draconicnext$keepSolidDepth(RenderPass pass) {
        RenderPass next = DeferredEffects.beforeTranslucents(pass);
        draconicnext$pass = next == pass ? null : next;
        return next;
    }

    @Inject(method = "executeClassicTransparency", at = @At("RETURN"))
    private void draconicnext$closePass(CallbackInfo callback) {
        if (draconicnext$pass != null) draconicnext$pass.close();
        draconicnext$pass = null;
    }
}
