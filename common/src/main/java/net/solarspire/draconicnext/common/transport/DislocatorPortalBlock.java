package net.solarspire.draconicnext.common.transport;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Receptacle portal block. {@link #AXIS} is the plane normal. Entities inside are handed to the owning receptacle; a
 * missing receptacle or a broken frame collapses the portal. The edge flags select the glow strips of the block model
 * on sides that do not continue into more portal.
 */
public final class DislocatorPortalBlock extends BaseEntityBlock {
    public static final MapCodec<DislocatorPortalBlock> CODEC = simpleCodec(DislocatorPortalBlock::new);
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.AXIS;
    public static final BooleanProperty DRAW_UP = BooleanProperty.create("drawup"), DRAW_DOWN = BooleanProperty.create("drawdown"),
            DRAW_EAST = BooleanProperty.create("draweast"), DRAW_WEST = BooleanProperty.create("drawwest");
    private static final BooleanProperty[] EDGES = {DRAW_UP, DRAW_DOWN, DRAW_EAST, DRAW_WEST};
    public DislocatorPortalBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.X)
                .setValue(DRAW_UP, true).setValue(DRAW_DOWN, true).setValue(DRAW_EAST, true).setValue(DRAW_WEST, true));
    }
    /** The four in-plane neighbours, in the order of the model's up/down/east/west edge flags. */
    public static Direction[] around(Direction.Axis normal) {
        return switch (normal) {
            case X -> new Direction[]{Direction.UP, Direction.DOWN, Direction.SOUTH, Direction.NORTH};
            case Y -> new Direction[]{Direction.SOUTH, Direction.NORTH, Direction.EAST, Direction.WEST};
            case Z -> new Direction[]{Direction.UP, Direction.DOWN, Direction.EAST, Direction.WEST};
        };
    }
    private BlockState withEdges(BlockState state, BlockGetter level, BlockPos pos) {
        Direction[] directions = around(state.getValue(AXIS));
        for (int i = 0; i < EDGES.length; i++) state = state.setValue(EDGES[i], !level.getBlockState(pos.relative(directions[i])).is(this));
        return state;
    }
    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        BlockState edged = withEdges(state, level, pos);
        if (edged != state) level.setBlock(pos, edged, Block.UPDATE_CLIENTS);
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
            BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        return withEdges(super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random), level, pos);
    }
    @Override protected MapCodec<DislocatorPortalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(AXIS, DRAW_UP, DRAW_DOWN, DRAW_EAST, DRAW_WEST); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new DislocatorPortalBlockEntity(pos, state); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return Shapes.empty(); }
    @Override protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) { return ItemStack.EMPTY; }

    private static DislocatorReceptacleBlockEntity master(Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof DislocatorPortalBlockEntity portal && portal.master() != null
                && level.getBlockEntity(portal.master()) instanceof DislocatorReceptacleBlockEntity receptacle ? receptacle : null;
    }
    @Override protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean intersects) {
        if (level.isClientSide()) return;
        var receptacle = master(level, pos);
        if (receptacle != null) receptacle.handleEntity(entity);
    }
    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, Orientation orientation, boolean moved) {
        if (level.isClientSide()) return;
        var receptacle = master(level, pos);
        if (receptacle == null || !receptacle.active()) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            return;
        }
        Block frame = DraconicNext.content().blocks.get("infused_obsidian").get();
        for (Direction direction : around(state.getValue(AXIS))) {
            BlockState next = level.getBlockState(pos.relative(direction));
            if (!next.is(this) && !next.is(frame) && !(next.getBlock() instanceof DislocatorReceptacleBlock)) {
                receptacle.extinguish();
                if (level.getBlockState(pos).is(this)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                return;
            }
        }
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? createTickerHelper(type, TransportContent.get().portalEntity.get(), DislocatorPortalBlockEntity::clientTick) : null;
    }
}
