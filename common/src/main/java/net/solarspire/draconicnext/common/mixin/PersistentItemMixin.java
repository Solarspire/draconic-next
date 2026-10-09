package net.solarspire.draconicnext.common.mixin;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

/** Keeps native item physics, pickup, merging and persistence instead of cloning ItemEntity. */
@Mixin(ItemEntity.class)
public abstract class PersistentItemMixin {
    @Unique private static final TagKey<Item> DE_PERSISTENT = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("draconicnext", "persistent_drops"));
    @Inject(method = "tick", at = @At("HEAD"))
    private void de$keepLifetime(CallbackInfo callback) {
        var entity = (ItemEntity) (Object) this;
        if (entity.getItem().is(DE_PERSISTENT)) entity.setUnlimitedLifetime();
    }
    @Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
    private void de$protectItem(ServerLevel level, DamageSource damage, float amount, CallbackInfoReturnable<Boolean> callback) {
        if (((ItemEntity) (Object) this).getItem().is(DE_PERSISTENT) && !damage.is(DamageTypes.FELL_OUT_OF_WORLD)) callback.setReturnValue(false);
    }
}
