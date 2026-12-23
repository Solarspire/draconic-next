package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The hand-off from a dying chaos guardian to the Devourer of Gods ({@code dog}
 * mod). The guardian bursts into the Devourer's cosmic worm ritual and its boss bar is replaced by a glitching one
 * reading "I'm not done yet..." for the length of the crystal shatter. The ritual entity drives itself once spawned.
 * The Devourer mod is optional: it is located by registry id ({@code dog:cosmic_worm_ritual}) and its
 * {@code setSummoner(Vec3)} and {@code setDraconic()} are called reflectively, so there is no compile or runtime
 * dependency. {@code setDraconic()} asks for the harder Draconic tier; a Devourer mod without it summons its normal
 * boss. Not persisted, as in
 * the ritual itself is a normal saved entity, only the glitched bar is lost on a restart.
 */
public final class DevourerSummonSequence {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final Identifier RITUAL = Identifier.fromNamespaceAndPath("dog", "cosmic_worm_ritual");
    private static final String MESSAGE = "I'm not done yet...";
    /** Glitched bar lifetime: as long as the crystal shatter. */
    public static final int BAR_TICKS = ChaosCrystalShatter.LIFETIME;
    private static final double BAR_RANGE = 192D;

    private final ServerLevel level;
    private final BlockPos pos;
    private final @Nullable UUID summonerId;
    private final ServerBossEvent bar;
    private final Set<UUID> barSynced = new HashSet<>();
    private int ticks;
    private boolean finished;

    private DevourerSummonSequence(ServerLevel level, BlockPos pos, @Nullable UUID summonerId) {
        this.level = level;
        this.pos = pos.immutable();
        this.summonerId = summonerId;
        this.bar = new ServerBossEvent(UUID.randomUUID(), Component.literal(MESSAGE), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS);
        bar.setCreateWorldFog(true);
    }

    /** Whether the Devourer of Gods mod is installed (nothing to summon otherwise). */
    public static boolean canSummon() {
        return BuiltInRegistries.ENTITY_TYPE.containsKey(RITUAL);
    }

    /** Starts the hand-off at {@code pos}, crediting {@code summonerId} (falls back to the nearest player). */
    public static void trigger(ServerLevel level, BlockPos pos, @Nullable UUID summonerId) {
        if (!canSummon()) return;
        GuardianFights.data(level).addSequence(new DevourerSummonSequence(level, pos, summonerId));
    }

    boolean isFinished() { return finished; }

    void tick() {
        if (finished) return;
        if (ticks == 0) spawnRitual();
        updateTrackedPlayers();
        if (++ticks >= BAR_TICKS) end();
    }

    private void spawnRitual() {
        Player summoner = resolveSummoner();
        if (summoner == null) {
            end();
            return;
        }
        Optional<EntityType<?>> type = BuiltInRegistries.ENTITY_TYPE.getOptional(RITUAL);
        if (type.isEmpty()) {
            end();
            return;
        }
        Entity ritual = type.get().create(level, EntitySpawnReason.EVENT);
        if (ritual == null) {
            end();
            return;
        }
        ritual.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        // setSummoner(position): the ritual moves to the summoner and remembers where they stood.
        if (!invokeSetSummoner(ritual, summoner.position())) ritual.snapTo(summoner.getX(), summoner.getY(), summoner.getZ());
        requestDraconicTier(ritual);
        level.addFreshEntity(ritual);
    }

    private static boolean invokeSetSummoner(Entity ritual, Vec3 position) {
        try {
            Method method = ritual.getClass().getMethod("setSummoner", Vec3.class);
            method.invoke(ritual, position);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("Devourer ritual has no usable setSummoner(Vec3); spawning it at the summoner instead", e);
            return false;
        }
    }

    private static void requestDraconicTier(Entity ritual) {
        try {
            ritual.getClass().getMethod("setDraconic").invoke(ritual);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("Devourer ritual has no usable setDraconic(); it summons its normal boss", e);
        }
    }

    private @Nullable Player resolveSummoner() {
        if (summonerId != null) {
            Player player = level.getPlayerByUUID(summonerId);
            if (player != null && player.isAlive()) return player;
        }
        return level.getNearestPlayer(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 256, false);
    }

    private void updateTrackedPlayers() {
        AABB box = new AABB(pos).inflate(BAR_RANGE);
        List<ServerPlayer> nearby = new ArrayList<>();
        for (ServerPlayer player : level.players()) if (box.intersects(player.getBoundingBox())) nearby.add(player);
        for (ServerPlayer player : new ArrayList<>(bar.getPlayers())) {
            if (!nearby.contains(player)) {
                bar.removePlayer(player);
                barSynced.remove(player.getUUID());
            }
        }
        for (ServerPlayer player : nearby) {
            bar.addPlayer(player);
            if (barSynced.add(player.getUUID())) DraconicNext.platform().sendToPlayer(player, GuardianBarPayload.glitched(bar.getId()));
        }
    }

    private void end() {
        bar.removeAllPlayers();
        bar.setVisible(false);
        finished = true;
    }

    /** Server stop: drops the glitched bar. */
    void dispose() {
        bar.removeAllPlayers();
        finished = true;
    }
}
