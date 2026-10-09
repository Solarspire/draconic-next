package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.EnumMap;
import java.util.Map;

/** Fusion crafting core (tier -1) and the four injector tiers (docs/next/fusion.md): shapes, interaction and redstone. */
public final class FusionBlock extends BaseEntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final MapCodec<FusionBlock> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            propertiesCodec(), Codec.intRange(-1, 3).fieldOf("tier").forGetter(block -> block.tier)
    ).apply(instance, FusionBlock::new));
    private static final VoxelShape CORE_SHAPE = Block.box(1, 1, 1, 15, 15, 15);
    private static final Map<Direction, VoxelShape> INJECTOR_SHAPES = new EnumMap<>(Direction.class);
    static {
        // A 10px pedestal standing on the face opposite its facing.
        INJECTOR_SHAPES.put(Direction.UP, Block.box(1, 0, 1, 15, 10, 15));
        INJECTOR_SHAPES.put(Direction.DOWN, Block.box(1, 6, 1, 15, 16, 15));
        INJECTOR_SHAPES.put(Direction.NORTH, Block.box(1, 1, 6, 15, 15, 16));
        INJECTOR_SHAPES.put(Direction.SOUTH, Block.box(1, 1, 0, 15, 15, 10));
        INJECTOR_SHAPES.put(Direction.WEST, Block.box(6, 1, 1, 16, 15, 15));
        INJECTOR_SHAPES.put(Direction.EAST, Block.box(0, 1, 1, 10, 15, 15));
    }
    private final int tier;
    public FusionBlock(Properties properties, int tier) {
        super(properties);
        this.tier = tier;
        registerDefaultState(stateDefinition.any().setValue(FACING, tier < 0 ? Direction.NORTH : Direction.UP));
    }
    public int tier() { return tier; }
    @Override protected MapCodec<FusionBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getNearestLookingDirection().getOpposite());
    }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return rotate(state, mirror.getRotation(state.getValue(FACING))); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return tier < 0 ? CORE_SHAPE : INJECTOR_SHAPES.get(state.getValue(FACING));
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return tier < 0 ? new FusionCoreBlockEntity(pos, state) : new FusionInjectorBlockEntity(pos, state);
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (tier >= 0) return null;
        if (level.isClientSide()) return createTickerHelper(type, DraconicNext.content().fusionCoreEntity.get(), (l, p, s, core) -> ClientEffectHooks.tick(core));
        return createTickerHelper(type, DraconicNext.content().fusionCoreEntity.get(), FusionCoreBlockEntity::tick);
    }

    // ---- Redstone: rising-edge start, banded comparator output ----

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, Orientation orientation, boolean moving) {
        super.neighborChanged(state, level, pos, neighbor, orientation, moving);
        if (tier < 0 && !level.isClientSide() && level.getBlockEntity(pos) instanceof FusionCoreBlockEntity core) core.redstone(level.hasNeighborSignal(pos));
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return tier < 0; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return tier < 0 && level.getBlockEntity(pos) instanceof FusionCoreBlockEntity core ? core.comparatorOutput() : 0;
    }

    // ---- Interaction ----

    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return interact(level, pos, player, held);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return interact(level, pos, player, ItemStack.EMPTY);
    }
    private InteractionResult interact(Level level, BlockPos pos, Player player, ItemStack held) {
        if (!level.mayInteract(player, pos) || !player.mayBuild()) return InteractionResult.FAIL;
        if (!(player instanceof ServerPlayer serverPlayer) || !(level.getBlockEntity(pos) instanceof MachineInventory machine)) return InteractionResult.SUCCESS;
        if (machine instanceof FusionInjectorBlockEntity injector) return injector.use(serverPlayer, held);
        if (machine instanceof FusionCoreBlockEntity && !player.isShiftKeyDown()) {
            net.solarspire.draconicnext.common.menu.MachineMenu.open(serverPlayer, machine,
                    net.solarspire.draconicnext.common.menu.MachineMenu.Kind.FUSION);
            return InteractionResult.SUCCESS;
        }
        if (machine instanceof FusionCoreBlockEntity core && player.isShiftKeyDown() && held.isEmpty()) {
            boolean started = core.startCrafting();
            serverPlayer.sendSystemMessage(Component.translatable(started ? "message.draconicnext.fusion_started" : "message.draconicnext.fusion_failed"), true);
            return InteractionResult.SUCCESS;
        }
        int slot = held.isEmpty() && !machine.getItem(1).isEmpty() ? 1 : 0;
        return MachineInteractions.transfer(level, pos, player, held, slot);
    }
}
