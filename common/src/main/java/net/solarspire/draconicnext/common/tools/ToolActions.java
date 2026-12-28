package net.solarspire.draconicnext.common.tools;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Area path flattening (shovel) and area tilling with land fill (hoe); each changed block costs one operation. */
final class ToolActions {
    private ToolActions() {}

    static InteractionResult flatten(ToolItem tool, UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        Level level = context.getLevel();
        ItemStack stack = context.getItemInHand();
        BlockPos origin = context.getClickedPos();
        Direction face = context.getClickedFace();
        if (!flattenBlock(tool, stack, player, level, origin, face)) {
            if (!level.getBlockState(origin).is(Blocks.DIRT_PATH)) return InteractionResult.FAIL;
        }
        if (player.isShiftKeyDown()) return InteractionResult.SUCCESS;
        int aoe = ConfigurableItem.integer(stack, "digAOE");
        for (BlockPos cursor : BlockPos.betweenClosed(origin.offset(-aoe, 0, -aoe), origin.offset(aoe, 0, aoe))) {
            if (cursor.equals(origin)) continue;
            BlockPos pos = cursor.immutable();
            if (level.isEmptyBlock(pos) || !level.getBlockState(pos.above()).canBeReplaced()) continue;
            flattenBlock(tool, stack, player, level, pos, face);
        }
        return InteractionResult.SUCCESS;
    }
    private static boolean flattenBlock(ToolItem tool, ItemStack stack, Player player, Level level, BlockPos pos, Direction face) {
        if (!tool.powered(stack) && !player.getAbilities().instabuild) return false;
        if (!player.mayUseItemAt(pos, face, stack) || !level.mayInteract(player, pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (face == Direction.DOWN || !state.is(Blocks.GRASS_BLOCK)) return false;
        // Only air and replaceable plants make way; anything else above would be deleted without a drop.
        BlockPos above = pos.above();
        BlockState cover = level.getBlockState(above);
        if (!cover.canBeReplaced() || !cover.isAir() && (!player.mayUseItemAt(above, face, stack) || !level.mayInteract(player, above))) return false;
        playSound(level, player, pos, SoundEvents.SHOVEL_FLATTEN.value());
        if (!level.isClientSide()) {
            // Plants above the new path are cleared.
            if (!level.isEmptyBlock(pos.above())) level.setBlock(pos.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(pos, Blocks.DIRT_PATH.defaultBlockState(), Block.UPDATE_ALL_IMMEDIATE);
            tool.spend(stack, tool.operationCost());
        }
        return true;
    }

    static InteractionResult till(ToolItem tool, UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        Level level = context.getLevel();
        ItemStack stack = context.getItemInHand();
        BlockPos origin = context.getClickedPos();
        Direction face = context.getClickedFace();
        if (!tillBlock(tool, stack, player, level, origin, face)) {
            if (!level.getBlockState(origin).is(Blocks.FARMLAND)) return InteractionResult.FAIL;
        }
        if (player.isShiftKeyDown()) return InteractionResult.SUCCESS;
        int aoe = ConfigurableItem.integer(stack, "digAOE");
        boolean fill = ConfigurableItem.flag(stack, "landFill");
        for (BlockPos cursor : BlockPos.betweenClosed(origin.offset(-aoe, 0, -aoe), origin.offset(aoe, 0, aoe))) {
            if (cursor.equals(origin)) continue;
            BlockPos pos = cursor.immutable();
            if (!fill && (level.isEmptyBlock(pos) || !level.isEmptyBlock(pos.above()))) continue;
            if (!level.isClientSide() && fill && level.mayInteract(player, pos) && player.mayUseItemAt(pos, Direction.UP, stack)) landFill(level, player, pos);
            tillBlock(tool, stack, player, level, pos, face);
        }
        return InteractionResult.SUCCESS;
    }
    /** Fills a one-block hole with dirt from the inventory and clears up to one block above the tilled layer. */
    private static void landFill(Level level, Player player, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        boolean openSpace = state.isAir() || state.canBeReplaced();
        boolean supported = level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP) || level.getBlockState(pos.below()).is(Blocks.FARMLAND);
        if (openSpace && supported && (player.getAbilities().instabuild || consumeDirt(player))) level.setBlock(pos, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
        BlockState above = level.getBlockState(pos.above()), twoAbove = level.getBlockState(pos.above(2));
        boolean soil = above.is(Blocks.DIRT) || above.is(Blocks.GRASS_BLOCK) || above.is(Blocks.FARMLAND);
        if (!above.isAir() && (soil || above.canBeReplaced()) && (twoAbove.isAir() || twoAbove.canBeReplaced())) {
            if (soil) returnSoil((ServerLevel) level, player, pos.above());
            level.setBlock(pos.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }
    /**
     * Gives the cleared soil back as dirt from a server task: a cancelled placement (NeoForge claim mods) restores the
     * block after the use returns, but would keep an item already dropped.
     */
    private static void returnSoil(ServerLevel level, Player player, BlockPos pos) {
        level.getServer().schedule(level.getServer().wrapRunnable(() -> {
            if (level.getBlockState(pos).isAir()) level.addFreshEntity(new ItemEntity(level, player.getX(), player.getY(), player.getZ(), new ItemStack(Items.DIRT)));
        }));
    }
    private static boolean consumeDirt(Player player) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot).is(Items.DIRT)) { inventory.removeItem(slot, 1); return true; }
        }
        return false;
    }
    private static boolean tillBlock(ToolItem tool, ItemStack stack, Player player, Level level, BlockPos pos, Direction face) {
        if (!tool.powered(stack) && !player.getAbilities().instabuild) return false;
        if (!player.mayUseItemAt(pos, face, stack) || !level.mayInteract(player, pos)) return false;
        if (face == Direction.DOWN || !level.isEmptyBlock(pos.above())) return false;
        BlockState state = level.getBlockState(pos);
        BlockState result;
        if (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT_PATH) || state.is(Blocks.DIRT)) result = Blocks.FARMLAND.defaultBlockState();
        else if (state.is(Blocks.COARSE_DIRT) || state.is(Blocks.ROOTED_DIRT)) result = Blocks.DIRT.defaultBlockState();
        else return false;
        playSound(level, player, pos, SoundEvents.HOE_TILL.value());
        if (!level.isClientSide()) {
            level.setBlock(pos, result, Block.UPDATE_ALL_IMMEDIATE);
            tool.spend(stack, tool.operationCost());
        }
        return true;
    }
    private static void playSound(Level level, Player player, BlockPos pos, SoundEvent sound) {
        level.playSound(player, pos, sound, SoundSource.BLOCKS, 1, 1);
    }
}
