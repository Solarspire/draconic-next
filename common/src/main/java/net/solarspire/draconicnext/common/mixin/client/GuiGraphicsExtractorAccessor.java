package net.solarspire.draconicnext.common.mixin.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Loader-neutral access to the GUI render state, so custom {@code GuiElementRenderState}s (DE shader pipelines, sheared
 * quads, projected models) can be submitted. NeoForge exposes the same through {@code submitGuiElementRenderState}.
 */
@Mixin(GuiGraphicsExtractor.class)
public interface GuiGraphicsExtractorAccessor {
    @Accessor("guiRenderState")
    GuiRenderState draconicnext$guiRenderState();
}
