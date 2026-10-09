package net.solarspire.draconicnext.common.tools.mixin;

import net.solarspire.draconicnext.common.tools.DraconicSpearItem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A jab with a wyvern or draconic spear ends in its built-in lunge, where vanilla runs post-piercing enchantment effects. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityLungeMixin {
    @Inject(method = "postPiercingAttack", at = @At("HEAD"))
    private void draconicnext$lunge(CallbackInfo callback) {
        if (!((Object) this instanceof ServerPlayer player)) return;
        ItemStack stack = player.getMainHandItem();
        if (stack.getItem() instanceof DraconicSpearItem spear) spear.lunge(player, stack);
    }
}
