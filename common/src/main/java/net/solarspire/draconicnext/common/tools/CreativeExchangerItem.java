package net.solarspire.draconicnext.common.tools;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import java.util.*;
import java.util.function.Consumer;

/**
 * Creative block exchanger. Sneak-use a block to select it, sneak-use air to clear the selection; use replaces a
 * connected patch of the clicked surface, attacking a block replaces that single block.
 */
public final class CreativeExchangerItem extends Item implements ConfigurableItem {
    public CreativeExchangerItem(Properties properties) { super(properties); }
    @Override public boolean isFoil(ItemStack stack) { return true; }
    @Override public List<ToolField> fields(ItemStack stack) {
        return List.of(ToolField.aoe("AOE", 20), ToolField.bool("replaceSame", false), ToolField.bool("replaceVisible", false), ToolField.bool("fillLogic", false));
    }
    private static BlockState selected(ItemStack stack) {
        return stack.getOrDefault(ToolsContent.get().exchangerBlock.get(), Blocks.AIR.defaultBlockState());
    }
    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (getPlayerPOVHitResult(level, player, ClipContext.Fluid.NONE).getType() == HitResult.Type.BLOCK || !player.isShiftKeyDown()) return InteractionResult.PASS;
        if (!level.isClientSide()) {
            player.getItemInHand(hand).remove(ToolsContent.get().exchangerBlock.get());
            player.sendSystemMessage(Component.translatable("message.draconicnext.exchanger_clear").withStyle(ChatFormatting.DARK_RED));
        }
        return InteractionResult.SUCCESS;
    }
    @Override public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        ItemStack stack = context.getItemInHand();
        BlockPos pos = context.getClickedPos();
        BlockState previous = level.getBlockState(pos);
        if (player.isShiftKeyDown()) {
            stack.set(ToolsContent.get().exchangerBlock.get(), previous);
            player.sendSystemMessage(Component.translatable("message.draconicnext.exchanger_selected", previous.getBlock().getName()).withStyle(ChatFormatting.GREEN));
            return InteractionResult.SUCCESS;
        }
        BlockState replacement = selected(stack);
        List<BlockPos> targets = blocksToReplace(stack, pos, level, context.getClickedFace());
        for (BlockPos target : targets) level.setBlock(target, replacement, Block.UPDATE_ALL);
        if (!targets.isEmpty()) level.levelEvent(2001, pos, Block.getId(replacement.isAir() ? previous : replacement));
        return InteractionResult.SUCCESS;
    }
    /** Left click replaces one block; without a selection the block breaks normally. */
    @Override public boolean canDestroyBlock(ItemStack stack, BlockState state, Level level, BlockPos pos, LivingEntity user) {
        BlockState replacement = selected(stack);
        if (replacement.isAir()) {
            if (level.isClientSide() && user instanceof Player player) player.sendSystemMessage(Component.translatable("message.draconicnext.exchanger_missing").withStyle(ChatFormatting.DARK_RED));
            return true;
        }
        if (replacement == state) return false;
        if (!level.isClientSide()) {
            level.setBlock(pos, replacement, Block.UPDATE_ALL);
            level.levelEvent(2001, pos, Block.getId(replacement));
        }
        return false;
    }
    @Override public boolean isCorrectToolForDrops(ItemStack stack, BlockState state) { return false; }

    /** Most blocks one use may replace. */
    static final int MAX_BLOCKS = 4096;

    /**
     * The patch of the clicked surface to replace: blocks in the clicked block's layer (perpendicular to the clicked
     * face), within a disc of radius AOE, reachable from the clicked block through edge- or corner-adjacent solid
     * blocks. A block is replaced when it is not air, has no block entity, is not already the selection, matches the
     * clicked block's type with {@code replaceSame} or {@code fillLogic}, and with {@code replaceVisible} has an exposed
     * front (its neighbour on the clicked side does not fully occlude it). With {@code fillLogic} the patch also only
     * grows through blocks that are replaced, so it stops at the edge of the clicked material.
     */
    public static List<BlockPos> blocksToReplace(ItemStack stack, BlockPos origin, Level level, Direction side) {
        int radius = ConfigurableItem.integer(stack, "AOE");
        boolean same = ConfigurableItem.flag(stack, "replaceSame"), visible = ConfigurableItem.flag(stack, "replaceVisible"), fill = ConfigurableItem.flag(stack, "fillLogic");
        BlockState selection = selected(stack);
        Block originBlock = level.getBlockState(origin).getBlock();
        Direction.Axis normal = side.getAxis();
        Direction[] across = Arrays.stream(Direction.values()).filter(direction -> direction.getAxis() != normal).toArray(Direction[]::new);
        long reach = (long) radius * radius + radius;
        List<BlockPos> result = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>(List.of(origin));
        ArrayDeque<BlockPos> frontier = new ArrayDeque<>(List.of(origin));
        while (!frontier.isEmpty() && result.size() < MAX_BLOCKS) {
            BlockPos pos = frontier.poll();
            BlockState state = level.getBlockState(pos);
            boolean replace = !state.isAir() && !state.hasBlockEntity() && state != selection && (!(same || fill) || state.is(originBlock))
                    && (!visible || !level.getBlockState(pos.relative(side)).isSolidRender());
            if (replace) result.add(pos);
            if (state.isAir() || (fill && !replace && !pos.equals(origin))) continue;
            for (int i = 0; i < across.length; i++) {
                for (int j = i; j < across.length; j++) {
                    if (j != i && across[j].getAxis() == across[i].getAxis()) continue;
                    BlockPos next = j == i ? pos.relative(across[i]) : pos.relative(across[i]).relative(across[j]);
                    long dx = next.getX() - origin.getX(), dy = next.getY() - origin.getY(), dz = next.getZ() - origin.getZ();
                    if (dx * dx + dy * dy + dz * dz > reach || !level.isLoaded(next) || !seen.add(next)) continue;
                    frontier.add(next);
                }
            }
        }
        return result;
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        BlockState state = selected(stack);
        tooltip.accept(state.isAir() ? Component.translatable("message.draconicnext.exchanger_clear").withStyle(ChatFormatting.DARK_RED)
                : Component.translatable("message.draconicnext.exchanger_selected", state.getBlock().getName()).withStyle(ChatFormatting.GREEN));
        for (int line = 0; line < 4; line++) tooltip.accept(Component.translatable("info.draconicnext.exchanger." + line).withStyle(line < 2 ? ChatFormatting.BLUE : ChatFormatting.AQUA));
        tooltip.accept(Component.translatable("info.draconicnext.exchanger.warning").withStyle(ChatFormatting.DARK_RED));
    }
}
