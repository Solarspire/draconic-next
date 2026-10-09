package net.solarspire.draconicnext.common.machines;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Replacement for the weather controller and sun dial; a redstone signal triggers the configured action. */
public final class CelestialManipulatorBlock extends BaseEntityBlock {
    public static final MapCodec<CelestialManipulatorBlock> CODEC = simpleCodec(CelestialManipulatorBlock::new);
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 13, 15);
    public CelestialManipulatorBlock(Properties properties) { super(properties); }
    @Override protected MapCodec<CelestialManipulatorBlock> codec() { return CODEC; }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new CelestialManipulatorBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) return createTickerHelper(type, MachinesContent.get().celestialEntity.get(), CelestialManipulatorBlockEntity::clientTick);
        return createTickerHelper(type, MachinesContent.get().celestialEntity.get(), CelestialManipulatorBlockEntity::serverTick);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof CelestialManipulatorBlockEntity manipulator) CelestialMenu.open(server, manipulator);
        return InteractionResult.SUCCESS;
    }
    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, Orientation orientation, boolean moving) {
        super.neighborChanged(state, level, pos, neighbor, orientation, moving);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof CelestialManipulatorBlockEntity manipulator) manipulator.redstone(level.hasNeighborSignal(pos));
    }
}
