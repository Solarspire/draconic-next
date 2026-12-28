package net.solarspire.draconicnext.common.machines;

import net.minecraft.core.HolderGetter;
import net.solarspire.draconicnext.api.machines.MachineRules;
import net.solarspire.draconicnext.common.machines.mixin.MobPersistenceAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import java.util.Arrays;
import java.util.Optional;

/** Stabilized spawner (docs/next/machines.md section 6): soul selects the mob, core selects the tier, redstone disables. */
public final class StabilizedSpawnerBlockEntity extends BlockEntity {
    private static final int EVENT_DELAY = 1;
    /** Entity tag holding the game time a spawned mob may despawn again; saved with the mob, so it outlives this spawner. */
    private static final String RELEASE_TAG = "draconicnext.release_at.";
    private int tier;
    private Identifier soul;
    private boolean powered;
    private int spawnDelay = -1;

    public StabilizedSpawnerBlockEntity(BlockPos pos, BlockState state) { super(MachinesContent.get().spawnerEntity.get(), pos, state); }

    public int tier() { return tier; }
    public Optional<EntityType<?>> entityType() { return soul == null ? Optional.empty() : BuiltInRegistries.ENTITY_TYPE.getOptional(soul); }
    public boolean active() {
        if (level == null || powered || soul == null) return false;
        var type = entityType();
        if (type.isEmpty() || !MachinesContent.config().allowsEntity(type.get())) return false;
        var tierRules = MachinesContent.rules().spawnerTier(tier);
        return !tierRules.requiresPlayer() || level.hasNearbyAlivePlayer(worldPosition.getX() + .5, worldPosition.getY() + .5,
                worldPosition.getZ() + .5, tierRules.playerRange());
    }
    public void updatePowered() {
        boolean now = level != null && level.hasNeighborSignal(worldPosition);
        if (now != powered) { powered = now; sync(); }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, StabilizedSpawnerBlockEntity spawner) {
        if (!(level instanceof ServerLevel server)) return;
        if (!spawner.active() || !server.isSpawnerBlockEnabled()) return;
        if (spawner.spawnDelay == -1) spawner.resetTimer();
        if (spawner.spawnDelay > 0) { spawner.spawnDelay--; return; }
        spawner.spawn(server);
    }
    /** Client mob spin (faster as the next batch approaches) and the cached display entity. */
    public double spin, oSpin;
    private Entity displayEntity;
    public Entity displayEntity() {
        var type = entityType().orElse(null);
        if (type == null || level == null) return displayEntity = null;
        if (displayEntity == null || displayEntity.getType() != type) {
            try { displayEntity = type.create(level, EntitySpawnReason.SPAWNER); }
            catch (RuntimeException broken) { displayEntity = null; }
            // Rendered but never added to the level: give it the vanilla spawner display ID.
            if (displayEntity != null) displayEntity.setId(-1);
        }
        return displayEntity;
    }
    public static void clientTick(Level level, BlockPos pos, BlockState state, StabilizedSpawnerBlockEntity spawner) {
        spawner.oSpin = spawner.spin;
        if (!spawner.active()) return;
        spawner.spin = (spawner.spin + 4 + 36D / (1 + Math.max(0, spawner.spawnDelay) / 20D)) % 360D;
        var random = level.getRandom();
        double x = pos.getX() + random.nextFloat(), y = pos.getY() + random.nextFloat(), z = pos.getZ() + random.nextFloat();
        level.addParticle(spawner.tier >= 2 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME, x, y, z, 0, 0, 0);
        if (random.nextInt(3) == 0) level.addParticle(ParticleTypes.SMOKE, x, y, z, 0, 0, 0);
        if (spawner.spawnDelay > 0) spawner.spawnDelay--;
    }

    /** One batch: up to {@code spawnAttempts} positions, stopping after {@code batch} spawns or at the local cap. */
    private void spawn(ServerLevel level) {
        var type = entityType();
        if (type.isEmpty()) return;
        var rules = MachinesContent.rules();
        MachineRules.SpawnerTier tierRules = rules.spawnerTier(tier);
        int radius = tierRules.spawnRadius();
        var random = level.getRandom();
        var capArea = new AABB(worldPosition).inflate(radius + 4);
        int spawned = 0;
        for (int attempt = 0; attempt < rules.spawnAttempts(tier) && spawned < tierRules.batch(); attempt++) {
            if (level.getEntities(type.get(), capArea, Entity::isAlive).size() >= tierRules.localCap()) break;
            Entity entity = type.get().create(level, EntitySpawnReason.SPAWNER);
            if (entity == null) break;
            int dx, dz;
            do {
                dx = random.nextInt(radius * 2 + 1) - radius;
                dz = random.nextInt(radius * 2 + 1) - radius;
            } while (dx == 0 && dz == 0);
            entity.snapTo(worldPosition.getX() + dx + .5, worldPosition.getY() + random.nextInt(3), worldPosition.getZ() + dz + .5, random.nextFloat() * 360F, 0);
            if (entity instanceof Mob mob) {
                boolean allowed = (tierRules.ignoreSpawnRules() || mob.checkSpawnRules(level, EntitySpawnReason.SPAWNER))
                        && mob.checkSpawnObstruction(level) && level.noCollision(mob);
                if (!allowed) continue;
                mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), EntitySpawnReason.SPAWNER, null);
                // Anchored for a while so mobs spawned far from players are not culled at once.
                if (!tierRules.requiresPlayer()) anchor(mob, level.getGameTime() + rules.spawnedMobAnchorTicks());
            } else if (!level.noCollision(entity)) continue;
            if (!level.tryAddFreshEntityWithPassengers(entity)) continue;
            level.levelEvent(2004, entity.blockPosition(), 0);
            if (entity instanceof Mob mob) mob.spawnAnim();
            spawned++;
        }
        if (spawned > 0) resetTimer();
        else setDelay(rules.spawnerRetryDelay());
    }
    private void resetTimer() {
        setDelay(MachinesContent.rules().spawnDelay(tier, MachinesContent.config().spawnerIntervals(), bound -> level.getRandom().nextInt(bound)));
    }
    private void setDelay(int delay) {
        spawnDelay = delay;
        // Block event values are one unsigned byte: the delay travels in steps of 4 ticks (up to 1020).
        if (level != null) level.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_DELAY, Math.clamp((spawnDelay + 3) / 4, 0, 255));
    }
    /** Keeps {@code mob} persistent until game time {@code until}; mobs already persistent are left alone. */
    public static void anchor(Mob mob, long until) {
        if (mob.isPersistenceRequired()) return;
        mob.setPersistenceRequired();
        mob.addTag(RELEASE_TAG + until);
    }
    /** Forgets the anchor: the mob keeps whatever persistence it has. */
    public static void unanchor(Mob mob) {
        if (!mob.entityTags().isEmpty()) mob.entityTags().removeIf(tag -> tag.startsWith(RELEASE_TAG));
    }
    /** Ends an expired anchor, unless a name or picked up gear now keeps the mob (server, from the despawn check). */
    public static void releaseAnchor(Mob mob) {
        int tagCount = mob.entityTags().size();
        if (tagCount == 0 || ((AnchorScan) mob).de$cleanTags() == tagCount) return;
        for (String tag : mob.entityTags()) {
            if (!tag.startsWith(RELEASE_TAG)) continue;
            long until;
            try { until = Long.parseLong(tag.substring(RELEASE_TAG.length())); }
            catch (NumberFormatException edited) { return; }
            if (mob.level().getGameTime() < until) return;
            unanchor(mob);
            boolean keptGear = Arrays.stream(EquipmentSlot.values())
                    .anyMatch(slot -> !mob.getItemBySlot(slot).isEmpty() && mob.getDropChances().isPreserved(slot));
            if (!mob.hasCustomName() && !keptGear) ((MobPersistenceAccessor) mob).de$setPersistenceRequired(false);
            return;
        }
        ((AnchorScan) mob).de$setCleanTags(tagCount);
    }
    @Override public boolean triggerEvent(int id, int value) {
        if (id == EVENT_DELAY) { spawnDelay = (value & 0xFF) * 4; return true; }
        return super.triggerEvent(id, value);
    }

    /** Souls set the mob, cores change the tier (returning the previous core), creative spawn eggs set the mob. */
    public InteractionResult use(Player player, InteractionHand hand, ItemStack held) {
        var content = MachinesContent.get();
        if (held.is(content.mobSoulItem.get())) {
            if (level instanceof ServerLevel) {
                soul = BuiltInRegistries.ENTITY_TYPE.getKey(MobSoulItem.entityType(held));
                if (!player.hasInfiniteMaterials()) held.shrink(1);
                sync();
            }
            return InteractionResult.SUCCESS;
        }
        if (held.getItem() instanceof SpawnEggItem) {
            if (player.hasInfiniteMaterials() && level instanceof ServerLevel) {
                EntityType<?> type = net.minecraft.world.item.component.TypedEntityData.getType(held);
                if (type != null) { soul = BuiltInRegistries.ENTITY_TYPE.getKey(type); sync(); }
            }
            return InteractionResult.SUCCESS;
        }
        int coreTier = content.coreTier(held);
        if (coreTier < 0 || coreTier == tier) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (level instanceof ServerLevel server) {
            ItemStack previous = content.coreStack(tier);
            tier = coreTier;
            var drop = new ItemEntity(server, worldPosition.getX() + .5, worldPosition.getY() + 1, worldPosition.getZ() + .5, previous);
            drop.setDeltaMovement(0, .2, 0);
            server.addFreshEntity(drop);
            if (!player.hasInfiniteMaterials()) held.shrink(1);
            sync();
        }
        return InteractionResult.SUCCESS;
    }

    private void sync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("spawner_tier", tier);
        if (soul != null) output.putString("mob_soul", soul.toString());
        output.putBoolean("powered", powered);
        output.putInt("spawn_delay", spawnDelay);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        tier = Math.clamp(input.getIntOr("spawner_tier", 0), 0, 3);
        soul = input.getString("mob_soul").map(Identifier::tryParse).orElse(null);
        powered = input.getBooleanOr("powered", false);
        spawnDelay = Math.max(-1, input.getIntOr("spawn_delay", -1));
    }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) { return saveWithoutMetadata(registries); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        builder.set(MachinesContent.get().spawnerTier.get(), tier);
        if (soul != null) builder.set(MachinesContent.get().mobSoul.get(), soul);
    }
    @Override protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        tier = Math.clamp(components.getOrDefault(MachinesContent.get().spawnerTier.get(), tier), 0, 3);
        Identifier stored = components.get(MachinesContent.get().mobSoul.get());
        if (stored != null) soul = stored;
    }
}
