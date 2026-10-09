package net.solarspire.draconicnext.common.machines.mixin;

import net.solarspire.draconicnext.common.machines.SoulHooks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Soul drop roll when a living entity drops its death loot. */
@Mixin(LivingEntity.class)
public abstract class LivingEntitySoulMixin {
    @Inject(method = "dropAllDeathLoot", at = @At("HEAD"))
    private void de$dropSoul(ServerLevel level, DamageSource source, CallbackInfo callback) {
        SoulHooks.onDeathLoot((LivingEntity) (Object) this, level, source);
    }
}
