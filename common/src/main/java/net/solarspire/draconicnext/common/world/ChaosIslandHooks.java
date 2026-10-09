package net.solarspire.draconicnext.common.world;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.config.DEConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import java.util.Objects;
import java.util.function.BiConsumer;
import org.jspecify.annotations.Nullable;

/**
 * Seams between chaos island generation and the guardian fight. The guardian family installs its fight starter
 * with {@link #setIslandGenerated}; island generation calls it on the server thread once the chaos crystal chunk
 * generates. The starter must be idempotent.
 */
public final class ChaosIslandHooks {
    private static volatile BiConsumer<ServerLevel, BlockPos> islandGenerated = (level, center) -> {};

    private ChaosIslandHooks() {}

    /** Installs the fight starter, e.g. {@code ChaosIslandHooks.setIslandGenerated(GuardianFights::start)}. */
    public static void setIslandGenerated(BiConsumer<ServerLevel, BlockPos> hook) { islandGenerated = Objects.requireNonNull(hook); }

    static void islandGenerated(ServerLevel level, BlockPos center) { islandGenerated.accept(level, center); }

    /** Y level of the chaos crystal; the island is built around it. */
    public static int islandY() {
        return DraconicNext.core().worldgenRules().chaosIslandY(DraconicNext.config().world().chaosIslandYOffset());
    }

    /** Crystal position of the chaos island nearest to the block column in a world with the given seed, or null near the origin. */
    public static @Nullable BlockPos nearestIsland(long worldSeed, int blockX, int blockZ) {
        DEConfig.World config = DraconicNext.config().world();
        return DraconicNext.core().worldgenRules()
                .nearestChaosIsland(worldSeed, blockX, blockZ, config.chaosIslandSeparation(), config.chaosIslandSize())
                .map(site -> new BlockPos(site.x(), islandY(), site.z())).orElse(null);
    }
}
