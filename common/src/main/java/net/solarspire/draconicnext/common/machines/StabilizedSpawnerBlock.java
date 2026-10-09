package net.solarspire.draconicnext.common.machines;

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
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;

/** Mob-safe spawner cage; a soul selects the mob, cores select the tier and redstone disables it. */
public final class StabilizedSpawnerBlock extends BaseEntityBlock {
    public static final MapCodec<StabilizedSpawnerBlock> CODEC = simpleCodec(StabilizedSpawnerBlock::new);
    public StabilizedSpawnerBlock(Properties properties) { super(properties); }
    @Override protected MapCodec<StabilizedSpawnerBlock> codec() { return CODEC; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new StabilizedSpawnerBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) return createTickerHelper(type, MachinesContent.get().spawnerEntity.get(), StabilizedSpawnerBlockEntity::clientTick);
        return createTickerHelper(type, MachinesContent.get().spawnerEntity.get(), StabilizedSpawnerBlockEntity::serverTick);
    }
    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!level.mayInteract(player, pos) || !player.mayBuild()) return InteractionResult.FAIL;
        return level.getBlockEntity(pos) instanceof StabilizedSpawnerBlockEntity spawner ? spawner.use(player, hand, held) : InteractionResult.TRY_WITH_EMPTY_HAND;
    }
    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, Orientation orientation, boolean moving) {
        super.neighborChanged(state, level, pos, neighbor, orientation, moving);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof StabilizedSpawnerBlockEntity spawner) spawner.updatePowered();
    }
    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof StabilizedSpawnerBlockEntity spawner) spawner.updatePowered();
    }
}
