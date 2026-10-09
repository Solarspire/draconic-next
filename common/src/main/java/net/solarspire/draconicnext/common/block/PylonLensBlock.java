package net.solarspire.draconicnext.common.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The glass of a formed energy pylon (docs/next/energy-core.md section 5). A pylon turns the glass above or below it
 * into this block, which draws nothing so only the pylon's sphere shows. Using it switches the pylon between input and
 * output; breaking it drops the glass; without a pylon beside it, it turns back into glass.
 */
public final class PylonLensBlock extends Block {
    public static final MapCodec<PylonLensBlock> CODEC = simpleCodec(PylonLensBlock::new);
    public PylonLensBlock(Properties properties) { super(properties); }
    @Override protected MapCodec<PylonLensBlock> codec() { return CODEC; }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) { return new ItemStack(Items.GLASS); }

    /** The pylon this lens belongs to (the lens sits directly above or below it), or null. */
    public static BlockPos pylon(LevelReader level, BlockPos lens) {
        for (BlockPos pos : new BlockPos[]{lens.below(), lens.above()}) {
            if (level.getBlockEntity(pos) instanceof EnergyPylonBlockEntity pylon && pylon.lens() != 0) return pos;
        }
        return null;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        BlockPos pylon = pylon(level, pos);
        if (pylon == null || !player.mayBuild() || !level.mayInteract(player, pylon)) return InteractionResult.PASS;
        if (!level.isClientSide()) {
            BlockState pylonState = level.getBlockState(pylon);
            boolean output = !pylonState.getValue(EnergyStructureBlock.OUTPUT);
            level.setBlock(pylon, pylonState.setValue(EnergyStructureBlock.OUTPUT, output), 3);
            level.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.6F, output ? 1.4F : 0.9F);
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, Orientation orientation, boolean moving) {
        super.neighborChanged(state, level, pos, neighbor, orientation, moving);
        if (!level.isClientSide() && pylon(level, pos) == null) level.setBlock(pos, Blocks.GLASS.defaultBlockState(), 3);
    }
}
