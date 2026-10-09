package net.solarspire.draconicnext.common.world.mixin;

import net.solarspire.draconicnext.common.world.DragonTweaks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.dimension.end.EnderDragonFight;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional egg on every kill ({@code dragonEggSpawnOverride}); vanilla only places it for the first one. */
@Mixin(EnderDragonFight.class)
public abstract class EnderDragonFightMixin {
    @Shadow private ServerLevel level;
    @Shadow private BlockPos origin;
    @Unique private boolean de$respawnEgg;

    @Inject(method = "setDragonKilled", at = @At("HEAD"))
    private void de$checkRespawnEgg(EnderDragon dragon, CallbackInfo callback) {
        EnderDragonFight fight = (EnderDragonFight) (Object) this;
        de$respawnEgg = fight.hasPreviouslyKilledDragon() && dragon.getUUID().equals(fight.dragonUUID());
    }

    @Inject(method = "setDragonKilled", at = @At("TAIL"))
    private void de$placeEgg(EnderDragon dragon, CallbackInfo callback) {
        if (!de$respawnEgg) return;
        de$respawnEgg = false;
        DragonTweaks.respawnEgg(level, origin);
    }
}
