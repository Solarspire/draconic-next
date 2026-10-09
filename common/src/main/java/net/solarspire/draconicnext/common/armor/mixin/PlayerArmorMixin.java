package net.solarspire.draconicnext.common.armor.mixin;

import net.solarspire.draconicnext.common.armor.ArmorHandler;
import net.solarspire.draconicnext.common.armor.ArmorPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** DE armor tick, shield damage hook and the saved per-player shield state. */
@Mixin(Player.class)
public abstract class PlayerArmorMixin implements ArmorPlayer {
    @Unique private static final String DE_SHIELDS_DISABLED = "draconicnext:shields_disabled";
    @Unique private static final String DE_ENTROPY = "draconicnext:shield_entropy";
    @Unique private static final String DE_EMERGENCY = "draconicnext:emergency_cooldown";
    @Unique private boolean de$shieldsDisabled, de$armorFlight;
    @Unique private float de$entropy;
    @Unique private int de$emergencyCooldown;

    @Override public boolean de$shieldsDisabled() { return de$shieldsDisabled; }
    @Override public void de$setShieldsDisabled(boolean disabled) { de$shieldsDisabled = disabled; }
    @Override public boolean de$armorFlight() { return de$armorFlight; }
    @Override public void de$setArmorFlight(boolean flight) { de$armorFlight = flight; }
    @Override public float de$entropy() { return de$entropy; }
    @Override public void de$setEntropy(float entropy) { de$entropy = Float.isFinite(entropy) ? Math.clamp(entropy, 0F, 1F) : 0; }
    @Override public int de$emergencyCooldown() { return de$emergencyCooldown; }
    @Override public void de$setEmergencyCooldown(int ticks) { de$emergencyCooldown = Math.max(0, ticks); }

    @Inject(method = "tick", at = @At("HEAD"))
    private void de$armorTick(CallbackInfo callback) { ArmorHandler.tick((Player) (Object) this); }

    @Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
    private void de$armorHurt(ServerLevel level, DamageSource source, float amount, CallbackInfoReturnable<Boolean> callback) {
        if (ArmorHandler.onHurt((Player) (Object) this, level, source, amount)) callback.setReturnValue(false);
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void de$saveShieldState(ValueOutput output, CallbackInfo callback) {
        if (de$shieldsDisabled) output.putBoolean(DE_SHIELDS_DISABLED, true);
        if (de$entropy > 0) output.putFloat(DE_ENTROPY, de$entropy);
        if (de$emergencyCooldown > 0) output.putInt(DE_EMERGENCY, de$emergencyCooldown);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void de$loadShieldState(ValueInput input, CallbackInfo callback) {
        de$shieldsDisabled = input.getBooleanOr(DE_SHIELDS_DISABLED, false);
        de$setEntropy(input.getFloatOr(DE_ENTROPY, 0));
        de$setEmergencyCooldown(input.getIntOr(DE_EMERGENCY, 0));
    }
}
