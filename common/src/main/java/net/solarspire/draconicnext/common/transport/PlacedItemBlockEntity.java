package net.solarspire.draconicnext.common.transport;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.Containers;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

/**
 * Up to four stacks displayed flat against the supporting face, each turned in its own 45 degree steps. Layouts: one
 * centred, two side by side, three as two above one, four in a 2 x 2 grid. Positions are shared by the renderer and
 * click selection.
 */
public final class PlacedItemBlockEntity extends BlockEntity {
    public static final int SLOTS = 4;
    public static final int TURNS = 8;
    private static final double OFFSET = .2;
    private final List<ItemStack> stacks = new ArrayList<>();
    private final int[] rotation = new int[SLOTS];

    public PlacedItemBlockEntity(BlockPos pos, BlockState state) { super(TransportContent.get().placedItemEntity.get(), pos, state); }
    public List<ItemStack> stacks() { return stacks; }
    public int rotation(int index) { return rotation[index]; }
    public Direction support() { return getBlockState().getValue(PlacedItemBlock.FACING); }

    /** Inserts as much of {@code stack} as fits (merging first); returns whether anything was taken. */
    public boolean insert(ItemStack stack) {
        int before = stack.getCount();
        for (ItemStack existing : stacks) {
            if (ItemStack.isSameItemSameComponents(existing, stack) && existing.getCount() < existing.getMaxStackSize()) {
                int moved = Math.min(stack.getCount(), existing.getMaxStackSize() - existing.getCount());
                existing.grow(moved); stack.shrink(moved);
                if (stack.isEmpty()) break;
            }
        }
        if (!stack.isEmpty() && stacks.size() < SLOTS) stacks.add(stack.split(stack.getCount()));
        if (stack.getCount() != before) changed();
        return stack.getCount() != before;
    }
    public ItemStack take(int index) {
        if (index < 0 || index >= stacks.size()) return ItemStack.EMPTY;
        ItemStack removed = stacks.remove(index);
        for (int i = index; i < SLOTS - 1; i++) rotation[i] = rotation[i + 1];
        rotation[SLOTS - 1] = 0;
        if (stacks.isEmpty() && level != null) level.setBlock(worldPosition, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        else changed();
        return removed;
    }
    public List<ItemStack> takeAll() {
        List<ItemStack> all = new ArrayList<>(stacks);
        stacks.clear();
        return all;
    }
    public void rotate(int index) {
        if (index < 0 || index >= stacks.size()) return;
        rotation[index] = (rotation[index] + 1) % TURNS;
        changed();
    }
    private void changed() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }
    public boolean hasBlockItem() { return stacks.stream().anyMatch(stack -> stack.getItem() instanceof BlockItem); }

    /** Item centre in block-local coordinates for the current item count. */
    public Vec3 center(int index) {
        int count = stacks.size();
        double u = 0, v = 0;
        if (count == 2) u = index == 0 ? -OFFSET : OFFSET;
        else if (count == 3) {
            if (index < 2) { u = index == 0 ? -OFFSET : OFFSET; v = OFFSET; }
            else v = -OFFSET;
        } else if (count >= 4) { u = index % 2 == 0 ? -OFFSET : OFFSET; v = index < 2 ? OFFSET : -OFFSET; }
        Direction support = support();
        double depth = .46;
        Vec3 base = new Vec3(.5 + support.getStepX() * depth, .5 + support.getStepY() * depth, .5 + support.getStepZ() * depth);
        return switch (support.getAxis()) {
            case Y -> base.add(u, 0, v);
            case Z -> base.add(u, v, 0);
            case X -> base.add(0, v, u);
        };
    }
    /** Index of the item under a block-local hit point, or -1 for the bare base. */
    public int itemAt(Vec3 local) {
        double radius = stacks.size() == 1 ? .32 : .17;
        Direction.Axis normal = support().getAxis();
        for (int i = 0; i < stacks.size(); i++) {
            Vec3 delta = local.subtract(center(i));
            double du = normal == Direction.Axis.X ? delta.z : delta.x, dv = normal == Direction.Axis.Y ? delta.z : delta.y;
            if (Math.abs(du) <= radius && Math.abs(dv) <= radius) return i;
        }
        return -1;
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level != null) for (ItemStack stack : takeAll()) Containers.dropItemStack(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, stack);
        super.preRemoveSideEffects(pos, state);
    }
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("items", ItemStack.CODEC.listOf(), List.copyOf(stacks));
        output.store("rotation", Codec.INT.listOf(), java.util.Arrays.stream(rotation).boxed().toList());
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        stacks.clear();
        input.read("items", ItemStack.CODEC.listOf()).ifPresent(list -> list.stream().limit(SLOTS).map(ItemStack::copy).forEach(stacks::add));
        java.util.Arrays.fill(rotation, 0);
        input.read("rotation", Codec.INT.listOf()).ifPresent(list -> { for (int i = 0; i < Math.min(SLOTS, list.size()); i++) rotation[i] = Math.floorMod(list.get(i), TURNS); });
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
