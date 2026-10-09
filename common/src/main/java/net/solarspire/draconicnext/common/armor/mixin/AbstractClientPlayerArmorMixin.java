package net.solarspire.draconicnext.common.armor.mixin;

import net.solarspire.draconicnext.common.armor.client.ArmorFov;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Client only. FOV correction for armor speed boosts and the DE bow zoom. */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerArmorMixin {
    @Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true)
    private void de$armorFov(boolean firstPerson, float effectScale, CallbackInfoReturnable<Float> callback) {
        callback.setReturnValue(ArmorFov.modify((AbstractClientPlayer) (Object) this, effectScale, callback.getReturnValueF()));
    }
}
