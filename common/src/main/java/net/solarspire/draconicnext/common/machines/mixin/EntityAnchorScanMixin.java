package net.solarspire.draconicnext.common.machines.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.ValueInput;
import net.solarspire.draconicnext.common.machines.AnchorScan;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets the anchor check skip tags it has already searched. A new tag or loaded data asks for a new search. */
@Mixin(Entity.class)
public abstract class EntityAnchorScanMixin implements AnchorScan {
    @Unique private int de$cleanTags;
    @Override public int de$cleanTags() { return de$cleanTags; }
    @Override public void de$setCleanTags(int count) { de$cleanTags = count; }
    @Inject(method = "addTag", at = @At("HEAD"))
    private void de$tagAdded(String tag, CallbackInfoReturnable<Boolean> callback) { de$cleanTags = -1; }
    @Inject(method = "load", at = @At("HEAD"))
    private void de$tagsLoaded(ValueInput input, CallbackInfo callback) { de$cleanTags = -1; }
}
