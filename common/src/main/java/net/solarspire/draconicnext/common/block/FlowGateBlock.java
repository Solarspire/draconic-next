package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.common.menu.MachineMenu;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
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

public final class FlowGateBlock extends BaseEntityBlock {
    public static final MapCodec<FlowGateBlock> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            propertiesCodec(), Codec.BOOL.fieldOf("fluid").forGetter(FlowGateBlock::fluid)).apply(instance, FlowGateBlock::new));
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    private final boolean fluid;
    public FlowGateBlock(Properties properties, boolean fluid) { super(properties); this.fluid = fluid; registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)); }
    public boolean fluid() { return fluid; }
    @Override protected MapCodec<FlowGateBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var direction = context.getNearestLookingDirection().getOpposite();
        if (context.getPlayer() != null && context.getPlayer().isShiftKeyDown()) direction = direction.getOpposite();
        return defaultBlockState().setValue(FACING, direction);
    }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return rotate(state, mirror.getRotation(state.getValue(FACING))); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new FlowGateBlockEntity(pos, state); }
    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return interact(level, pos, player);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) { return interact(level, pos, player); }
    private InteractionResult interact(Level level, BlockPos pos, Player player) {
        if (!player.mayBuild() || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (player instanceof net.minecraft.server.level.ServerPlayer server && level.getBlockEntity(pos) instanceof FlowGateBlockEntity gate)
            MachineMenu.open(server, gate, fluid ? MachineMenu.Kind.FLUID_GATE : MachineMenu.Kind.FLUX_GATE);
        return InteractionResult.SUCCESS;
    }
}
