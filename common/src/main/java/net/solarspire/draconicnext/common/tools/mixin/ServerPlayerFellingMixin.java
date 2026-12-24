package net.solarspire.draconicnext.common.tools.mixin;

import net.solarspire.draconicnext.common.tools.TreeFeller;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A tree harvest holds its level, so it is dropped when its player leaves. */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerFellingMixin {
    @Inject(method = "disconnect", at = @At("HEAD"))
    private void draconicnext$stopFelling(CallbackInfo callback) { TreeFeller.forget((ServerPlayer) (Object) this); }
}
