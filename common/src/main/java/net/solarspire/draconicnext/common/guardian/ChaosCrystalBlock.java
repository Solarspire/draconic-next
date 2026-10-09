package net.solarspire.draconicnext.common.guardian;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The chaos crystal at the centre of a chaos island. Unbreakable until its guardian is defeated; then it drops chaos
 * shards (loot table) and breaking it starts the island implosion. Placing one outside creative is punished.
 */
public final class ChaosCrystalBlock extends BaseEntityBlock {
    public static final MapCodec<ChaosCrystalBlock> CODEC = simpleCodec(ChaosCrystalBlock::new);

    public ChaosCrystalBlock(Properties properties) { super(properties); }

    @Override protected MapCodec<ChaosCrystalBlock> codec() { return CODEC; }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ChaosCrystalBlockEntity(pos, state); }

    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }


    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) return createTickerHelper(type, GuardianContent.get().chaosCrystalEntity.get(), ChaosCrystalBlockEntity::clientTick);
        return createTickerHelper(type, GuardianContent.get().chaosCrystalEntity.get(), ChaosCrystalBlockEntity::serverTick);
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof ChaosCrystalBlockEntity crystal && !crystal.isDefeated()) return 0;
        return super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (!(level instanceof ServerLevel server) || !(level.getBlockEntity(pos) instanceof ChaosCrystalBlockEntity crystal)) return;
        if (placer instanceof Player player && player.isCreative()) {
            crystal.lockPosition();
            crystal.setDefeated();
        } else if (placer != null) {
            placer.hurtServer(server, GuardianDamage.crystalMoved(server), Float.MAX_VALUE);
        }
    }
}
