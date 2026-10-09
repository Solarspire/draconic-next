package net.solarspire.draconicnext.common.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import java.util.List;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Vanilla inventory persistence and removal drops shared by fusion machines. */
public abstract class MachineInventory extends BlockEntity implements Container {
    protected final NonNullList<ItemStack> inventory;
    protected MachineInventory(BlockEntityType<?> type, BlockPos pos, BlockState state, int slots) {
        super(type, pos, state);
        inventory = NonNullList.withSize(slots, ItemStack.EMPTY);
    }
    @Override public int getContainerSize() { return inventory.size(); }
    @Override public boolean isEmpty() { return inventory.stream().allMatch(ItemStack::isEmpty); }
    @Override public ItemStack getItem(int slot) { return inventory.get(slot); }
    @Override public ItemStack removeItem(int slot, int count) {
        ItemStack removed = ContainerHelper.removeItem(inventory, slot, count);
        if (!removed.isEmpty()) inventoryChanged();
        return removed;
    }
    @Override public ItemStack removeItemNoUpdate(int slot) { return ContainerHelper.takeItem(inventory, slot); }
    @Override public void setItem(int slot, ItemStack stack) {
        inventory.set(slot, stack);
        stack.limitSize(getMaxStackSize(stack));
        inventoryChanged();
    }
    @Override public boolean stillValid(Player player) { return Container.stillValidBlockEntity(this, player); }
    @Override public void clearContent() { inventory.clear(); inventoryChanged(); }
    public void inventoryChanged() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }
    protected void consume(int slot, int count, List<ItemStack> overflow) {
        ItemStack original = getItem(slot);
        var template = original.getItem().getCraftingRemainder();
        original.shrink(count);
        if (template != null) {
            ItemStack remainder = template.create();
            remainder.setCount(remainder.getCount() * count);
            if (original.isEmpty()) {
                inventory.set(slot, remainder.split(Math.min(remainder.getCount(), remainder.getMaxStackSize())));
            }
            while (!remainder.isEmpty()) overflow.add(remainder.split(Math.min(remainder.getCount(), remainder.getMaxStackSize())));
        }
        inventoryChanged();
    }
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("items", ItemContainerContents.CODEC, ItemContainerContents.fromItems(inventory));
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        input.read("items", ItemContainerContents.CODEC).orElse(ItemContainerContents.EMPTY).copyInto(inventory);
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
