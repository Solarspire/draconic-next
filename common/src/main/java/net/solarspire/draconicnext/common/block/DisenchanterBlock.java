package net.solarspire.draconicnext.common.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public final class DisenchanterBlock extends BaseEntityBlock {
    public static final MapCodec<DisenchanterBlock> CODEC = simpleCodec(DisenchanterBlock::new);
    public DisenchanterBlock(Properties properties) { super(properties); }
    @Override protected MapCodec<DisenchanterBlock> codec() { return CODEC; }
    private static final net.minecraft.world.phys.shapes.VoxelShape SHAPE = net.minecraft.world.level.block.Block.box(0, 0, 0, 16, 12, 16);
    @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos,
            net.minecraft.world.phys.shapes.CollisionContext context) { return SHAPE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new DisenchanterBlockEntity(pos, state); }
    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return MachineInteractions.interact(level, pos, player, held, net.solarspire.draconicnext.common.menu.MachineMenu.Kind.DISENCHANTER);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return MachineInteractions.interact(level, pos, player, ItemStack.EMPTY, net.solarspire.draconicnext.common.menu.MachineMenu.Kind.DISENCHANTER);
    }
}
