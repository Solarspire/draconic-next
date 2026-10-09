package net.solarspire.draconicnext.common.world;

import net.solarspire.draconicnext.api.world.WorldgenRules;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.config.DEConfig;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import java.util.Optional;

/**
 * Ender comet (docs/next/chaos-worldgen.md section 2.5). The structure set offers every End chunk; the
 * 1 in {@code cometRarity} roll, origin and island exclusions and the config toggles apply here. Comets dive toward
 * the nearest chaos island, so their heads point the way.
 */
public final class EnderCometStructure extends Structure {
    public static final MapCodec<EnderCometStructure> CODEC = simpleCodec(EnderCometStructure::new);

    public EnderCometStructure(StructureSettings settings) { super(settings); }

    @Override protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        DEConfig.World config = DraconicNext.config().world();
        if (!config.worldGenEnabled() || !config.generateEnderComets()) return Optional.empty();
        ChunkPos chunk = context.chunkPos();
        WorldgenRules rules = DraconicNext.core().worldgenRules();
        long seed = context.seed();
        if (!rules.cometAllowed(seed, chunk.getMinBlockX(), chunk.getMinBlockZ(), config.chaosIslandSeparation(), config.chaosIslandSize())) {
            return Optional.empty();
        }
        WorldgenRandom random = context.random();
        if (random.nextInt(Math.max(1, config.cometRarity())) != 0) return Optional.empty();
        int y = 40 + random.nextInt(150);
        int centerX = chunk.getMinBlockX() + 8, centerZ = chunk.getMinBlockZ() + 8;
        var target = rules.nearestChaosIsland(seed, centerX, centerZ, config.chaosIslandSeparation(), config.chaosIslandSize());
        WorldgenRules.CometPlan plan = rules.planComet(random.nextLong(), centerX, y, centerZ, target);
        return Optional.of(new GenerationStub(new BlockPos(centerX, y, centerZ), builder -> builder.addPiece(new EnderCometPiece(plan))));
    }

    @Override public StructureType<?> type() { return WorldContent.ENDER_COMET_TYPE; }
}
