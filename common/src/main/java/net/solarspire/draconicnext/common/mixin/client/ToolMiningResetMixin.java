package net.solarspire.draconicnext.common.mixin.client;

import net.solarspire.draconicnext.common.tools.ToolItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * DE tools change components while mining (energy drain, power state). Vanilla compares all components and would
 * restart the dig every update, so block breaking only resets when the item itself changes.
 */
@Mixin(MultiPlayerGameMode.class)
public abstract class ToolMiningResetMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow private BlockPos destroyBlockPos;
    @Shadow private ItemStack destroyingItem;
    @Inject(method = "sameDestroyTarget", at = @At("HEAD"), cancellable = true)
    private void draconicnext$sameTool(BlockPos pos, CallbackInfoReturnable<Boolean> result) {
        if (minecraft.player == null || !(destroyingItem.getItem() instanceof ToolItem)) return;
        result.setReturnValue(pos.equals(destroyBlockPos) && minecraft.player.getMainHandItem().is(destroyingItem.getItem()));
    }
}
