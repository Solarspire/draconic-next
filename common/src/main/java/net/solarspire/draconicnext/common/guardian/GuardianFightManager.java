package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.api.guardian.CrystalHit;
import net.solarspire.draconicnext.api.guardian.GuardianPhase;
import net.solarspire.draconicnext.api.guardian.GuardianRules;
import net.solarspire.draconicnext.api.guardian.GuardianSpawnSequence;
import net.solarspire.draconicnext.api.guardian.GuardianTimeline;
import net.solarspire.draconicnext.api.guardian.MusicStage;
import net.solarspire.draconicnext.api.guardian.SpawnEvent;
import net.solarspire.draconicnext.api.guardian.SpawnStage;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.world.ChaosIslandFeature;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * One chaos island fight: summoning, guardian (re)discovery, crystal tracking, boss bar, soundtrack, chunk ticket while
 * players are near and the end-of-fight rewards (docs/next/guardian.md).
 */
public final class GuardianFightManager {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Chunk ticket radius around the arena origin while players are near. */
    private static final int TICKET_RADIUS = 9;
    /** Chunks around the origin that must be loaded before guardian/crystal scans run. */
    private static final int LOAD_RADIUS = 2;
    private static final int CRYSTAL_SCAN_INTERVAL = 80;
    private static final int GUARDIAN_SCAN_INTERVAL = 1200;

    public static final Codec<GuardianFightManager> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("manager_id").forGetter(manager -> manager.id),
            BlockPos.CODEC.fieldOf("arena_origin").forGetter(manager -> manager.origin),
            UUIDUtil.CODEC.optionalFieldOf("guardian").forGetter(manager -> Optional.ofNullable(manager.guardianId)),
            Codec.BOOL.optionalFieldOf("guardian_killed", false).forGetter(manager -> manager.killed),
            Codec.STRING.optionalFieldOf("spawn_stage").forGetter(manager -> Optional.ofNullable(manager.spawn).map(s -> s.stage() == null ? null : s.stage().name())),
            Codec.INT.optionalFieldOf("spawn_ticks", 0).forGetter(manager -> manager.spawn == null ? 0 : manager.spawn.ticks())
    ).apply(instance, GuardianFightManager::new));

    private final UUID id;
    private final BlockPos origin;
    private @Nullable UUID guardianId;
    private boolean killed;
    private @Nullable GuardianSpawnSequence spawn;

    private @Nullable ServerLevel level;
    private @Nullable GuardianFightData data;
    private final ServerBossEvent bar;
    private int ticksSinceGuardianSeen;
    private int aliveCrystals;
    private boolean crystalsCounted;
    private int ticksSinceCrystalsScanned = CRYSTAL_SCAN_INTERVAL;
    private int ticksSinceLastPlayerScan;
    private int engaged;
    private MusicStage musicStage = MusicStage.NONE;
    private final Set<UUID> musicSynced = new HashSet<>();
    private final Set<UUID> barSynced = new HashSet<>();
    private @Nullable GuardianBarPayload barState;
    private boolean ticketHeld;
    private boolean removed;
    private @Nullable List<BlockPos> crystalPositions;

    private GuardianFightManager(UUID id, BlockPos origin, Optional<UUID> guardian, boolean killed, Optional<String> spawnStage, int spawnTicks) {
        this.id = id;
        this.origin = origin.immutable();
        this.guardianId = guardian.orElse(null);
        this.killed = killed;
        if (spawnStage.isPresent()) {
            SpawnStage stage = SpawnStage.byName(spawnStage.get());
            spawn = DraconicNext.core().createGuardianSpawnSequence();
            // Stages from older saves restart the summoning from the beginning.
            if (stage == null) spawn.restore(SpawnStage.DORMANT, 0);
            else spawn.restore(stage, spawnTicks);
        }
        this.bar = new ServerBossEvent(UUID.randomUUID(), Component.translatable("entity.draconicnext.draconic_guardian"),
                BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS);
        // Fog, no sky darkening: the End is already dark.
        bar.setCreateWorldFog(true);
        bar.setProgress(0);
    }

    /** A new fight that waits for a player before summoning. */
    static GuardianFightManager create(BlockPos origin) {
        return new GuardianFightManager(UUID.randomUUID(), origin, Optional.empty(), false, Optional.of(SpawnStage.DORMANT.name()), 0);
    }

    void bind(ServerLevel level, GuardianFightData data) {
        this.level = level;
        this.data = data;
    }

    public UUID id() { return id; }
    public BlockPos origin() { return origin; }
    public @Nullable UUID guardianId() { return guardianId; }
    public boolean isRemoved() { return removed; }
    public boolean isSpawning() { return spawn != null; }
    public int aliveCrystals() { return aliveCrystals; }
    /** Crystals the fight raises (the layout size). */
    public int totalCrystals() { return crystalPositions().size(); }
    /** False until the crystals have been counted once after loading. */
    public boolean crystalsCounted() { return crystalsCounted; }
    /** Tracked players the guardian can fight (alive, not creative or spectator). */
    public int engagedPlayers() { return engaged; }
    public Collection<ServerPlayer> trackedPlayers() { return bar.getPlayers(); }

    private static GuardianRules rules() { return DraconicNext.core().guardianRules(); }

    private void markDirty() { if (data != null) data.setDirty(); }

    // region tick

    void tick() {
        if (level == null || removed) return;
        bar.setVisible(!killed && (spawn == null || spawn.stage() != SpawnStage.DORMANT));
        if (++ticksSinceLastPlayerScan >= 20) {
            updatePlayers();
            ticksSinceLastPlayerScan = 0;
        }

        // The boss bar's player list doubles as the "players near the arena" check.
        if (!bar.getPlayers().isEmpty()) {
            acquireTicket();
            boolean loaded = isFightAreaLoaded();
            if (spawn != null) {
                for (SpawnEvent event : spawn.tick(playerInTrigger(), crystalPositions().size())) handleSpawnEvent(event);
                if (spawn != null && spawn.finished()) spawn = null;
                markDirty();
            }
            if (!killed && spawn == null) {
                if ((guardianId == null || ++ticksSinceGuardianSeen >= GUARDIAN_SCAN_INTERVAL) && loaded) {
                    findOrCreateGuardian();
                    ticksSinceGuardianSeen = 0;
                }
                if (++ticksSinceCrystalsScanned >= CRYSTAL_SCAN_INTERVAL && loaded) countCrystals();
            }
        } else {
            releaseTicket();
        }
        updateMusic();
        updateBar();
    }

    private void updateBar() {
        DraconicGuardian guardian = guardian();
        int total = totalCrystals();
        GuardianBarPayload state;
        if (guardian != null && !killed) {
            float maxShield = guardian.maxShield();
            float shield = guardian.getShieldPower();
            boolean dying = guardian.isDeathSequence();
            int status = guardian.isImmune() ? GuardianBarPayload.IMMUNE : guardian.isExposed() ? GuardianBarPayload.EXPOSED : GuardianBarPayload.NORMAL;
            float floor = maxShield <= 0 ? 0 : guardian.controller().wardFloor(aliveCrystals, total) / maxShield;
            state = new GuardianBarPayload(bar.getId(), true, maxShield <= 0 ? 0 : shield / maxShield, floor, aliveCrystals, total, status,
                    dying ? 0 : guardian.getHealth(), guardian.getMaxHealth(), shield, maxShield, guardian.isDevourerDeath());
        } else {
            state = new GuardianBarPayload(bar.getId(), !killed, 0, 0, aliveCrystals, total, GuardianBarPayload.NORMAL, 0, 0, 0, 0, false);
        }
        if (!state.equals(barState)) {
            barState = state;
            barSynced.clear();
        }
        Set<UUID> present = new HashSet<>();
        for (ServerPlayer player : bar.getPlayers()) {
            present.add(player.getUUID());
            if (barSynced.add(player.getUUID())) DraconicNext.platform().sendToPlayer(player, state);
        }
        barSynced.retainAll(present);
    }

    private void acquireTicket() {
        if (ticketHeld || !GuardianConfig.current().chaosGuardianLoading()) return;
        level.getChunkSource().addTicketWithRadius(GuardianContent.get().ticket.get(), ChunkPos.containing(origin), TICKET_RADIUS);
        ticketHeld = true;
    }

    private void releaseTicket() {
        if (!ticketHeld || level == null) return;
        level.getChunkSource().removeTicketWithRadius(GuardianContent.get().ticket.get(), ChunkPos.containing(origin), TICKET_RADIUS);
        ticketHeld = false;
    }

    private boolean isFightAreaLoaded() {
        ChunkPos center = ChunkPos.containing(origin);
        for (int x = -LOAD_RADIUS; x <= LOAD_RADIUS; ++x) {
            for (int z = -LOAD_RADIUS; z <= LOAD_RADIUS; ++z) {
                if (!level.hasChunk(center.x() + x, center.z() + z)) return false;
            }
        }
        return true;
    }

    private boolean playerInTrigger() {
        for (ServerPlayer player : bar.getPlayers()) {
            if (player.isSpectator() || player.isCreative() || !player.isAlive()) continue;
            if (rules().inSummonTrigger(player.getX() - (origin.getX() + 0.5), player.getY() - origin.getY(), player.getZ() - (origin.getZ() + 0.5))) return true;
        }
        return false;
    }

    private void handleSpawnEvent(SpawnEvent event) {
        switch (event.type()) {
            case GROWL_SKY -> growl(origin.getX() + 0.5, origin.getY() + 96, origin.getZ() + 0.5, 0.6F);
            case GROWL_SUMMON -> {
                BlockPos summon = summonPos();
                growl(summon.getX() + 0.5, summon.getY(), summon.getZ() + 0.5, 0.85F);
            }
            case RAISE_CRYSTAL -> raiseCrystal(crystalPositions().get(event.crystalIndex()));
            case SUMMON_GUARDIAN -> {
                spawn = null;
                killed = false;
                countCrystals();
                createNewGuardian();
            }
            case RELEASE_CRYSTALS -> releaseCrystals();
        }
        markDirty();
    }

    private void growl(double x, double y, double z, float pitch) {
        GuardianSounds.play(level, x, y, z, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 5F, pitch + level.getRandom().nextFloat() * 0.2F, 256);
    }

    private void raiseCrystal(BlockPos pos) {
        BlockState air = Blocks.AIR.defaultBlockState();
        for (BlockPos clear : BlockPos.betweenClosed(pos.offset(-6, -3, -6), pos.offset(6, 8, 6))) {
            if (!level.getBlockState(clear).isAir()) level.setBlock(clear, air, Block.UPDATE_ALL);
        }
        ChaosIslandFeature.generateGuardianObelisk(level, pos, level.getRandom());
        var infused = DraconicNext.content().blocks.get("infused_obsidian");
        level.setBlock(pos, (infused != null ? infused.get() : Blocks.OBSIDIAN).defaultBlockState(), Block.UPDATE_ALL);
        GuardianCrystal crystal = GuardianContent.get().crystal.get().create(level, EntitySpawnReason.EVENT);
        if (crystal == null) return;
        crystal.snapTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
        crystal.setManagerId(id);
        crystal.setPermanentlyInvulnerable(true);
        level.addFreshEntity(crystal);
        crystal.setBeamTarget(summonPos());
        crystal.setBeamPower(1F);
        aliveCrystals++;
    }

    private void updatePlayers() {
        double range = rules().trackingRange();
        Vec3 center = Vec3.atCenterOf(origin);
        Set<ServerPlayer> valid = new HashSet<>(level.getPlayers(player -> player.isAlive() && player.position().distanceToSqr(center) < range * range));
        for (ServerPlayer player : valid) bar.addPlayer(player);
        for (ServerPlayer player : new ArrayList<>(bar.getPlayers())) if (!valid.contains(player)) bar.removePlayer(player);
        int count = 0;
        for (ServerPlayer player : bar.getPlayers()) if (player.isAlive() && !player.isCreative() && !player.isSpectator()) count++;
        engaged = count;
    }

    // endregion

    // region music

    private void updateMusic() {
        DraconicGuardian guardian = guardian();
        MusicStage stage = rules().musicStage(killed, guardian != null && guardian.isDeathSequence(), guardian != null && guardian.isDevourerDeath(),
                spawn == null ? null : spawn.stage(), guardian != null, guardian == null ? 0 : guardian.shieldFraction(),
                crystalsCounted ? aliveCrystals : totalCrystals());
        if (stage != musicStage) {
            musicStage = stage;
            musicSynced.clear();
        }
        Set<UUID> present = new HashSet<>();
        for (ServerPlayer player : bar.getPlayers()) {
            present.add(player.getUUID());
            if (musicSynced.add(player.getUUID())) sendMusic(player, stage);
        }
        // Anyone who left the area gets the music cut.
        for (UUID gone : new ArrayList<>(musicSynced)) {
            if (present.contains(gone)) continue;
            musicSynced.remove(gone);
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(gone);
            if (player != null) sendMusic(player, MusicStage.NONE);
        }
    }

    private static void sendMusic(ServerPlayer player, MusicStage stage) {
        DraconicNext.platform().sendToPlayer(player, new GuardianMusicPayload(stage));
    }

    /** Immediate stop for everyone still tracked (the manager may be disposed before its next tick). */
    private void stopMusic() {
        musicStage = MusicStage.NONE;
        for (ServerPlayer player : bar.getPlayers()) sendMusic(player, MusicStage.NONE);
        musicSynced.clear();
    }

    // endregion

    // region guardian

    private void findOrCreateGuardian() {
        List<DraconicGuardian> list = level.getEntitiesOfClass(DraconicGuardian.class, new AABB(origin).inflate(300));
        if (list.isEmpty()) {
            createNewGuardian();
        } else {
            DraconicGuardian guardian = list.getFirst();
            guardianId = guardian.getUUID();
            guardian.setFight(this);
            markDirty();
        }
    }

    private BlockPos summonPos() {
        var offset = rules().summonOffset();
        return origin.offset(offset.x(), offset.y(), offset.z());
    }

    private void createNewGuardian() {
        DraconicGuardian guardian = GuardianContent.get().guardian.get().create(level, EntitySpawnReason.EVENT);
        if (guardian == null) return;
        BlockPos spawnPos = summonPos();
        guardian.snapTo(spawnPos.getX() + 0.5, spawnPos.getY(), spawnPos.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
        guardian.setFight(this);
        guardian.setArenaOrigin(origin);
        guardian.setShieldPower(guardian.controller().maxShield());
        guardian.phases().set(GuardianPhase.CIRCLE);
        level.addFreshEntity(guardian);
        guardianId = guardian.getUUID();
        markDirty();
    }

    public @Nullable DraconicGuardian guardian() {
        if (guardianId == null || level == null) return null;
        return level.getEntity(guardianId) instanceof DraconicGuardian guardian ? guardian : null;
    }

    /** Keeps the vanilla boss bar (the fallback) in sync with the guardian; called every guardian tick. */
    public void guardianUpdate(DraconicGuardian guardian) {
        if (!guardian.getUUID().equals(guardianId)) return;
        float shield = guardian.shieldFraction();
        if (shield > 0) {
            bar.setColor(BossEvent.BossBarColor.PURPLE);
            bar.setProgress(shield);
        } else {
            bar.setColor(BossEvent.BossBarColor.RED);
            bar.setProgress(guardian.isDeathSequence() ? 0F : Math.min(1F, guardian.getHealth() / guardian.getMaxHealth()));
        }
        ticksSinceGuardianSeen = 0;
        if (!origin.equals(guardian.arenaOrigin())) guardian.setArenaOrigin(origin);
    }

    /** The guardian's burst: its Chaos Crystal can now be mined. */
    public void markCrystalDefeated() {
        if (level != null && level.getBlockEntity(origin) instanceof ChaosCrystalBlockEntity crystal && !crystal.isDefeated()) crystal.setDefeated();
    }

    /** End of the death sequence: rewards, kill count, optional Devourer hand-off and disposal. */
    public void processGuardianDeath(DraconicGuardian guardian) {
        if (killed || level == null) return;
        bar.setProgress(0F);
        bar.setVisible(false);
        killed = true;
        // Hard cut: the manager is disposed below, so the tick never gets to push the stop (clients fade out).
        stopMusic();
        markCrystalDefeated();

        BlockPos podium = origin.above(20);
        net.solarspire.draconicnext.common.world.DragonHeartEntity.spawn(level, new Vec3(podium.getX() + 0.5, podium.getY(), podium.getZ() + 0.5));
        // Done before disposal so the arena chunks are still ticketed.
        if (data != null) {
            int total = data.incrementGuardiansKilled();
            if (GuardianTimeline.shouldSummonDevourer(total) && DevourerSummonSequence.canSummon()) startDevourerRitual(guardian, total);
        }
        cleanUpAndDispose();
    }

    /** Hand-off to the Devourer ritual: the risen crystal comes apart on top of the guardian. */
    private void startDevourerRitual(DraconicGuardian guardian, int killed) {
        if (level.getBlockEntity(origin) instanceof ChaosCrystalBlockEntity crystal) {
            // Nothing is left to mine, so the shards mining it would drop go straight to the killer.
            List<ItemStack> shards = Block.getDrops(crystal.getBlockState(), level, origin, crystal, null, ItemStack.EMPTY);
            crystal.shatterForDevourer();
            giveShards(shards, guardian.killerId());
        }
        ChaosCrystalShatter shatter = GuardianContent.get().shatter.get().create(level, EntitySpawnReason.EVENT);
        if (shatter != null) {
            shatter.snapTo(guardian.getX(), guardian.getY() + GuardianTimeline.CORE_HEIGHT, guardian.getZ());
            shatter.setKillCount(killed);
            level.addFreshEntity(shatter);
        }
        DevourerSummonSequence.trigger(level, guardian.blockPosition(), guardian.killerId());
    }

    /** To the killer's inventory (nearest living player if gone, at their feet if full), else left where the crystal stood. */
    private void giveShards(List<ItemStack> shards, @Nullable UUID killerId) {
        Player receiver = killerId == null ? null : level.getServer().getPlayerList().getPlayer(killerId);
        if (receiver == null || !receiver.isAlive() || receiver.isSpectator()) {
            receiver = level.getNearestPlayer(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5, 256, EntitySelector.NO_SPECTATORS.and(Entity::isAlive));
        }
        for (ItemStack stack : shards) {
            LOGGER.info("Chaos crystal shattered: {} to {}", stack, receiver == null ? origin : receiver.getScoreboardName());
            if (receiver != null) {
                receiver.getInventory().placeItemBackInInventory(stack, net.minecraft.util.Prediction.SERVER_ONLY);
                continue;
            }
            ItemEntity item = new ItemEntity(level, origin.getX() + 0.5, origin.getY() + 0.5, origin.getZ() + 0.5, stack, 0, 0, 0);
            item.setNoGravity(true);
            item.setUnlimitedLifetime();
            level.addFreshEntity(item);
        }
    }

    /** Whether the kill in progress hands over to the Devourer (the counter only increments once the death completes). */
    public boolean willSummonDevourer() {
        return data != null && DevourerSummonSequence.canSummon() && GuardianTimeline.shouldSummonDevourer(data.guardiansKilled() + 1);
    }

    private void cleanUpAndDispose() {
        releaseTicket();
        bar.removeAllPlayers();
        removed = true;
        if (data != null) data.remove(this);
    }

    /** Stops the fight without rewards (server shutdown, commands). */
    void dispose() {
        releaseTicket();
        bar.removeAllPlayers();
    }

    // endregion

    // region crystals

    public List<BlockPos> crystalPositions() {
        if (crystalPositions == null) {
            List<BlockPos> list = new ArrayList<>();
            for (var offset : rules().crystalOffsets()) list.add(origin.offset(offset.x(), offset.y(), offset.z()));
            crystalPositions = List.copyOf(list);
        }
        return crystalPositions;
    }

    public List<GuardianCrystal> crystals() {
        List<GuardianCrystal> list = new ArrayList<>();
        if (level == null) return list;
        for (BlockPos pos : crystalPositions()) list.addAll(level.getEntitiesOfClass(GuardianCrystal.class, new AABB(pos).inflate(3)));
        return list;
    }

    private void countCrystals() {
        // Entities load after their chunks: a first count taken too early would drop the guardian's ward floor.
        if (!crystalsCounted && !crystalPositions().stream().allMatch(pos -> level.areEntitiesLoaded(ChunkPos.containing(pos).pack()))) return;
        ticksSinceCrystalsScanned = 0;
        aliveCrystals = 0;
        for (GuardianCrystal crystal : crystals()) {
            if (crystal.isRemoved()) continue;
            if (!id.equals(crystal.managerId())) crystal.setManagerId(id);
            aliveCrystals++;
        }
        crystalsCounted = true;
    }

    public void onCrystalDestroyed(GuardianCrystal crystal, DamageSource source) {
        crystalsCounted = true;
        countCrystals();
        DraconicGuardian guardian = guardian();
        if (guardian != null) guardian.onCrystalDestroyed(crystal, source);
    }

    private void releaseCrystals() {
        for (GuardianCrystal crystal : crystals()) {
            crystal.setPermanentlyInvulnerable(false);
            crystal.setBeamTarget(null);
        }
    }

    /** Classifies who hit a crystal for the core ward rule. */
    public CrystalHit.Source crystalHitSource(DamageSource source) {
        if (source.getEntity() instanceof DraconicGuardian || source.getDirectEntity() instanceof GuardianProjectile) return CrystalHit.Source.GUARDIAN;
        if (isChaoticTier(source) || isTopTierWeapon(source)) return CrystalHit.Source.CHAOTIC;
        return CrystalHit.Source.OTHER;
    }

    /** The top draconic weapons stand in for the chaotic tier, which this mod does not ship. */
    private static boolean isTopTierWeapon(DamageSource source) {
        if (!(source.getEntity() instanceof LivingEntity living)) return false;
        Identifier key = BuiltInRegistries.ITEM.getKey(living.getMainHandItem().getItem());
        return DraconicNext.MOD_ID.equals(key.getNamespace())
                && (key.getPath().equals("draconic_sword") || key.getPath().equals("draconic_bow") || key.getPath().equals("draconic_staff_of_power")
                    || key.getPath().equals("draconic_spear") || key.getPath().equals("draconic_mace"));
    }

    /** Chaotic gear (often from addons) is matched by registry name, including addon arrows. */
    private static boolean isChaoticTier(DamageSource source) {
        Entity direct = source.getDirectEntity();
        if (direct != null && BuiltInRegistries.ENTITY_TYPE.getKey(direct.getType()).getPath().contains("chaotic")) return true;
        if (source.getEntity() instanceof LivingEntity living) {
            return isChaoticItem(living.getMainHandItem()) || isChaoticItem(living.getOffhandItem());
        }
        return false;
    }

    private static boolean isChaoticItem(ItemStack stack) {
        return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().contains("chaotic");
    }

    // endregion

    void logState() {
        LOGGER.debug("Guardian fight {} at {} killed={} spawning={} crystals={}/{}", id, origin, killed, spawn != null, aliveCrystals, totalCrystals());
    }
}
