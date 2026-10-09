package net.solarspire.draconicnext.common.mixin.client;

import net.solarspire.draconicnext.common.reactor.client.ReactorFlash;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the reactor detonation flash over the whole HUD, after everything else. */
@Mixin(Hud.class)
public abstract class ReactorFlashHudMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V", at = @At("TAIL"))
    private void draconicnext$reactorFlash(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo callback) {
        ReactorFlash.render(graphics);
    }
}
