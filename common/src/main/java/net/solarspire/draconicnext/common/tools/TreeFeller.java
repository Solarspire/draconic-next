package net.solarspire.draconicnext.common.tools;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.AABB;
import java.util.*;

/**
 * Axe tree felling (docs/next/gear.md section 3): holding use on a log cuts connected logs (all 26 neighbours) at the
 * tier's rate per tick, nearest to the start first, up to the tier's limit; releasing or finishing moves the drops to the
 * player. State is server-thread only and weakly keyed by player.
 */
final class TreeFeller {
    private static final Map<Player, Harvest> ACTIVE = new WeakHashMap<>();
    private TreeFeller() {}

    static InteractionResult start(ToolItem axe, UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || player.isShiftKeyDown() || context.getHand() != InteractionHand.MAIN_HAND
                || !context.getLevel().getBlockState(context.getClickedPos()).is(BlockTags.LOGS)) return InteractionResult.PASS;
        player.startUsingItem(context.getHand());
        if (player instanceof ServerPlayer server && context.getLevel() instanceof ServerLevel level) {
            finish(server);
            ACTIVE.put(server, new Harvest(axe, server, level, context.getItemInHand(), context.getClickedPos().immutable()));
        }
        return InteractionResult.CONSUME;
    }
    static void tick(LivingEntity entity, ItemStack stack) {
        Harvest harvest = entity instanceof Player player ? ACTIVE.get(player) : null;
        if (harvest == null) return;
        if (harvest.stack != stack || harvest.player.getMainHandItem() != stack || !harvest.player.isAlive() || harvest.tick()) {
            finish(entity);
            entity.stopUsingItem();
        }
    }
    static void finish(LivingEntity entity) {
        Harvest harvest = entity instanceof Player player ? ACTIVE.remove(player) : null;
        if (harvest != null) harvest.finish();
    }

    private static final class Harvest {
        private final ToolItem axe;
        private final ServerPlayer player;
        private final ServerLevel level;
        private final ItemStack stack;
        private final ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
        private final Set<BlockPos> visited = new HashSet<>();
        private final boolean showHarvest;
        private final int limit, radius, rate;
        private int collected, minX, minY, minZ, maxX, maxY, maxZ;

        Harvest(ToolItem axe, ServerPlayer player, ServerLevel level, ItemStack stack, BlockPos start) {
            this.axe = axe; this.player = player; this.level = level; this.stack = stack;
            this.limit = ToolItem.rules().treeHarvestLimit(axe.tier());
            this.radius = ToolItem.rules().treeConnectionRadius();
            this.rate = ToolItem.rules().treeFellRate(axe.tier());
            this.showHarvest = ConfigurableItem.flag(stack, "showHarvestIndicator");
            frontier.add(start); visited.add(start);
            minX = maxX = start.getX(); minY = maxY = start.getY(); minZ = maxZ = start.getZ();
        }
        /** Breaks the next wave of logs; returns true when the harvest is complete. */
        boolean tick() {
            for (int i = 0; i < rate && !frontier.isEmpty(); i++) {
                if (collected >= limit) return true;
                if (!axe.powered(stack) && !player.getAbilities().instabuild) return true;
                BlockPos pos = frontier.poll();
                if (!level.isLoaded(pos) || !level.getBlockState(pos).is(BlockTags.LOGS) || !level.mayInteract(player, pos)) continue;
                // The log's own texture swells and fades where it is about to be cut.
                if (showHarvest) level.sendParticles(net.solarspire.draconicnext.common.particle.CustomParticleOptions.effect(
                        net.solarspire.draconicnext.common.particle.CustomParticleOptions.Kind.AXE_SELECTION, -1, 1, 0, 0, 0, 0),
                        true, true, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 0, 0, 0, 0, 0);
                ToolItem.breaking(ToolItem.Breaking.FELLING);
                boolean broken;
                try { broken = player.gameMode.destroyBlock(pos); } finally { ToolItem.breaking(ToolItem.Breaking.NONE); }
                if (!broken) continue;
                collected++;
                minX = Math.min(minX, pos.getX()); minY = Math.min(minY, pos.getY()); minZ = Math.min(minZ, pos.getZ());
                maxX = Math.max(maxX, pos.getX()); maxY = Math.max(maxY, pos.getY()); maxZ = Math.max(maxZ, pos.getZ());
                for (BlockPos cursor : BlockPos.betweenClosed(pos.offset(-radius, -radius, -radius), pos.offset(radius, radius, radius))) {
                    BlockPos next = cursor.immutable();
                    if (visited.add(next) && level.isLoaded(next) && level.getBlockState(next).is(BlockTags.LOGS)) frontier.add(next);
                }
            }
            return frontier.isEmpty();
        }
        void finish() {
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS,
                    1, 0.9F + level.getRandom().nextFloat() * 0.2F);
            ToolItem.collectDrops(level, player, new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1).inflate(2), List.of(), false);
        }
    }
}
