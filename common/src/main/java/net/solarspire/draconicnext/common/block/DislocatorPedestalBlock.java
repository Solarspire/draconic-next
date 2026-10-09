package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.api.transport.TransportRules.Use;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.item.DislocatorItem;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Dislocator pedestal (docs/next/transport.md section 3): use travels with the resting dislocator under the pedestal
 * cost rules, sneak-use inserts or takes it, wool below muffles the jump. Basic dislocators recharge while resting.
 * {@link #ROTATION} turns the block model in sixteen steps to face the placer.
 */
public final class DislocatorPedestalBlock extends BaseEntityBlock {
    public static final MapCodec<DislocatorPedestalBlock> CODEC = simpleCodec(DislocatorPedestalBlock::new);
    public static final IntegerProperty ROTATION = IntegerProperty.create("rotation", 0, 15);
    private static final VoxelShape SHAPE = Block.box(4, 0, 4, 12, 13, 12);
    public DislocatorPedestalBlock(Properties properties) { super(properties); registerDefaultState(stateDefinition.any().setValue(ROTATION, 0)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(ROTATION); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(ROTATION, Math.floorMod(Math.round(context.getRotation() / 22.5f) + 8, 16));
    }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(ROTATION, rotation.rotate(state.getValue(ROTATION), 16)); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return state.setValue(ROTATION, mirror.mirror(state.getValue(ROTATION), 16)); }
    @Override protected MapCodec<DislocatorPedestalBlock> codec() { return CODEC; }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new DislocatorPedestalBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, DraconicNext.content().pedestalEntity.get(), DislocatorPedestalBlockEntity::tick);
    }

    private InteractionResult interact(Level level, BlockPos pos, Player player, ItemStack held) {
        if (!level.mayInteract(player, pos) || !player.mayBuild()) return InteractionResult.FAIL;
        if (!player.isShiftKeyDown() && level.getBlockEntity(pos) instanceof DislocatorPedestalBlockEntity pedestal
                && pedestal.getItem(0).getItem() instanceof DislocatorItem dislocator) {
            if (player instanceof ServerPlayer user) {
                boolean audible = !level.getBlockState(pos.below()).is(BlockTags.WOOL);
                if (dislocator.dislocate(pedestal.getItem(0), user, user, InteractionHand.MAIN_HAND, Use.PEDESTAL, audible) != null) pedestal.setChanged();
            }
            return InteractionResult.SUCCESS;
        }
        return MachineInteractions.transfer(level, pos, player, held, 0);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) { return interact(level, pos, player, ItemStack.EMPTY); }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) { return interact(level, pos, player, stack); }
}
