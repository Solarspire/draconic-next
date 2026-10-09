package net.solarspire.draconicnext.common.mixin.client;

import net.solarspire.draconicnext.common.reactor.client.ReactorCollapseSky;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A collapsing reactor tints and glitches the sky colour, dims the stars and the sunrise glow, and whitens the sky at detonation. */
@Mixin(SkyRenderer.class)
public abstract class ReactorSkyMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void draconicnext$reactorCollapse(ClientLevel level, float partialTicks, Camera camera, SkyRenderState state, CallbackInfo callback) {
        ReactorCollapseSky.sky(state, partialTicks);
    }
}
