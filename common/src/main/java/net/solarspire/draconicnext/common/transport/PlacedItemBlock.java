package net.solarspire.draconicnext.common.transport;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.EnumMap;
import java.util.Map;

/**
 * Items placed in the world with the place-item key. {@link #FACING} points at the supporting block. Use takes the
 * clicked item (or everything when the base is clicked), sneak-use turns it by 45 degrees.
 */
public final class PlacedItemBlock extends BaseEntityBlock {
    public static final MapCodec<PlacedItemBlock> CODEC = simpleCodec(PlacedItemBlock::new);
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);
    static {
        double t = 1.5;
        SHAPES.put(Direction.DOWN, Block.box(1, 0, 1, 15, t, 15));
        SHAPES.put(Direction.UP, Block.box(1, 16 - t, 1, 15, 16, 15));
        SHAPES.put(Direction.NORTH, Block.box(1, 1, 0, 15, 15, t));
        SHAPES.put(Direction.SOUTH, Block.box(1, 1, 16 - t, 15, 15, 16));
        SHAPES.put(Direction.WEST, Block.box(0, 1, 1, t, 15, 15));
        SHAPES.put(Direction.EAST, Block.box(16 - t, 1, 1, 16, 15, 15));
    }
    public PlacedItemBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.DOWN));
    }
    @Override protected MapCodec<PlacedItemBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new PlacedItemBlockEntity(pos, state); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPES.get(state.getValue(FACING)); }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return state.rotate(mirror.getRotation(state.getValue(FACING))); }
    @Override protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
        return level.getBlockEntity(pos) instanceof PlacedItemBlockEntity placed && !placed.stacks().isEmpty() ? placed.stacks().get(0).copyWithCount(1) : ItemStack.EMPTY;
    }
    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return useWithoutItem(state, level, pos, player, hit);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.mayInteract(player, pos) || !player.mayBuild()) return InteractionResult.FAIL;
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof PlacedItemBlockEntity placed)) return InteractionResult.SUCCESS;
        int index = placed.itemAt(hit.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ()));
        if (player.isShiftKeyDown()) {
            if (index >= 0) {
                placed.rotate(index);
                level.playSound(null, pos, SoundEvents.ITEM_FRAME_ROTATE_ITEM, SoundSource.PLAYERS, 1, .9f + level.getRandom().nextFloat() * .2f);
            }
            return InteractionResult.SUCCESS;
        }
        if (index < 0) {
            for (ItemStack stack : placed.takeAll()) give(player, stack);
            level.removeBlock(pos, false);
        } else give(player, placed.take(index));
        return InteractionResult.SUCCESS;
    }
    private static void give(Player player, ItemStack stack) {
        if (!stack.isEmpty() && !player.getInventory().add(stack)) player.drop(stack, false);
    }
}
