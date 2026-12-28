package net.solarspire.draconicnext.common.world;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.dimension.end.EnderDragonFight;
import net.minecraft.world.phys.Vec3;
import java.util.function.Supplier;

/**
 * Ender Dragon extras (docs/next/audit.md, "Dragon drops"): the dying dragon sheds draconium dust in four fountains
 * during its death animation, leaves a dragon heart where it finally bursts, and (optionally) a dragon egg on every
 * kill. Hooked from the world mixins.
 */
public final class DragonTweaks {
    /** Death-animation ticks at which a dust fountain fires; the dust is split evenly between them. */
    static final int[] DUST_WAVES = {20, 60, 100, 140};
    /** The first dragon of a world sheds half as much dust again. */
    static final double FIRST_KILL_BONUS = 1.5;

    private DragonTweaks() {}

    /** Called at the start of each dragon death tick, before vanilla increments {@code dragonDeathTime}. */
    public static void deathTick(ServerLevel level, EnderDragon dragon) {
        int time = dragon.dragonDeathTime;
        for (int wave = 0; wave < DUST_WAVES.length; wave++) {
            if (time == DUST_WAVES[wave]) dustFountain(level, dragon, wave);
        }
        if (time == 199) DragonHeartEntity.spawn(level, dragon.position());
    }

    /** Wave {@code wave}'s share of the dust, thrown up and outwards in an even ring with a little jitter. */
    static void dustFountain(ServerLevel level, EnderDragon dragon, int wave) {
        Supplier<Item> dust = DraconicNext.content().items.get("draconium_dust");
        int total = DraconicNext.config().world().dragonDustDrop();
        if (dust == null || total <= 0) return;
        var fight = dragon.getDragonFight();
        if (fight != null && !fight.hasPreviouslyKilledDragon()) total = (int) Math.round(total * FIRST_KILL_BONUS);
        int count = total / DUST_WAVES.length + (wave < total % DUST_WAVES.length ? 1 : 0);
        RandomSource random = level.getRandom();
        Vec3 at = dragon.position().add(0, 1.5, 0);
        double turn = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < count; i++) {
            double angle = turn + Math.PI * 2 * i / count + (random.nextDouble() - 0.5) * 0.4, out = 0.18 + random.nextDouble() * 0.17;
            ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(dust.get()));
            item.setDeltaMovement(Math.cos(angle) * out, 0.4 + random.nextDouble() * 0.2, Math.sin(angle) * out);
            level.addFreshEntity(item);
        }
    }

    /** Places the dragon egg on the exit portal when the fight had already been won before. */
    public static void respawnEgg(ServerLevel level, BlockPos fightOrigin) {
        if (!DraconicNext.config().world().dragonEggSpawnOverride()) return;
        level.setBlockAndUpdate(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, EnderDragonFight.getPodiumLocation(fightOrigin)),
                Blocks.DRAGON_EGG.defaultBlockState());
    }
}
