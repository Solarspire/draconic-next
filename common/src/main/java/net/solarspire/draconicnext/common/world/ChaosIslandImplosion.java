package net.solarspire.draconicnext.common.world;

import net.solarspire.draconicnext.api.world.WorldgenRules;
import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/**
 * Collapse of a chaos island after its crystal breaks (docs/next/chaos-worldgen.md section 2.6): a 700 tick wind-up
 * that matches the guardian family's implosion effect, then an outside-in collapse that erases the island column by
 * column within a fixed block budget per tick, pulls survivors toward the heart and ends with a crush at the core.
 * The chaos crystal owner calls {@link #start}; if it returns false (disabled by {@code disableChaosIslandExplosion})
 * the caller simply removes the crystal.
 */
public final class ChaosIslandImplosion {
    /** Age at which the client effect ({@code chaos_implosion}) plays its final boom; the collapse starts here. */
    private static final int WIND_UP = 700;
    private static final int BLOCK_BUDGET = 32_768;
    private static final int FALLING_BLOCKS_PER_TICK = 4;
    private static final float SHEAR_DAMAGE = 20F;
    private static final float CRUSH_DAMAGE = 200F;
    private static final double SHEAR_WIDTH = 6;
    /**
     * Sound volume for the implosion's heartbeat, boom, rumble and crush: Minecraft hears a sound out to 16 blocks per
     * point of volume, so this carries about 1,500 blocks, across the whole island and well beyond it.
     */
    public static final float FAR_VOLUME = 1500F / 16F;
    /** The boom's blast: peak damage at the heart, tapering ({@code (1 - d/R)^1.5}) to the edge damage at its reach. */
    private static final float BLAST_PEAK = 900F, BLAST_EDGE = 30F;
    /** Blast reach beyond the island's radius, and the outward shove at the heart. */
    private static final double BLAST_MARGIN = 48, BLAST_SHOVE = 2.4;
    /** Ticks between collapse rumbles rolling around the falling edge. */
    private static final int RUMBLE_INTERVAL = 15;

    private ChaosIslandImplosion() {}

    /** Starts the wind-up and then the collapse of the island around the crystal. Server thread only. */
    public static boolean start(ServerLevel level, BlockPos crystalPos) {
        if (DraconicNext.config().world().disableChaosIslandExplosion()) return false;
        WorldTasks.add(level, new Collapse(crystalPos.immutable()));
        return true;
    }

    private static void spawnEffect(ServerLevel level, double x, double y, double z) {
        BuiltInRegistries.ENTITY_TYPE.getOptional(DraconicNext.id("chaos_implosion")).ifPresent(type -> {
            Entity effect = type.create(level, EntitySpawnReason.EVENT);
            if (effect == null) return;
            effect.snapTo(x, y, z);
            level.addFreshEntity(effect);
        });
    }

    private static final class Collapse implements WorldTasks.Task {
        private final BlockPos center;
        private int age;
        private WorldgenRules.IslandShape island;
        private WorldgenRules.ImplosionSchedule schedule;
        private int cursor;
        private boolean finished;

        Collapse(BlockPos center) { this.center = center; }

        @Override public boolean tick(ServerLevel level) {
            age++;
            double x = center.getX() + 0.5, y = center.getY() + 0.5, z = center.getZ() + 0.5;
            if (age == 1) spawnEffect(level, x, y, z);
            if (age < WIND_UP) {
                // A heartbeat that quickens from every 40 ticks to every 6 ticks.
                int interval = Math.max(6, 40 - (age * 34) / WIND_UP);
                if (age % interval == 0) level.playSound((Entity) null, x, y, z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, FAR_VOLUME, 0.6F);
                if (age == 2) {
                    island = ChaosIslandFeature.shape(level.getSeed(), center.getX(), center.getZ());
                    schedule = DraconicNext.core().worldgenRules().planImplosion(island);
                }
                return false;
            }
            if (schedule == null) {
                island = ChaosIslandFeature.shape(level.getSeed(), center.getX(), center.getZ());
                schedule = DraconicNext.core().worldgenRules().planImplosion(island);
            }
            if (age == WIND_UP) {
                level.playSound((Entity) null, x, y, z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, FAR_VOLUME, 0.5F);
                blast(level);
            }
            if (cursor < schedule.columns()) {
                double front = schedule.front(cursor);
                int end = schedule.advance(cursor, BLOCK_BUDGET);
                erase(level, cursor, end);
                cursor = end;
                affectEntities(level, front);
                if (age % RUMBLE_INTERVAL == 0) rumble(level, front);
                return false;
            }
            if (!finished) {
                finished = true;
                crush(level);
            }
            return true;
        }

        private void erase(ServerLevel level, int from, int to) {
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            BlockState air = Blocks.AIR.defaultBlockState();
            int minY = level.getMinY(), maxY = level.getMaxY();
            int falling = 0;
            for (int i = from; i < to; i++) {
                int low = schedule.low(i), high = schedule.high(i);
                if (low > high) continue;
                int bx = center.getX() + schedule.dx(i), bz = center.getZ() + schedule.dz(i);
                if (!level.hasChunk(bx >> 4, bz >> 4)) continue;
                for (int by = Math.max(minY, center.getY() + low); by <= Math.min(maxY, center.getY() + high); by++) {
                    pos.set(bx, by, bz);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir()) continue;
                    if (falling < FALLING_BLOCKS_PER_TICK && state.getFluidState().isEmpty() && level.getBlockEntity(pos) == null
                            && (pos.asLong() * 0x9E3779B97F4A7C15L >>> 56) == 0) {
                        FallingBlockEntity.fall(level, pos.immutable(), state);
                        falling++;
                    } else {
                        level.setBlock(pos, air, Block.UPDATE_CLIENTS);
                    }
                }
            }
        }

        private static boolean exempt(Entity entity) {
            return entity instanceof Player player && (player.isCreative() || player.isSpectator());
        }

        private DamageSource damage(ServerLevel level) {
            return new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(WorldContent.ISLAND_IMPLOSION));
        }

        /** Pull toward the heart inside the front; shear damage just behind it. */
        private void affectEntities(ServerLevel level, double front) {
            double reach = Math.max(front + SHEAR_WIDTH + 2, 8);
            double cx = center.getX() + 0.5, cz = center.getZ() + 0.5;
            AABB box = new AABB(cx - reach, center.getY() + island.minDy() - 8, cz - reach,
                    cx + reach, center.getY() + island.maxDy() + 64, cz + reach);
            List<LivingEntity> entities = level.getEntitiesOfClass(LivingEntity.class, box, entity -> entity.isAlive() && !exempt(entity));
            if (entities.isEmpty()) return;
            double strength = 0.02 + 0.06 * (1 - Math.min(1, front / Math.max(1, schedule.front(0))));
            DamageSource source = age % 5 == 0 ? damage(level) : null;
            for (LivingEntity entity : entities) {
                double dx = cx - entity.getX(), dz = cz - entity.getZ();
                double distance = Math.sqrt(dx * dx + dz * dz);
                if (distance < front) {
                    if (distance > 1) {
                        entity.addDeltaMovement(new Vec3(dx / distance * strength, 0, dz / distance * strength));
                        entity.syncVelocity = true;
                    }
                } else if (distance <= front + SHEAR_WIDTH && source != null) {
                    entity.hurtServer(level, source, SHEAR_DAMAGE);
                }
            }
        }

        /**
         * The boom: every living thing within the island's reach is struck by a blast that falls off with distance from
         * the heart and is shoved outward. It is ordinary damage, so armour shields soak (and lose) it first.
         */
        private void blast(ServerLevel level) {
            double cx = center.getX() + 0.5, cz = center.getZ() + 0.5;
            double reach = island.radius() + BLAST_MARGIN;
            AABB box = new AABB(cx - reach, center.getY() + island.minDy() - 32, cz - reach,
                    cx + reach, center.getY() + island.maxDy() + 128, cz + reach);
            DamageSource source = damage(level);
            for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box, entity -> entity.isAlive() && !exempt(entity))) {
                double dx = entity.getX() - cx, dy = entity.getY() - center.getY(), dz = entity.getZ() - cz;
                double distance = Math.sqrt(dx * dx + dy * dy * 0.25 + dz * dz);
                if (distance > reach) continue;
                double closeness = 1 - distance / reach;
                entity.hurtServer(level, source, (float) (BLAST_PEAK * Math.pow(closeness, 1.5) + BLAST_EDGE));
                double horizontal = Math.max(1, Math.sqrt(dx * dx + dz * dz));
                double shove = BLAST_SHOVE * closeness;
                entity.addDeltaMovement(new Vec3(dx / horizontal * shove, 0.4 + 0.6 * closeness, dz / horizontal * shove));
                entity.syncVelocity = true;
            }
        }

        /** Explosions rolling around the falling edge, heard across the island. */
        private void rumble(ServerLevel level, double front) {
            double angle = level.getRandom().nextDouble() * Math.PI * 2;
            double rx = center.getX() + 0.5 + Math.cos(angle) * front, rz = center.getZ() + 0.5 + Math.sin(angle) * front;
            level.playSound((Entity) null, rx, center.getY(), rz, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, FAR_VOLUME,
                    0.4F + level.getRandom().nextFloat() * 0.3F);
        }

        /** The final crush at the heart. */
        private void crush(ServerLevel level) {
            double x = center.getX() + 0.5, y = center.getY() + island.heartDy(), z = center.getZ() + 0.5;
            level.playSound((Entity) null, x, center.getY(), z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, FAR_VOLUME, 0.3F);
            double radius = island.heartRadius() + 8;
            AABB box = new AABB(x - radius, y - radius, z - radius, x + radius, center.getY() + radius, z + radius);
            DamageSource source = damage(level);
            for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box, entity -> entity.isAlive() && !exempt(entity))) {
                entity.hurtServer(level, source, CRUSH_DAMAGE);
            }
        }
    }
}
