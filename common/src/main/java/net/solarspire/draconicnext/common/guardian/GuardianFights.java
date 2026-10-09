package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.common.world.WorldTasks;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import java.util.UUID;

/**
 * Public entry points for the guardian fight.
 * <ul>
 * <li>{@link #start(ServerLevel, BlockPos)} arms a fight at a chaos island crystal. World generation calls it through
 * {@code ChaosIslandHooks}; it is idempotent per island and safe to call from any thread.</li>
 * <li>{@link #tick(ServerLevel)} advances all fights of a level. It runs from the world family's level-tick task
 * queue automatically; loaders may also call it at the end of each server level tick (double ticks are ignored).</li>
 * </ul>
 */
public final class GuardianFights {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Fights whose origins are this close are considered the same island. */
    public static final int SAME_ISLAND_RANGE = 16;

    private GuardianFights() {}

    /** The fight storage of a level; installs the per-level tick task on first access. */
    public static GuardianFightData data(ServerLevel level) {
        GuardianFightData data = level.getDataStorage().computeIfAbsent(GuardianFightData.TYPE);
        data.bind(level);
        if (!data.taskInstalled) {
            data.taskInstalled = true;
            WorldTasks.add(level, tickLevel -> {
                tick(tickLevel);
                return false;
            });
        }
        return data;
    }

    /**
     * Arms the guardian fight for the island whose chaos crystal sits at {@code islandCenter}. The fight waits for a
     * player to approach and then runs the summoning sequence. Calling it again for the same island (including an
     * island whose guardian was already defeated) does nothing. Places the chaos crystal if its chunk is loaded and the
     * position is empty.
     */
    public static void start(ServerLevel level, BlockPos islandCenter) {
        if (!level.getServer().isSameThread()) {
            BlockPos center = islandCenter.immutable();
            level.getServer().execute(() -> start(level, center));
            return;
        }
        GuardianFightData data = data(level);
        BlockPos center = islandCenter.immutable();
        if (data.isArmed(center) || findNear(level, center, SAME_ISLAND_RANGE) != null) return;
        create(level, center);
        if (level.isLoaded(center) && level.getBlockState(center).isAir()) {
            level.setBlock(center, GuardianContent.get().chaosCrystal.get().defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    /**
     * Creates a fight regardless of history (commands; no chaos crystal is placed).
     * Returns the existing fight on the same island if any.
     */
    public static GuardianFightManager create(ServerLevel level, BlockPos origin) {
        GuardianFightManager existing = findNear(level, origin, SAME_ISLAND_RANGE);
        if (existing != null) return existing;
        GuardianFightManager manager = GuardianFightManager.create(origin.immutable());
        data(level).add(level, manager);
        LOGGER.info("Armed chaos guardian fight at {} in {}", origin, level.dimension().identifier());
        return manager;
    }

    /** Advances every fight of the level once per game tick. */
    public static void tick(ServerLevel level) {
        GuardianFightData data = data(level);
        long time = level.getGameTime();
        if (data.lastTick == time) return;
        data.lastTick = time;
        data.tick();
    }

    public static @Nullable GuardianFightManager manager(ServerLevel level, UUID id) {
        for (GuardianFightManager manager : data(level).managers()) if (manager.id().equals(id)) return manager;
        return null;
    }

    public static @Nullable GuardianFightManager findForGuardian(ServerLevel level, UUID guardianId) {
        for (GuardianFightManager manager : data(level).managers()) if (guardianId.equals(manager.guardianId())) return manager;
        return null;
    }

    public static @Nullable GuardianFightManager findNear(ServerLevel level, BlockPos pos, int range) {
        for (GuardianFightManager manager : data(level).managers()) {
            if (manager.origin().distSqr(pos) <= (double) range * range) return manager;
        }
        return null;
    }
}
