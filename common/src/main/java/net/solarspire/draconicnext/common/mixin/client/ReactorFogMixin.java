package net.solarspire.draconicnext.common.mixin.client;

import net.solarspire.draconicnext.common.reactor.client.ReactorCollapseSky;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The fog (and so the clear colour behind the sky) follows a collapsing reactor's light and its detonation flash. */
@Mixin(FogRenderer.class)
public abstract class ReactorFogMixin {
    @Inject(method = "setupFog", at = @At("RETURN"))
    private void draconicnext$reactorCollapse(Camera camera, int renderDistanceInChunks, DeltaTracker deltaTracker, float darkenWorldAmount,
            ClientLevel level, boolean shouldCreateBossFog, CallbackInfoReturnable<FogData> callback) {
        ReactorCollapseSky.fog(callback.getReturnValue(), deltaTracker.getGameTimeDeltaPartialTick(false));
    }
}
