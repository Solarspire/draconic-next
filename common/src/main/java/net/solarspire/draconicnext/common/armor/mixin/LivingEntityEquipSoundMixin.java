package net.solarspire.draconicnext.common.armor.mixin;

import net.solarspire.draconicnext.common.armor.DraconicArmorItem;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * DE armor updates its shield and energy components while worn (every tick while shields recharge). Vanilla treats any
 * component change as re-equipping and replays the equip sound; here it only plays when the item itself changes.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityEquipSoundMixin {
    @Inject(method = "onEquipItem", at = @At("HEAD"), cancellable = true)
    private void draconicnext$sameArmor(EquipmentSlot slot, ItemStack oldStack, ItemStack stack, CallbackInfo callback) {
        if (stack.getItem() instanceof DraconicArmorItem && oldStack.is(stack.getItem())) callback.cancel();
    }
}
