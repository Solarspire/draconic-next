package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.EnumMap;
import java.util.Map;

/** Relay and direct energy crystals; the crystal, base and effects are drawn by the block entity renderer. */
public final class CrystalRelayBlock extends BaseEntityBlock {
    public static final net.minecraft.world.level.block.state.properties.EnumProperty<Direction> FACING =
            net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty OUTPUT =
            net.minecraft.world.level.block.state.properties.BooleanProperty.create("output");
    public static final MapCodec<CrystalRelayBlock> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            propertiesCodec(), Codec.intRange(0, 3).fieldOf("tier").forGetter(block -> block.tier),
            Codec.BOOL.optionalFieldOf("direct", false).forGetter(block -> block.direct)
    ).apply(instance, CrystalRelayBlock::new));
    /** A standing crystal, or the half crystal on its attached face. */
    private static final VoxelShape CRYSTAL = Block.box(6, 2, 6, 10, 14, 10);
    private static final Map<Direction, VoxelShape> DIRECT = new EnumMap<>(Direction.class);
    static {
        DIRECT.put(Direction.DOWN, Block.box(5.6, 0, 5.6, 10.4, 6.8, 10.4));
        DIRECT.put(Direction.UP, Block.box(5.6, 9.2, 5.6, 10.4, 16, 10.4));
        DIRECT.put(Direction.NORTH, Block.box(5.6, 5.6, 0, 10.4, 10.4, 6.8));
        DIRECT.put(Direction.SOUTH, Block.box(5.6, 5.6, 9.2, 10.4, 10.4, 16));
        DIRECT.put(Direction.WEST, Block.box(0, 5.6, 5.6, 6.8, 10.4, 10.4));
        DIRECT.put(Direction.EAST, Block.box(9.2, 5.6, 5.6, 16, 10.4, 10.4));
    }
    private final int tier;
    private final boolean direct;

    public CrystalRelayBlock(Properties properties, int tier) { this(properties, tier, false); }
    public CrystalRelayBlock(Properties properties, int tier, boolean direct) {
        super(properties); this.tier = tier; this.direct = direct;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.DOWN).setValue(OUTPUT, false));
    }
    public int tier() { return tier; }
    public boolean direct() { return direct; }
    @Override protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, OUTPUT);
    }
    @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace().getOpposite());
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return direct ? DIRECT.get(state.getValue(FACING)) : CRYSTAL;
    }
    @Override protected MapCodec<CrystalRelayBlock> codec() { return CODEC; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new CrystalBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, DraconicNext.content().relayEntity.get(),
                level.isClientSide() ? CrystalBlockEntity::clientTick : CrystalBlockEntity::tick);
    }
    /** Binder clicks go to the binder rather than the block. */
    @Override protected InteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
            net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        return stack.getItem() instanceof net.solarspire.draconicnext.common.item.CrystalBinderItem ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
    }
    /** Sneak-use toggles a direct crystal between input and output; otherwise the crystal screen opens. */
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.getOffhandItem().getItem() instanceof net.solarspire.draconicnext.common.item.CrystalBinderItem) return InteractionResult.PASS;
        if (!level.mayInteract(player, pos) || !player.mayBuild()) return InteractionResult.FAIL;
        if (direct && player.isShiftKeyDown()) {
            if (!level.isClientSide()) level.setBlock(pos, state.cycle(OUTPUT), 3);
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof CrystalBlockEntity crystal) {
            net.solarspire.draconicnext.common.wireless.CrystalMenu.open(serverPlayer, pos,
                    net.solarspire.draconicnext.common.wireless.CrystalMenu.title(net.solarspire.draconicnext.common.wireless.CrystalMenu.type(crystal), tier));
        }
        return InteractionResult.SUCCESS;
    }
}
