package net.solarspire.draconicnext.common.mixin.transport;

import net.solarspire.draconicnext.common.transport.client.TransportClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Client only: sneak + wheel with an advanced dislocator cycles its destinations instead of the hotbar. */
@Mixin(MouseHandler.class)
public abstract class DislocatorScrollMixin {
    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void de$scrollDislocator(long window, double xOffset, double yOffset, CallbackInfo callback) {
        Minecraft minecraft = Minecraft.getInstance();
        if (window == minecraft.getWindow().handle() && minecraft.gui.overlay() == null && TransportClient.scroll(yOffset)) callback.cancel();
    }
}
