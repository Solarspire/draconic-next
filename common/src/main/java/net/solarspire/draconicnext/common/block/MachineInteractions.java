package net.solarspire.draconicnext.common.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

final class MachineInteractions {
    private MachineInteractions() {}
    static InteractionResult interact(Level level, BlockPos pos, Player player, ItemStack held,
            net.solarspire.draconicnext.common.menu.MachineMenu.Kind kind) {
        if (!level.mayInteract(player, pos) || !player.mayBuild()) return InteractionResult.FAIL;
        if (player.isShiftKeyDown()) return transfer(level, pos, player, held, 0);
        if (player instanceof net.minecraft.server.level.ServerPlayer server && level.getBlockEntity(pos) instanceof MachineInventory machine) {
            net.solarspire.draconicnext.common.menu.MachineMenu.open(server, machine, kind);
        }
        return InteractionResult.SUCCESS;
    }
    static InteractionResult transfer(Level level, BlockPos pos, Player player, ItemStack held, int slot) {
        if (!level.mayInteract(player, pos) || !player.mayBuild()) return InteractionResult.FAIL;
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof MachineInventory machine)) return InteractionResult.SUCCESS;
        if (held.isEmpty()) {
            ItemStack removed = machine.removeItem(slot, machine.getItem(slot).getCount());
            if (!player.getInventory().add(removed)) player.drop(removed, false, net.minecraft.util.Prediction.SERVER_ONLY);
        } else if (machine.canPlaceItem(slot, held)) {
            if (machine.getItem(slot).isEmpty()) machine.setItem(slot, held.split(1));
            else if (ItemStack.isSameItemSameComponents(held, machine.getItem(slot)) && machine.getItem(slot).getCount() < machine.getMaxStackSize(held)) {
                machine.getItem(slot).grow(1); held.shrink(1); machine.inventoryChanged();
            }
        }
        return InteractionResult.SUCCESS;
    }
}
