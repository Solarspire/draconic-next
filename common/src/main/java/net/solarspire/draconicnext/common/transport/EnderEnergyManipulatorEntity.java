package net.solarspire.draconicnext.common.transport;

import net.solarspire.draconicnext.api.transport.ManipulatorRitual;
import net.solarspire.draconicnext.api.transport.ManipulatorRitual.Orders;
import net.solarspire.draconicnext.api.transport.ManipulatorRitual.Sight;
import net.solarspire.draconicnext.api.transport.ManipulatorRitual.Stage;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.EndSpikeFeature;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Ender Energy Manipulator ritual adapter (docs/next/transport.md section 4). The {@link ManipulatorRitual} decides; this
 * entity observes the End (dragon, spike crystals, endermen) and carries out the orders. A plain entity, so endermen walk
 * to it instead of targeting it.
 */
public final class EnderEnergyManipulatorEntity extends Entity {
    private static final EntityDataAccessor<Integer> STAGE = SynchedEntityData.defineId(EnderEnergyManipulatorEntity.class, EntityDataSerializers.INT);
    private static final double HOVER = 3, GATHER_RADIUS = 48, REACH = 6, DRAGON_CLOSE = 12, SPAWN_MIN = 20, SPAWN_MAX = 32;
    private static final float DRAIN_FRACTION = .2f;
    private ManipulatorRitual ritual = DraconicNext.core().transportRules().createRitual(null);
    private Vec3 origin;
    private int harvested;

    public EnderEnergyManipulatorEntity(EntityType<? extends EnderEnergyManipulatorEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setPermanentlyInvulnerable(true);
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { builder.define(STAGE, 0); }
    /** Ritual stage for the renderer. */
    public Stage stage() { return Stage.values()[Math.floorMod(entityData.get(STAGE), Stage.values().length)]; }
    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount) { return false; }
    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }

    @Override protected void addAdditionalSaveData(ValueOutput output) {
        var state = ritual.state();
        output.putInt("ritual_schema", ManipulatorRitual.SCHEMA);
        output.putString("stage", state.stage().name());
        output.putInt("stage_ticks", state.stageTicks());
        output.putInt("souls", state.souls());
        output.putInt("soul_target", state.soulTarget());
        output.putInt("drain", state.drain());
        output.storeNullable("origin", Vec3.CODEC, origin);
    }
    @Override protected void readAdditionalSaveData(ValueInput input) {
        ManipulatorRitual.State state = null;
        if (input.getIntOr("ritual_schema", 0) == ManipulatorRitual.SCHEMA) {
            try {
                state = new ManipulatorRitual.State(Stage.valueOf(input.getStringOr("stage", Stage.ASCEND.name())), input.getIntOr("stage_ticks", 0),
                        input.getIntOr("souls", 0), input.getIntOr("soul_target", 0), input.getIntOr("drain", 0));
            } catch (IllegalArgumentException unreadable) { state = null; }
        }
        ritual = DraconicNext.core().transportRules().createRitual(state);
        origin = input.read("origin", Vec3.CODEC).orElse(null);
    }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        if (origin == null) origin = position();
        Vec3 home = home(level);
        Stage stage = ritual.state().stage();
        EnderDragon dragon = dragon(level, home);
        int unshielded = 0, missing = 0;
        if (stage == Stage.BIND) {
            for (var spike : EndSpikeFeature.getSpikesForLevel(level)) {
                List<EndCrystal> crystals = level.getEntitiesOfClass(EndCrystal.class, spike.getTopBoundingBox());
                if (crystals.isEmpty()) missing++;
                for (EndCrystal crystal : crystals) if (!crystal.isInvulnerable()) unshielded++;
            }
        }
        List<Enderman> gathered = stage == Stage.HARVEST ? level.getEntitiesOfClass(Enderman.class, new AABB(home, home).inflate(GATHER_RADIUS), LivingEntity::isAlive) : List.of();
        int inReach = 0;
        for (Enderman enderman : gathered) if (inReach(enderman, home)) inReach++;
        boolean close = dragon != null && dragon.distanceToSqr(home) <= DRAGON_CLOSE * DRAGON_CLOSE;
        Orders orders = ritual.tick(new Sight(dragon != null, unshielded, missing, gathered.size(), inReach, close, harvested));
        harvested = 0;
        entityData.set(STAGE, ritual.state().stage().ordinal());

        double eased = orders.ascent() * orders.ascent() * (3 - 2 * orders.ascent());
        setPos(origin.lerp(home, eased));
        setDeltaMovement(Vec3.ZERO);
        if (stage == Stage.ASCEND && tickCount % 2 == 0) level.sendParticles(ParticleTypes.END_ROD, getX(), getY() - .2, getZ(), 1, .05, .05, .05, .005);
        if (orders.shieldCrystal()) shieldNextCrystal(level);
        if (orders.spawnEndermen() > 0) spawnEndermen(level, orders.spawnEndermen());
        if (stage == Stage.HARVEST && tickCount % 20 == 0) {
            for (Enderman enderman : gathered) if (!(enderman.getTarget() instanceof Player)) enderman.getNavigation().moveTo(home.x, home.y - HOVER, home.z, 1.1);
        }
        if (orders.harvest() > 0) harvest(level, gathered, home, orders.harvest());
        if (orders.callDragon() && dragon != null) {
            callDown(dragon);
            if (close && tickCount % 4 == 0) soul(level, dragon.position().add(0, 2, 0), 2);
        }
        if (orders.extract()) extract(level, dragon);
        if (orders.abort()) {
            releaseCrystals(level);
            level.addFreshEntity(new ItemEntity(level, getX(), getY(), getZ(), new ItemStack(TransportContent.get().manipulator.get())));
        }
        if (orders.finished()) {
            releaseEndermen(level, home);
            discard();
        }
    }
    /** Three blocks above the top of the exit portal pillar at the world origin. */
    private static Vec3 home(ServerLevel level) {
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, BlockPos.ZERO);
        return new Vec3(.5, top.getY() + HOVER, .5);
    }
    private static EnderDragon dragon(ServerLevel level, Vec3 home) {
        EnderDragon nearest = null;
        for (EnderDragon candidate : level.getEntities(EntityTypes.ENDER_DRAGON, LivingEntity::isAlive)) {
            if (nearest == null || candidate.distanceToSqr(home) < nearest.distanceToSqr(home)) nearest = candidate;
        }
        return nearest;
    }
    private void shieldNextCrystal(ServerLevel level) {
        for (var spike : EndSpikeFeature.getSpikesForLevel(level)) {
            for (EndCrystal crystal : level.getEntitiesOfClass(EndCrystal.class, spike.getTopBoundingBox())) {
                if (crystal.isInvulnerable()) continue;
                crystal.setPermanentlyInvulnerable(true);
                crystal.setBeamTarget(blockPosition());
                level.playSound(null, crystal.getX(), crystal.getY(), crystal.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 2, 1.4f);
                return;
            }
        }
    }
    private static void releaseCrystals(ServerLevel level) {
        for (var spike : EndSpikeFeature.getSpikesForLevel(level)) {
            for (EndCrystal crystal : level.getEntitiesOfClass(EndCrystal.class, spike.getTopBoundingBox())) {
                crystal.setBeamTarget(null);
                crystal.setPermanentlyInvulnerable(false);
            }
        }
    }
    /** Endermen appear on the island surface in a ring around the pillar. */
    private void spawnEndermen(ServerLevel level, int count) {
        for (int attempt = 0; attempt < count * 3 && count > 0; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2, radius = SPAWN_MIN + random.nextDouble() * (SPAWN_MAX - SPAWN_MIN);
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(Math.cos(angle) * radius, 0, Math.sin(angle) * radius));
            if (top.getY() <= level.getMinY() || level.getBlockState(top.below()).isAir()) continue;
            Enderman enderman = EntityTypes.ENDERMAN.create(level, EntitySpawnReason.MOB_SUMMONED);
            if (enderman == null) continue;
            enderman.setPos(top.getX() + .5, top.getY(), top.getZ() + .5);
            level.addFreshEntity(enderman);
            count--;
        }
    }
    /** The skull hovers high above the portal floor where the endermen gather, so only the distance along the ground counts. */
    private static boolean inReach(Enderman enderman, Vec3 home) {
        double x = enderman.getX() - home.x, z = enderman.getZ() - home.z;
        return x * x + z * z <= REACH * REACH && Math.abs(enderman.getY() - home.y) <= 2 * REACH;
    }
    /** The nearest endermen within reach dissolve into souls; they leave no drops. */
    private void harvest(ServerLevel level, List<Enderman> gathered, Vec3 home, int limit) {
        List<Enderman> near = new ArrayList<>();
        for (Enderman enderman : gathered) if (enderman.isAlive() && inReach(enderman, home)) near.add(enderman);
        near.sort(Comparator.comparingDouble(enderman -> enderman.distanceToSqr(home)));
        for (Enderman enderman : near.subList(0, Math.min(limit, near.size()))) {
            soul(level, enderman.position().add(0, 1.4, 0), 0);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, enderman.getX(), enderman.getY() + 1.4, enderman.getZ(), 24, .25, .9, .25, .05);
            level.playSound(null, enderman.getX(), enderman.getY(), enderman.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1, .6f);
            enderman.discard();
            harvested++;
        }
    }
    /** Black motes rise from {@code from} and spiral into the skull; a cluster adds that many more. */
    private void soul(ServerLevel level, Vec3 from, int cluster) {
        level.sendParticles(CustomParticleOptions.effect(CustomParticleOptions.Kind.SOUL_EXTRACTION, 0xFF000000, 1, position(), cluster),
                true, true, from.x, from.y, from.z, 0, 0, 0, 0, 0);
    }
    private static void callDown(EnderDragon dragon) {
        var phases = dragon.getPhaseManager();
        var phase = phases.getCurrentPhase().getPhase();
        boolean down = phase == EnderDragonPhase.LANDING_APPROACH || phase == EnderDragonPhase.LANDING || phase == EnderDragonPhase.SITTING_SCANNING
                || phase == EnderDragonPhase.SITTING_ATTACKING || phase == EnderDragonPhase.SITTING_FLAMING;
        if (!down && phase != EnderDragonPhase.DYING) phases.setPhase(EnderDragonPhase.LANDING_APPROACH);
    }
    private void extract(ServerLevel level, EnderDragon dragon) {
        releaseCrystals(level);
        if (dragon != null && dragon.isAlive()) {
            dragon.setHealth(Math.max(1, dragon.getHealth() - dragon.getMaxHealth() * DRAIN_FRACTION));
            dragon.getPhaseManager().setPhase(EnderDragonPhase.TAKEOFF);
        }
        BlockPos eggSpot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, BlockPos.ZERO);
        if (level.getBlockState(eggSpot).isAir()) level.setBlock(eggSpot, Blocks.DRAGON_EGG.defaultBlockState(), 3);
        else {
            ItemEntity egg = new ItemEntity(level, getX(), getY(), getZ(), new ItemStack(Blocks.DRAGON_EGG));
            egg.setDeltaMovement(Vec3.ZERO);
            egg.setUnlimitedLifetime();
            level.addFreshEntity(egg);
        }
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.END_PORTAL_SPAWN, SoundSource.HOSTILE, 4, 1.2f);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, true, true, getX(), getY(), getZ(), 120, .6, .6, .6, .3);
    }
    private static void releaseEndermen(ServerLevel level, Vec3 home) {
        for (Enderman enderman : level.getEntitiesOfClass(Enderman.class, new AABB(home, home).inflate(GATHER_RADIUS), LivingEntity::isAlive)) {
            enderman.getNavigation().stop();
        }
    }
    @Override public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && level() instanceof ServerLevel level && ritual.state().stage() != Stage.FINISHED) releaseCrystals(level);
        super.remove(reason);
    }

    /** Whether a manipulator may start at {@code pos}: End exit-portal bedrock near the origin, dragon alive, none running. */
    public static Placement placement(ServerLevel level, BlockPos pos) {
        if (!level.getEntities(TransportContent.get().manipulatorEntity.get(), Entity::isAlive).isEmpty()) return Placement.RUNNING;
        double dx = pos.getX() + .5, dz = pos.getZ() + .5;
        if (level.dimension() != Level.END || Mth.length(dx, dz) > 5 || !level.getBlockState(pos).is(Blocks.BEDROCK)) return Placement.LOCATION;
        return level.getEntities(EntityTypes.ENDER_DRAGON, LivingEntity::isAlive).isEmpty() ? Placement.NO_DRAGON : Placement.OK;
    }
    public enum Placement { OK, RUNNING, LOCATION, NO_DRAGON }
}
