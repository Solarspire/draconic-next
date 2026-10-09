package net.solarspire.draconicnext.common.mixin.client;

import net.solarspire.draconicnext.common.guardian.client.GuardianBossBar;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.network.chat.Component;
import net.minecraft.world.BossEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the guardian's custom bar (aegis and health lanes, crystal icon, glitch mode) in place of the vanilla bar, and
 * the Devourer hand-off title after the bars.
 */
@Mixin(BossHealthOverlay.class)
public abstract class GuardianBossBarMixin {
    @Inject(method = "extractBar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IILnet/minecraft/world/BossEvent;)V", at = @At("HEAD"), cancellable = true)
    private void draconicnext$guardianBar(GuiGraphicsExtractor graphics, int x, int y, BossEvent event, CallbackInfo callback) {
        if (GuardianBossBar.extractBar(graphics, x, y, event)) callback.cancel();
    }

    @Redirect(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"))
    private void draconicnext$guardianName(GuiGraphicsExtractor graphics, Font font, Component name, int x, int y, int colour) {
        GuardianBossBar.extractName(graphics, font, name, x, y, colour);
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("TAIL"))
    private void draconicnext$guardianTitle(GuiGraphicsExtractor graphics, CallbackInfo callback) {
        GuardianBossBar.extractOverlay(graphics);
    }
}
