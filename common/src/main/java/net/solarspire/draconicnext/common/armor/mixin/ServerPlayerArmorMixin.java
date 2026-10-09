package net.solarspire.draconicnext.common.armor.mixin;

import net.solarspire.draconicnext.common.armor.ArmorPlayer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The shield toggle and the last stand cooldown survive death and dimension changes. */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerArmorMixin {
    @Inject(method = "restoreFrom", at = @At("TAIL"))
    private void de$keepShieldState(ServerPlayer original, boolean alive, CallbackInfo callback) {
        ArmorPlayer self = ArmorPlayer.of((ServerPlayer) (Object) this), old = ArmorPlayer.of(original);
        self.de$setShieldsDisabled(old.de$shieldsDisabled());
        self.de$setEmergencyCooldown(old.de$emergencyCooldown());
        if (alive) self.de$setEntropy(old.de$entropy());
    }
}
