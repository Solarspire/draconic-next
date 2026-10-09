package net.solarspire.draconicnext.common.machines.mixin;

import net.solarspire.draconicnext.common.machines.SoulHooks;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** DE cores are plain items; using one on a vanilla spawner collects it as a stabilized spawner. */
@Mixin(Item.class)
public abstract class CoreSpawnerMixin {
    @Inject(method = "useOn", at = @At("HEAD"), cancellable = true)
    private void de$stabilizeSpawner(UseOnContext context, CallbackInfoReturnable<InteractionResult> callback) {
        InteractionResult result = SoulHooks.stabilize(context);
        if (result != null) callback.setReturnValue(result);
    }
}
