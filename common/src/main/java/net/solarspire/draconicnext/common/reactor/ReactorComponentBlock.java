package net.solarspire.draconicnext.common.reactor;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Reactor stabilizer or energy injector. FACING points at the core; sneak-placing reverses it. */
public final class ReactorComponentBlock extends BaseEntityBlock {
    public static final MapCodec<ReactorComponentBlock> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            propertiesCodec(), Codec.BOOL.fieldOf("injector").forGetter(ReactorComponentBlock::injector)).apply(instance, ReactorComponentBlock::new));
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    private final boolean injector;
    public ReactorComponentBlock(Properties properties, boolean injector) {
        super(properties); this.injector = injector;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP));
    }
    public boolean injector() { return injector; }
    @Override protected MapCodec<ReactorComponentBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var direction = context.getNearestLookingDirection().getOpposite();
        if (context.getPlayer() != null && context.getPlayer().isShiftKeyDown()) direction = direction.getOpposite();
        return defaultBlockState().setValue(FACING, direction);
    }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return rotate(state, mirror.getRotation(state.getValue(FACING))); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (!injector) return super.getShape(state, level, pos, context);
        // The injector is a thin plate on the face away from the core.
        return switch (state.getValue(FACING)) {
            case DOWN -> Block.box(0, 14, 0, 16, 16, 16);
            case UP -> Block.box(0, 0, 0, 16, 2, 16);
            case NORTH -> Block.box(0, 0, 14, 16, 16, 16);
            case SOUTH -> Block.box(0, 0, 0, 16, 16, 2);
            case WEST -> Block.box(14, 0, 0, 16, 16, 16);
            case EAST -> Block.box(0, 0, 0, 2, 16, 16);
        };
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ReactorComponentBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, DraconicNext.content().reactor.componentEntity.get(),
                level.isClientSide() ? ReactorComponentBlockEntity::clientTick : ReactorComponentBlockEntity::tick);
    }
    /** Drawn by its block entity renderer with the animated box models; the block model only supplies particles. */
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof ReactorComponentBlockEntity component) component.pokeCore();
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.mayBuild() || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof ReactorComponentBlockEntity component) component.open(server);
        return InteractionResult.SUCCESS;
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return level.getBlockEntity(pos) instanceof ReactorComponentBlockEntity component ? component.power() : 0;
    }
}
