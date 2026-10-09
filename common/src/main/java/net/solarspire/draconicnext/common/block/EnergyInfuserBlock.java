package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public final class EnergyInfuserBlock extends BaseEntityBlock {
    public static final MapCodec<EnergyInfuserBlock> CODEC = simpleCodec(EnergyInfuserBlock::new);
    public EnergyInfuserBlock(Properties properties) { super(properties); }
    @Override protected MapCodec<EnergyInfuserBlock> codec() { return CODEC; }
    private static final net.minecraft.world.phys.shapes.VoxelShape SHAPE = net.minecraft.world.level.block.Block.box(0, 0, 0, 16, 6, 16);
    @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos,
            net.minecraft.world.phys.shapes.CollisionContext context) { return SHAPE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new EnergyInfuserBlockEntity(pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) return createTickerHelper(type, DraconicNext.content().infuserEntity.get(), (l, p, s, infuser) -> ClientEffectHooks.tick(infuser));
        return createTickerHelper(type, DraconicNext.content().infuserEntity.get(), EnergyInfuserBlockEntity::tick);
    }
    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return MachineInteractions.interact(level, pos, player, held, net.solarspire.draconicnext.common.menu.MachineMenu.Kind.INFUSER);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return MachineInteractions.interact(level, pos, player, ItemStack.EMPTY, net.solarspire.draconicnext.common.menu.MachineMenu.Kind.INFUSER);
    }
}
