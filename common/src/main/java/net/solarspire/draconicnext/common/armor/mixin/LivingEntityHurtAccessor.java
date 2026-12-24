package net.solarspire.draconicnext.common.armor.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The damage that follow-up hits during invulnerability are measured against. */
@Mixin(LivingEntity.class)
public interface LivingEntityHurtAccessor {
    @Accessor("lastHurt")
    float draconicnext$lastHurt();
    @Accessor("lastHurt")
    void draconicnext$setLastHurt(float amount);
}
