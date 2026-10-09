package net.solarspire.draconicnext.common.machines;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Basic and advanced entity detectors: an energy-powered scanning pulse sets a redstone output from the entity count. */
public final class EntityDetectorBlock extends BaseEntityBlock {
    public static final MapCodec<EntityDetectorBlock> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            propertiesCodec(), Codec.BOOL.fieldOf("advanced").forGetter(block -> block.advanced)).apply(instance, EntityDetectorBlock::new));
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 2, 15);
    private final boolean advanced;
    public EntityDetectorBlock(Properties properties, boolean advanced) { super(properties); this.advanced = advanced; }
    public boolean advanced() { return advanced; }
    @Override protected MapCodec<EntityDetectorBlock> codec() { return CODEC; }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new EntityDetectorBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) return createTickerHelper(type, MachinesContent.get().detectorEntity.get(), EntityDetectorBlockEntity::clientTick);
        return createTickerHelper(type, MachinesContent.get().detectorEntity.get(), EntityDetectorBlockEntity::serverTick);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof EntityDetectorBlockEntity detector) DetectorMenu.open(server, detector);
        return InteractionResult.SUCCESS;
    }
    @Override protected boolean isSignalSource(BlockState state) { return true; }
    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return level.getBlockEntity(pos) instanceof EntityDetectorBlockEntity detector ? detector.output() : 0;
    }
    @Override protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) { return getSignal(state, level, pos, direction); }
}
