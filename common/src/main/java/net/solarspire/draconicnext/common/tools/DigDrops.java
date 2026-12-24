package net.solarspire.draconicnext.common.tools;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import java.util.*;

/**
 * The drops and experience one area dig or tree harvest added to the world. What was already lying there, and other
 * players' drops, are never touched: call {@link #watch} before breaking and {@link #record} right after. Items merge
 * between stacks, so no more of a kind is ever taken than the dig produced.
 */
final class DigDrops {
    /** Loot already in the world, with a copy of its stack as last seen (empty for experience). */
    private final Map<Entity, ItemStack> older = new HashMap<>();
    private final Set<Entity> produced = new LinkedHashSet<>();
    /** How many of each kind the dig produced and has not handed over yet. */
    private final List<ItemStack> budget = new ArrayList<>();

    private static boolean loot(Entity entity) { return entity instanceof ItemEntity || entity instanceof ExperienceOrb; }
    private static ItemStack contents(Entity entity) { return entity instanceof ItemEntity item && item.isAlive() ? item.getItem().copy() : ItemStack.EMPTY; }

    void watch(ServerLevel level, AABB box) {
        // The margin also covers older items drifting into the box meanwhile.
        for (Entity entity : level.getEntities((Entity) null, box.inflate(1), DigDrops::loot)) {
            if (!produced.contains(entity)) older.putIfAbsent(entity, contents(entity));
        }
    }
    void record(ServerLevel level, AABB box) {
        List<ItemStack> found = new ArrayList<>();
        for (Entity entity : level.getEntities((Entity) null, box, DigDrops::loot)) {
            if (!older.containsKey(entity) && produced.add(entity) && entity instanceof ItemEntity item) tally(found, item.getItem(), item.getItem().getCount());
        }
        // An older stack that shrank may have merged into one of the stacks just found: those items are not this dig's.
        older.replaceAll((entity, seen) -> {
            ItemStack now = contents(entity);
            if (now.getCount() >= seen.getCount()) return seen;
            tally(found, seen, now.getCount() - seen.getCount());
            return now;
        });
        found.forEach(stack -> tally(budget, stack, stack.getCount()));
    }
    private static void tally(List<ItemStack> list, ItemStack kind, int count) {
        for (ItemStack entry : list) {
            if (ItemStack.isSameItemSameComponents(entry, kind)) {
                entry.setCount(Math.max(0, entry.getCount() + count));
                return;
            }
        }
        if (count > 0) list.add(kind.copyWithCount(count));
    }
    /** Takes up to the stack's count from what is left of its kind. */
    private int take(ItemStack stack) {
        for (ItemStack entry : budget) {
            if (ItemStack.isSameItemSameComponents(entry, stack)) {
                int taken = Math.min(entry.getCount(), stack.getCount());
                entry.shrink(taken);
                return taken;
            }
        }
        return 0;
    }
    /** Moves what the dig produced to the player, voiding junk. */
    void collect(ServerLevel level, Player player, List<ItemStack> junk, boolean componentSensitive) {
        if (!player.isAlive() || player.level() != level) return;
        for (Entity entity : produced) {
            if (!entity.isAlive() || entity.level() != level) continue;
            if (!(entity instanceof ItemEntity item)) {
                entity.setPos(player.getX(), player.getY(), player.getZ());
                continue;
            }
            ItemStack drop = item.getItem();
            int taken = take(drop);
            if (taken == 0) continue;
            boolean voided = junk.stream().anyMatch(filter -> componentSensitive ? ItemStack.isSameItemSameComponents(filter, drop) : ItemStack.isSameItem(filter, drop));
            if (taken < drop.getCount()) {
                // Older items merged into this stack stay where they are.
                ItemStack rest = drop.copy(), part = rest.split(taken);
                item.setItem(rest);
                if (voided) continue;
                item = new ItemEntity(level, player.getX(), player.getY(), player.getZ(), part);
                level.addFreshEntity(item);
            } else if (voided) {
                item.discard();
                continue;
            }
            item.setPos(player.getX(), player.getY(), player.getZ());
            item.setNoPickUpDelay();
        }
    }
}
