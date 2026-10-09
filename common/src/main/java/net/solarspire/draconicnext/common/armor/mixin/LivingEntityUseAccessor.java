package net.solarspire.draconicnext.common.armor.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets the world checks step a held item use tick by tick. */
@Mixin(LivingEntity.class)
public interface LivingEntityUseAccessor {
    @Accessor("useItemRemaining")
    void draconicnext$setUseItemRemaining(int remaining);
}
