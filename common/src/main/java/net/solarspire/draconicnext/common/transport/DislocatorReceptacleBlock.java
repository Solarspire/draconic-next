package net.solarspire.draconicnext.common.transport;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Dislocator receptacle: holds a dislocator and lights a portal inside an adjoining infused obsidian frame while it is
 * not powered by redstone. Using it with infused obsidian toggles the camouflage texture.
 */
public final class DislocatorReceptacleBlock extends BaseEntityBlock {
    public static final MapCodec<DislocatorReceptacleBlock> CODEC = simpleCodec(DislocatorReceptacleBlock::new);
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
    public static final BooleanProperty CAMO = BooleanProperty.create("camo");
    public DislocatorReceptacleBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ACTIVE, false).setValue(CAMO, false));
    }
    @Override protected MapCodec<DislocatorReceptacleBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(ACTIVE, CAMO); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new DislocatorReceptacleBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, TransportContent.get().receptacleEntity.get(), DislocatorReceptacleBlockEntity::tick);
    }

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!level.mayInteract(player, pos) || !player.mayBuild()) return InteractionResult.FAIL;
        if (held.is(DraconicNext.content().blocks.get("infused_obsidian").get().asItem())) {
            if (!level.isClientSide()) level.setBlock(pos, state.setValue(CAMO, !state.getValue(CAMO)), Block.UPDATE_ALL);
            return InteractionResult.SUCCESS;
        }
        return transfer(level, pos, player, held);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.mayInteract(player, pos) || !player.mayBuild()) return InteractionResult.FAIL;
        return transfer(level, pos, player, ItemStack.EMPTY);
    }
    /** Empty hand takes the dislocator out; a dislocator in hand goes in when the slot is free. */
    private static InteractionResult transfer(Level level, BlockPos pos, Player player, ItemStack held) {
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof DislocatorReceptacleBlockEntity receptacle)) return InteractionResult.SUCCESS;
        ItemStack stored = receptacle.getItem(0);
        if (held.isEmpty()) {
            if (stored.isEmpty()) return InteractionResult.PASS;
            ItemStack removed = receptacle.removeItem(0, stored.getCount());
            if (!player.getInventory().add(removed)) player.drop(removed, false);
        } else if (stored.isEmpty() && receptacle.canPlaceItem(0, held)) {
            receptacle.setItem(0, held.split(1));
        } else return InteractionResult.PASS;
        return InteractionResult.SUCCESS;
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, Orientation orientation, boolean moved) {
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof DislocatorReceptacleBlockEntity receptacle)) return;
        receptacle.redstone(level.hasNeighborSignal(pos));
    }
}
