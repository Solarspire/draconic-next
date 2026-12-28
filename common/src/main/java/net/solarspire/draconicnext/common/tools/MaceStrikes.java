package net.solarspire.draconicnext.common.tools;

import net.solarspire.draconicnext.api.tools.ToolRules;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions.Plasma;
import net.solarspire.draconicnext.common.world.WorldTasks;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/**
 * Server-driven mace moves (docs/next/gear.md section 3.6): the Skyfall Strike, the Meteor Slam and its plasma orbs,
 * and the shock of an ordinary smash. Movement is pushed to the wielder's client every tick; the wielder takes no fall
 * damage from any of it.
 */
public final class MaceStrikes {
    public static final int METEOR_COOLDOWN = 60;
    private static final int SKYFALL_COOLDOWN = 40, RISE_LIMIT = 30, DIVE_LIMIT = 40;
    /**
     * Ticks a move waits for the server to see it start: the wielder's client only moves once the push has reached it,
     * so before then a still player is latency, not a stalled rise or a blocked dive.
     */
    private static final int START_LIMIT = 30;
    private static final double DIVE_SPEED = 2.4, METEOR_SPEED = 2.8;
    private static final int EMBER = 0xFFFF7A2E, CRIMSON = 0xFFE0283C, VIOLET = 0xFFB04DFF;
    /**
     * Game time each player started their current move; a second move cannot start until the first lands. Entries
     * older than {@link #MOVE_LIMIT} are stale (a task dropped with its level) and ignored.
     */
    private static final Map<UUID, Long> ACTIVE = new HashMap<>();
    private static final int MOVE_LIMIT = 260;
    /** Game time each player may next Skyfall. */
    private static final Map<UUID, Long> SKYFALL_READY = new HashMap<>();

    private MaceStrikes() {}
    private static ToolRules rules() { return DraconicNext.core().toolRules(); }

    //region Skyfall Strike
    /** Flings the player up about {@code height} blocks, then drives them down onto {@code target}. */
    static void skyfall(ServerPlayer player, LivingEntity target, DraconicMaceItem mace, ItemStack stack, int height) {
        ServerLevel level = player.level();
        long now = level.getGameTime();
        if (busy(player) || SKYFALL_READY.getOrDefault(player.getUUID(), 0L) > now) return;
        // The strike hits with the mace as it was when launched: paying for the launch may empty it.
        double base = mace.attackDamage(stack);
        if (!player.getAbilities().instabuild) mace.spend(stack, mace.operationCost() * 64);
        SKYFALL_READY.put(player.getUUID(), now + SKYFALL_COOLDOWN);
        ACTIVE.put(player.getUUID(), now);
        push(player, new Vec3(0, rules().launchSpeed(height), 0));
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 1.2F, 0.55F);
        level.sendParticles(CustomParticleOptions.plasma(Plasma.SMOKE, 0.8F, 0.4F, 2.2F), true, false, player.getX(), player.getY() + 0.2, player.getZ(), 10, 0.5, 0.1, 0.5, 0.05);
        WorldTasks.add(level, new Skyfall(player, target, stack, height, base));
    }

    private static final class Skyfall implements WorldTasks.Task {
        private final ServerPlayer player;
        private final LivingEntity target;
        private final ItemStack stack;
        private final int height;
        private final double base;
        private final double startY;
        private int ticks, riseTicks, diveTicks;
        private double peakY, lastY;
        private boolean diving;

        Skyfall(ServerPlayer player, LivingEntity target, ItemStack stack, int height, double base) {
            this.player = player; this.target = target; this.stack = stack; this.height = height; this.base = base;
            this.startY = this.peakY = this.lastY = player.getY();
        }

        @Override public boolean tick(ServerLevel level) {
            if (player.isRemoved() || !player.isAlive() || player.level() != level) return finish();
            ticks++;
            shield(player);
            if (!diving) {
                peakY = Math.max(peakY, player.getY());
                boolean risen = peakY > startY + 0.05;
                if (risen) riseTicks++;
                boolean stalled = riseTicks > 3 && player.getY() <= lastY + 0.05;
                lastY = player.getY();
                if (stalled || riseTicks >= RISE_LIMIT || !risen && ticks >= START_LIMIT) diving = true;
                else return false;
            }
            diveTicks++;
            boolean live = target.isAlive() && !target.isRemoved() && target.level() == level;
            Vec3 aim = live ? target.position().add(0, target.getBbHeight() * 0.5, 0) : player.position().add(0, -8, 0);
            Vec3 velocity = aim.subtract(player.position()).normalize().scale(DIVE_SPEED);
            if (velocity.y > -0.6) velocity = new Vec3(velocity.x, -0.6, velocity.z);
            push(player, velocity);
            level.sendParticles(CustomParticleOptions.plasma(Plasma.EMBER, 0.85F, 0F, 1.2F, EMBER), true, false,
                    player.getX(), player.getY() + 1, player.getZ(), 2, 0.25, 0.4, 0.25, 0.02);
            boolean contact = live && player.getBoundingBox().inflate(0.9).intersects(target.getBoundingBox());
            if (contact || player.onGround() || player.isInWater() || diveTicks >= DIVE_LIMIT) {
                strike(level, live && player.distanceTo(target) < 4 ? target : null, Math.max(height, peakY - player.getY()));
                return finish();
            }
            return false;
        }

        private void strike(ServerLevel level, LivingEntity hit, double fall) {
            Vec3 at = hit != null ? hit.position() : player.position();
            if (hit != null) {
                DamageSource source = player.damageSources().mace(player);
                // Base, smash bonus and Density, like a falling hit.
                float damage = (float) (base + rules().smashDamage(fall)
                        + EnchantmentHelper.modifyFallBasedDamage(level, stack, hit, source, 0F) * fall);
                hit.hurtServer(level, source, damage);
                player.setLastHurtMob(hit);
            }
            shock(level, player, hit, at, 3.5 + fall / 8, true);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.3F, 0.8F);
            burst(level, at.add(0, 0.5, 0), 0.8F);
            push(player, new Vec3(0, 0.15, 0));
        }

        private boolean finish() {
            land(player);
            ACTIVE.remove(player.getUUID());
            return true;
        }
    }
    //endregion

    //region Meteor Slam
    /** Starts a dive; false if the player is already mid-move. */
    static boolean meteor(ServerPlayer player, DraconicMaceItem mace, ItemStack stack) {
        if (busy(player)) return false;
        ACTIVE.put(player.getUUID(), player.level().getGameTime());
        if (!player.getAbilities().instabuild) mace.spend(stack, mace.operationCost() * 128);
        if (player.isFallFlying()) player.stopFallFlying();
        ServerLevel level = player.level();
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.2F, 0.5F);
        WorldTasks.add(level, new Meteor(player, player.getY() + Math.max(0, player.fallDistance)));
        return true;
    }

    private static final class Meteor implements WorldTasks.Task {
        private final ServerPlayer player;
        private final double startY;
        private double lastY;
        private int ticks, diveTicks;

        Meteor(ServerPlayer player, double startY) { this.player = player; this.startY = startY; this.lastY = player.getY(); }

        @Override public boolean tick(ServerLevel level) {
            if (player.isRemoved() || !player.isAlive() || player.level() != level) return finish();
            ticks++;
            shield(player);
            Vec3 look = player.getLookAngle();
            push(player, new Vec3(look.x * 0.15, -METEOR_SPEED, look.z * 0.15));
            Vec3 at = player.position().add(0, 0.6, 0);
            level.sendParticles(CustomParticleOptions.plasma(Plasma.EMBER, 0.9F, 0F, 1.6F, EMBER), true, false, at.x, at.y, at.z, 3, 0.3, 0.6, 0.3, 0.02);
            level.sendParticles(CustomParticleOptions.plasma(Plasma.SMOKE, 0.8F, 0.5F, 1.8F), true, false, at.x, at.y + 1.2, at.z, 1, 0.2, 0.3, 0.2, 0.01);
            double drop = lastY - player.getY();
            lastY = player.getY();
            // Half the dive speed is the dive itself, not the hop or glide the player was in before the push reached them.
            if (diveTicks > 0 || drop >= METEOR_SPEED / 2) diveTicks++;
            boolean stuck = diveTicks > 3 ? drop < 0.3 : diveTicks == 0 && ticks >= START_LIMIT;
            if (player.onGround() || player.isInWater() || stuck || ticks > 200) {
                impact(level, Math.max(0, startY - player.getY()));
                return finish();
            }
            return false;
        }

        private void impact(ServerLevel level, double fall) {
            Vec3 at = player.position();
            double radius = rules().meteorRadius(fall);
            DamageSource source = player.damageSources().mace(player);
            for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius), e -> foe(player, e))) {
                double distance = entity.position().distanceTo(at);
                float damage = (float) rules().meteorDamage(fall, distance, radius);
                if (damage > 0) entity.hurtServer(level, source, damage);
            }
            shock(level, player, null, at, radius, false);
            level.levelEvent(2013, player.getOnPos(), 750);
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, true, true, at.x, at.y + 0.5, at.z, 1, 0, 0, 0, 0);
            burst(level, at.add(0, 0.5, 0), 1.6F);
            ring(level, at, radius);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 3F, 0.6F);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.5F, 0.7F);
            throwOrbs(level, player, at, fall, radius);
        }

        private boolean finish() {
            land(player);
            ACTIVE.remove(player.getUUID());
            return true;
        }
    }

    /** Plasma orbs arc out of the crater and fall on the nearest foes, or scatter round it when there are none. */
    private static void throwOrbs(ServerLevel level, ServerPlayer player, Vec3 at, double fall, double radius) {
        List<LivingEntity> foes = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius * 2), e -> foe(player, e)));
        foes.sort(Comparator.comparingDouble(e -> e.distanceToSqr(at)));
        int count = rules().meteorOrbs(fall);
        float damage = (float) rules().orbDamage(fall);
        RandomSource random = level.getRandom();
        for (int i = 0; i < count; i++) {
            LivingEntity target = foes.isEmpty() ? null : foes.get(i % foes.size());
            Vec3 spot = target != null ? null : at.add(Vec3.directionFromRotation(0, random.nextFloat() * 360).scale(radius * (0.6 + random.nextDouble() * 0.9)));
            WorldTasks.add(level, new Orb(player, at.add(0, 1, 0), target, spot, 14 + i * 2 + random.nextInt(4), 5 + random.nextDouble() * 4, damage));
        }
    }

    private static final class Orb implements WorldTasks.Task {
        private final ServerPlayer owner;
        private final Vec3 start;
        private final LivingEntity target;
        private final Vec3 spot;
        private final int flight;
        private final double apex;
        private final float damage;
        private int ticks;

        Orb(ServerPlayer owner, Vec3 start, LivingEntity target, Vec3 spot, int flight, double apex, float damage) {
            this.owner = owner; this.start = start; this.target = target; this.spot = spot; this.flight = flight; this.apex = apex; this.damage = damage;
        }

        private Vec3 destination() {
            if (target != null && target.isAlive() && !target.isRemoved()) return target.position().add(0, target.getBbHeight() * 0.5, 0);
            return spot != null ? spot : start;
        }

        @Override public boolean tick(ServerLevel level) {
            ticks++;
            double s = Math.min(1, ticks / (double) flight);
            Vec3 pos = start.lerp(destination(), s).add(0, apex * 4 * s * (1 - s), 0);
            level.sendParticles(CustomParticleOptions.plasma(Plasma.EMBER, 0.9F, 0F, 1.5F, EMBER), true, false, pos.x, pos.y, pos.z, 2, 0.08, 0.08, 0.08, 0.01);
            level.sendParticles(CustomParticleOptions.plasma(Plasma.EMBER, 0.7F, 0F, 1.0F, CRIMSON), true, false, pos.x, pos.y, pos.z, 1, 0.12, 0.12, 0.12, 0.02);
            if (s < 1) return false;
            DamageSource source = level.damageSources().explosion(owner, owner);
            for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos, pos).inflate(2.5), e -> foe(owner, e))) {
                if (entity.position().distanceTo(pos) <= 3) entity.hurtServer(level, source, damage);
            }
            level.sendParticles(ParticleTypes.EXPLOSION, true, true, pos.x, pos.y, pos.z, 1, 0.2, 0.2, 0.2, 0);
            burst(level, pos, 0.7F);
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.1F, 1.3F + level.getRandom().nextFloat() * 0.3F);
            return true;
        }
    }
    //endregion

    //region Shared
    /** The shock of an ordinary smash landing: knockback round the target and, from a high fall, a plasma burst. */
    static void smashLanded(ServerPlayer player, LivingEntity hit, double fall) {
        ServerLevel level = player.level();
        push(player, new Vec3(player.getDeltaMovement().x, 0.01, player.getDeltaMovement().z));
        player.setIgnoreFallDamageFromCurrentImpulse(true, player.position());
        shock(level, player, hit, hit.position(), 3.5 + Math.min(fall, 40) / 10, true);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                hit.onGround() ? (fall > 5 ? SoundEvents.MACE_SMASH_GROUND_HEAVY : SoundEvents.MACE_SMASH_GROUND) : SoundEvents.MACE_SMASH_AIR,
                SoundSource.PLAYERS, 1F, 1F);
        if (fall > 5) burst(level, hit.position().add(0, hit.getBbHeight() * 0.5, 0), 0.6F);
    }

    /** Pushes every foe within {@code radius} of {@code at} away from it (harder when close), skipping {@code hit}. */
    private static void shock(ServerLevel level, ServerPlayer player, LivingEntity hit, Vec3 at, double radius, boolean dust) {
        if (dust) level.levelEvent(2013, net.minecraft.core.BlockPos.containing(at).below(), 750);
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius), e -> e != hit && foe(player, e))) {
            Vec3 away = entity.position().subtract(at);
            double distance = away.length();
            if (distance > radius) continue;
            double power = (radius - distance) / radius * 1.6 * (1 - entity.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
            if (power <= 0) continue;
            Vec3 flat = new Vec3(away.x, 0, away.z);
            Vec3 dir = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
            entity.push(dir.x * power, 0.5 + 0.3 * power, dir.z * power);
            if (entity instanceof ServerPlayer other) other.connection.send(new ClientboundSetEntityMotionPacket(other));
            else entity.syncVelocity = true;
        }
    }

    /** Chaos-guardian-style plasma burst in the draconic palette. */
    private static void burst(ServerLevel level, Vec3 at, float size) {
        int n = Math.max(4, Math.round(12 * size));
        level.sendParticles(CustomParticleOptions.plasma(Plasma.EMBER, 0.9F, 0F, 2.0F * size, EMBER), true, false, at.x, at.y, at.z, n, 0.5 * size, 0.5 * size, 0.5 * size, 0.18);
        level.sendParticles(CustomParticleOptions.plasma(Plasma.EMBER, 0.8F, 0F, 1.6F * size, CRIMSON), true, false, at.x, at.y, at.z, n, 0.5 * size, 0.5 * size, 0.5 * size, 0.2);
        level.sendParticles(CustomParticleOptions.plasma(Plasma.EMBER, 0.55F, 0F, 1.2F * size, VIOLET), true, false, at.x, at.y, at.z, n / 2, 0.4 * size, 0.4 * size, 0.4 * size, 0.16);
        level.sendParticles(CustomParticleOptions.plasma(Plasma.SPARK, 0.9F, 0F, 1.5F), true, false, at.x, at.y, at.z, n * 2, 0.3 * size, 0.3 * size, 0.3 * size, 0.34);
    }

    /** A flat ring of embers racing out across the ground. */
    private static void ring(ServerLevel level, Vec3 at, double radius) {
        int points = Mth.clamp((int) (radius * 8), 24, 96);
        for (int i = 0; i < points; i++) {
            double a = Math.PI * 2 * i / points;
            double dx = Math.cos(a), dz = Math.sin(a);
            level.sendParticles(CustomParticleOptions.plasma(Plasma.EMBER, 0.85F, 0F, 1.3F, EMBER), true, false,
                    at.x + dx * 0.8, at.y + 0.3, at.z + dz * 0.8, 0, dx, 0.02, dz, radius * 0.06);
        }
    }

    /** Living things a mace move may hurt or shove: not the wielder, allies, own pets, marker stands or flying creatives. */
    public static boolean foe(Player player, LivingEntity entity) {
        if (entity == player || !entity.isAlive() || entity.isSpectator() || player.isAlliedTo(entity)) return false;
        if (entity instanceof TamableAnimal animal && animal.isTame() && animal.isOwnedBy(player)) return false;
        if (entity instanceof ArmorStand stand && stand.isMarker()) return false;
        if (entity instanceof Player other && (other.isCreative() && other.getAbilities().flying || !player.canHarmPlayer(other))) return false;
        return true;
    }

    private static boolean busy(ServerPlayer player) {
        Long started = ACTIVE.get(player.getUUID());
        return started != null && player.level().getGameTime() - started < MOVE_LIMIT && player.level().getGameTime() >= started;
    }

    private static void push(ServerPlayer player, Vec3 velocity) {
        player.setDeltaMovement(velocity);
        player.connection.send(new ClientboundSetEntityMotionPacket(player));
    }

    /**
     * No fall damage while a move carries the player: the impulse point follows them each tick, so landing only counts
     * the last tick's drop (under 3 blocks at dive speed). The fall distance itself is kept, so a hit the player swings
     * during a dive still gets its smash bonus; {@link #land} clears it when the move ends.
     */
    private static void shield(ServerPlayer player) {
        player.setIgnoreFallDamageFromCurrentImpulse(true, player.position());
    }

    private static void land(ServerPlayer player) {
        player.resetFallDistance();
        player.setIgnoreFallDamageFromCurrentImpulse(true, player.position());
    }
    //endregion
}
