package net.solarspire.draconicnext.common.world.mixin;

import net.solarspire.draconicnext.common.world.DragonTweaks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Runs {@link DragonTweaks#deathTick} every death-animation tick (dust fountains, dragon heart). */
@Mixin(EnderDragon.class)
public abstract class EnderDragonDeathMixin {
    @Inject(method = "tickDeath", at = @At("HEAD"))
    private void de$deathDrops(CallbackInfo callback) {
        EnderDragon dragon = (EnderDragon) (Object) this;
        if (dragon.level() instanceof ServerLevel level) DragonTweaks.deathTick(level, dragon);
    }
}
