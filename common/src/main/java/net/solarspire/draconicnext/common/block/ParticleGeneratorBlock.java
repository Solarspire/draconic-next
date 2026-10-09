package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

public final class ParticleGeneratorBlock extends BaseEntityBlock {
    public static final BooleanProperty INVERTED = BooleanProperty.create("inverted");
    public static final MapCodec<ParticleGeneratorBlock> CODEC = simpleCodec(ParticleGeneratorBlock::new);
    public ParticleGeneratorBlock(Properties properties) { super(properties); registerDefaultState(stateDefinition.any().setValue(INVERTED, false)); }
    @Override protected MapCodec<ParticleGeneratorBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(INVERTED); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ParticleGeneratorBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, DraconicNext.content().particleGeneratorEntity.get(), ParticleGeneratorBlockEntity::tick);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.mayBuild() || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (player instanceof ServerPlayer serverPlayer) {
            if (player.isShiftKeyDown()) level.setBlock(pos, state.cycle(INVERTED), 3);
            else if (level.getBlockEntity(pos) instanceof ParticleGeneratorBlockEntity machine) net.solarspire.draconicnext.common.menu.ParticleMenu.open(serverPlayer, machine);
        }
        return InteractionResult.SUCCESS;
    }
}
