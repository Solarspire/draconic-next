package net.solarspire.draconicnext.common.armor.mixin;

import net.solarspire.draconicnext.common.armor.ArmorHandler;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A charged shield or draconic energy reserve prevents death before totems are checked. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityArmorMixin {
    @Inject(method = "checkTotemDeathProtection", at = @At("HEAD"), cancellable = true)
    private void de$lastStand(DamageSource source, CallbackInfoReturnable<Boolean> callback) {
        if ((Object) this instanceof Player player && ArmorHandler.onLethal(player, source)) callback.setReturnValue(true);
    }
}
