package net.solarspire.draconicnext.common.world;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions.Kind;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import java.util.function.Supplier;

/**
 * The dragon heart left by a slain Ender Dragon or Chaos Guardian (docs/next/audit.md, "Dragon heart"). It first
 * <b>forms</b>: rises a little over eight seconds while motes gather into it. Then it <b>seeks</b> the nearest player
 * within {@link #SEEK_RANGE} blocks, accelerating towards them, and turns into the heart item at their feet. With nobody
 * near it <b>settles</b>, sinking until it touches a block, and drops there. It never lives longer than
 * {@link #MAX_AGE} ticks. {@code DragonHeartRenderer} draws it.
 */
public final class DragonHeartEntity extends Entity {
    public static final int FORM_TICKS = 160, MAX_AGE = 1200;
    static final double SEEK_RANGE = 160, RISE = 1.5, CATCH_DISTANCE = 1.4, MAX_SPEED = 1.1, ACCEL = 0.035, SINK_SPEED = 0.06;
    private static final EntityDataAccessor<Integer> AGE = SynchedEntityData.defineId(DragonHeartEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> SEEKING = SynchedEntityData.defineId(DragonHeartEntity.class, EntityDataSerializers.BOOLEAN);
    private @Nullable Player target;
    private double speed, baseY = Double.NaN;

    public DragonHeartEntity(EntityType<? extends DragonHeartEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setPermanentlyInvulnerable(true);
    }
    /** Spawns a heart at {@code at}; does nothing when the dragon heart item is not registered. */
    public static void spawn(ServerLevel level, Vec3 at) {
        if (DraconicNext.content().items.get("dragon_heart") == null) return;
        DragonHeartEntity heart = new DragonHeartEntity(DraconicNext.content().world.heartEntity.get(), level);
        heart.setPos(at.x, at.y, at.z);
        level.addFreshEntity(heart);
    }
    public int age() { return entityData.get(AGE); }
    public boolean seeking() { return entityData.get(SEEKING); }
    /** 0 when forming starts, 1 once fully formed. */
    public float formed(float partialTicks) { return Math.min(1F, (age() + partialTicks) / FORM_TICKS); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(AGE, 0);
        builder.define(SEEKING, false);
    }
    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount) { return false; }
    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return true; }
    @Override protected void readAdditionalSaveData(ValueInput input) {
        // Out-of-range values (including saves from before this timeline) simply restart forming.
        int age = input.getIntOr("heart_age", 0);
        entityData.set(AGE, age < 0 || age > MAX_AGE ? 0 : age);
    }
    @Override protected void addAdditionalSaveData(ValueOutput output) { output.putInt("heart_age", age()); }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel server)) {
            clientEffects();
            return;
        }
        int age = age() + 1;
        entityData.set(AGE, age);
        if (Double.isNaN(baseY)) baseY = getY();
        if (age >= MAX_AGE) {
            deliver(server, position());
            return;
        }
        Vec3 motion;
        if (age <= FORM_TICKS) {
            double t = age / (double) FORM_TICKS, eased = t * t * (3 - 2 * t);
            motion = new Vec3(0, baseY + RISE * eased - getY(), 0);
        } else {
            if (target == null || !target.isAlive() || target.level() != server || age % 20 == 0) {
                target = server.getNearestPlayer(getX(), getY(), getZ(), SEEK_RANGE, false);
            }
            entityData.set(SEEKING, target != null);
            motion = target != null ? seek(server, target) : settle(server);
            if (motion == null) return;
        }
        setDeltaMovement(motion);
        setPos(position().add(motion));
    }

    private @Nullable Vec3 seek(ServerLevel level, Player player) {
        Vec3 aim = player.position().add(0, player.getBbHeight() * 0.5, 0), offset = aim.subtract(position());
        double distance = offset.length();
        if (distance < CATCH_DISTANCE) {
            deliver(level, player.position());
            return null;
        }
        speed = Math.min(MAX_SPEED, speed + ACCEL);
        return offset.scale(Math.min(speed, distance) / distance);
    }

    private @Nullable Vec3 settle(ServerLevel level) {
        speed = 0;
        Vec3 next = position().add(0, -SINK_SPEED, 0);
        BlockPos below = BlockPos.containing(next);
        if (next.y <= level.getMinY() || !level.getBlockState(below).getCollisionShape(level, below).isEmpty()) {
            deliver(level, position());
            return null;
        }
        return next.subtract(position());
    }

    private void deliver(ServerLevel level, Vec3 at) {
        Supplier<Item> heart = DraconicNext.content().items.get("dragon_heart");
        if (heart != null) {
            ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(heart.get()));
            item.setDeltaMovement(Vec3.ZERO);
            item.setNoPickUpDelay();
            level.addFreshEntity(item);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.NEUTRAL, 1.2F, 0.7F);
            level.sendParticles(CustomParticleOptions.effect(Kind.DRAGON_HEART, 0xFFFF3050, 1, at.x, at.y + 0.5, at.z, 0),
                    true, true, at.x, at.y + 0.5, at.z, 24, 1.5, 1.5, 1.5, 0);
        }
        discard();
    }

    /** Forming: motes spiral in from a ring 5 to 9 blocks out, more of them as the heart nears completion. Seeking: a trail. */
    private void clientEffects() {
        var random = level().getRandom();
        double cx = getX(), cy = getY() + 0.55, cz = getZ();
        if (!seeking()) {
            float formed = formed(0);
            if (formed >= 1F) return;
            int motes = 2 + (int) (formed * 7);
            for (int i = 0; i < motes; i++) {
                double angle = random.nextDouble() * Math.PI * 2, radius = 5 + random.nextDouble() * 4;
                level().addAlwaysVisibleParticle(CustomParticleOptions.effect(Kind.DRAGON_HEART, -1, 1, cx, cy, cz, 0),
                        cx + Math.cos(angle) * radius, cy + (random.nextDouble() - 0.3) * 3, cz + Math.sin(angle) * radius, 0, 0, 0);
            }
        } else {
            Vec3 back = getDeltaMovement().scale(-2);
            level().addAlwaysVisibleParticle(CustomParticleOptions.effect(Kind.DRAGON_HEART, 0xFFFF4060, 1, cx + back.x, cy + back.y, cz + back.z, 0),
                    cx + (random.nextDouble() - 0.5) * 0.4, cy + (random.nextDouble() - 0.5) * 0.4, cz + (random.nextDouble() - 0.5) * 0.4, 0, 0, 0);
        }
    }
}
