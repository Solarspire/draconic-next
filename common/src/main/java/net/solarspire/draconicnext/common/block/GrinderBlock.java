package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.menu.MachineMenu;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;

public final class GrinderBlock extends BaseEntityBlock {
    public static final MapCodec<GrinderBlock> CODEC = simpleCodec(GrinderBlock::new);
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
    public GrinderBlock(Properties properties) { super(properties); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ACTIVE, false)); }
    @Override protected MapCodec<GrinderBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, ACTIVE); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) { return defaultBlockState().setValue(FACING, context.getHorizontalDirection()); }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return rotate(state, mirror.getRotation(state.getValue(FACING))); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new GrinderBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, DraconicNext.content().grinderEntity.get(), GrinderBlockEntity::tick);
    }
    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return interact(level, pos, player, held);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return interact(level, pos, player, ItemStack.EMPTY);
    }
    private InteractionResult interact(Level level, BlockPos pos, Player player, ItemStack held) {
        if (!player.isShiftKeyDown()) return MachineInteractions.interact(level, pos, player, held, MachineMenu.Kind.GRINDER);
        if (!player.mayBuild() || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (level.isClientSide() && level.getBlockEntity(pos) instanceof GrinderBlockEntity grinder) {
            var box = grinder.killBox();
            // Outline the work area with cyan dots every half block along its twelve edges.
            var particle = net.solarspire.draconicnext.common.particle.CustomParticleOptions.effect(
                    net.solarspire.draconicnext.common.particle.CustomParticleOptions.Kind.LINE_INDICATOR, 0xff00ffff, 1, 100, 0, 0, 0, 0, 0);
            double[] min = {box.minX, box.minY, box.minZ}, max = {box.maxX, box.maxY, box.maxZ};
            for (int axis = 0; axis < 3; axis++) for (int corner = 0; corner < 4; corner++) {
                double[] point = new double[3];
                int other = 0;
                for (int i = 0; i < 3; i++) if (i != axis) point[i] = (corner >> other++ & 1) == 0 ? min[i] : max[i];
                for (double along = min[axis]; along <= max[axis] + 1e-6; along += .5) {
                    point[axis] = along;
                    level.addAlwaysVisibleParticle(particle, point[0], point[1], point[2], 0, 0, 0);
                }
            }
        }
        return InteractionResult.SUCCESS;
    }
}
