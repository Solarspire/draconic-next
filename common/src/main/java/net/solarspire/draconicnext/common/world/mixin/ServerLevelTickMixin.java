package net.solarspire.draconicnext.common.world.mixin;

import net.solarspire.draconicnext.common.world.WorldTasks;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.function.BooleanSupplier;

/** Drives {@link WorldTasks} (chaos island implosion), reactor blast scars and ore retro generation at the end of each server level tick. */
@Mixin(ServerLevel.class)
public abstract class ServerLevelTickMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void de$worldTasks(BooleanSupplier haveTime, CallbackInfo callback) {
        WorldTasks.tick((ServerLevel) (Object) this);
        net.solarspire.draconicnext.common.world.scar.BlastScars.tick((ServerLevel) (Object) this);
        net.solarspire.draconicnext.common.world.OreRetroGen.tick((ServerLevel) (Object) this);
    }
}
