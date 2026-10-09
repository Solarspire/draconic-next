package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.item.DislocatorItem;
import net.solarspire.draconicnext.common.transport.BoundDislocatorItem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** One dislocator on display. Basic dislocators regain a charge per recharge interval of rest; bound halves check in. */
public final class DislocatorPedestalBlockEntity extends MachineInventory {
    private int rested;
    public DislocatorPedestalBlockEntity(BlockPos pos, BlockState state) { super(DraconicNext.content().pedestalEntity.get(), pos, state, 1); }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) { return stack.getItem() instanceof DislocatorItem; }
    @Override public int getMaxStackSize() { return 1; }
    @Override public void inventoryChanged() {
        super.inventoryChanged();
        rested = 0;
        if (level instanceof ServerLevel server) BoundDislocatorItem.storedAt(server, worldPosition, getItem(0));
    }
    public static void tick(Level level, BlockPos pos, BlockState state, DislocatorPedestalBlockEntity pedestal) {
        ItemStack stack = pedestal.getItem(0);
        // Only the basic dislocator (not its advanced or bound subclasses) holds charges as durability.
        if (stack.getItem().getClass() != DislocatorItem.class || stack.getDamageValue() <= 0) { pedestal.rested = 0; return; }
        if (++pedestal.rested < DraconicNext.core().transportRules().pedestalRechargeInterval()) return;
        pedestal.rested = 0;
        stack.setDamageValue(stack.getDamageValue() - 1);
        pedestal.setChanged();
        level.sendBlockUpdated(pos, state, state, 2);
    }
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("rested", rested);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        rested = Math.max(0, input.getIntOr("rested", 0));
    }
}
