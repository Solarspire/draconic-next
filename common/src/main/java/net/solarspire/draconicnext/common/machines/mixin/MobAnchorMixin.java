package net.solarspire.draconicnext.common.machines.mixin;

import net.solarspire.draconicnext.common.machines.StabilizedSpawnerBlockEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Releases stabilized spawner mobs from their temporary persistence, wherever they are and whatever became of the spawner. */
@Mixin(Mob.class)
public abstract class MobAnchorMixin {
    @Inject(method = "checkDespawn", at = @At("HEAD"))
    private void de$releaseAnchor(CallbackInfo callback) { StabilizedSpawnerBlockEntity.releaseAnchor((Mob) (Object) this); }
    /** Anyone else asking for persistence (name tag, conversion, another mod) keeps it for good. */
    @Inject(method = "setPersistenceRequired", at = @At("HEAD"))
    private void de$keepPersistence(CallbackInfo callback) { StabilizedSpawnerBlockEntity.unanchor((Mob) (Object) this); }
}
