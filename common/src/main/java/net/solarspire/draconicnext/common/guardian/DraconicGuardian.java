package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.api.guardian.AttackDecision;
import net.solarspire.draconicnext.api.guardian.GuardianController;
import net.solarspire.draconicnext.api.guardian.GuardianMemory;
import net.solarspire.draconicnext.api.guardian.GuardianPhase;
import net.solarspire.draconicnext.api.guardian.GuardianRules;
import net.solarspire.draconicnext.api.guardian.GuardianTimeline;
import net.solarspire.draconicnext.api.guardian.ShieldHit;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.guardian.phase.AscendPhase;
import net.solarspire.draconicnext.common.guardian.phase.GuardianPhaseInstance;
import net.solarspire.draconicnext.common.guardian.phase.GuardianPhaseManager;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.DragonFlightHistory;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The Chaos Guardian (docs/next/guardian.md). One 16x8 hitbox; head and neck hits count as weak-spot hits. Flight is a
 * banked glider steered toward the current phase's target; damage runs through the core aegis pipeline.
 */
public class DraconicGuardian extends Mob implements Enemy {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Bolt power and splash reach of every guardian bolt, as the 1.12.2 bolts (91 damage at the burst, see GuardianRules). */
    public static final float BOLT_POWER = 15F;
    public static final double BOLT_RADIUS = 15D;
    /** Ticks after summoning during which the guardian takes no damage. */
    private static final int EMERGENCE_TICKS = 40;
    /** Hits ram damage at full speed on top of the base. */
    private static final float RAM_BASE = 15F, RAM_SPEED = 15F;
    private static final float BITE_DAMAGE = 20F;
    /** Glider: blocks per tick considered "full speed" for rams and flapping. */
    private static final double FULL_SPEED = 3.0D;

    private static final EntityDataAccessor<Integer> DATA_PHASE = SynchedEntityData.defineId(DraconicGuardian.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_CRYSTAL = SynchedEntityData.defineId(DraconicGuardian.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_SHIELD = SynchedEntityData.defineId(DraconicGuardian.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_MAX_SHIELD = SynchedEntityData.defineId(DraconicGuardian.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Optional<BlockPos>> DATA_ORIGIN = SynchedEntityData.defineId(DraconicGuardian.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);
    private static final EntityDataAccessor<Integer> DATA_DEATH_TICKS = SynchedEntityData.defineId(DraconicGuardian.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3fc> DATA_BEAM_START = SynchedEntityData.defineId(DraconicGuardian.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3fc> DATA_BEAM_END = SynchedEntityData.defineId(DraconicGuardian.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Float> DATA_BEAM_POWER = SynchedEntityData.defineId(DraconicGuardian.class, EntityDataSerializers.FLOAT);
    // VALUE is defined before COUNT: synced items are applied in id order, so the value is current when COUNT fires.
    private static final EntityDataAccessor<Integer> DATA_SYNC_VALUE = SynchedEntityData.defineId(DraconicGuardian.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_SYNC_COUNT = SynchedEntityData.defineId(DraconicGuardian.class, EntityDataSerializers.INT);
    /** 0 normal death, -1 Devourer hand-off chosen, positive values are transform ticks. */
    private static final EntityDataAccessor<Integer> DATA_DEVOURER_TRANSFORM = SynchedEntityData.defineId(DraconicGuardian.class, EntityDataSerializers.INT);

    public final DragonFlightHistory flightHistory = new DragonFlightHistory();
    public float oFlapTime;
    public float flapTime;
    /** Yaw rate in degrees per tick: the bank of the glider, also used to swing the head into turns. */
    public float bank;
    public boolean slowed;
    private final GuardianPhaseManager phaseManager;
    private @Nullable GuardianController controller;
    private @Nullable GuardianCrystal linkedCrystal;
    private @Nullable GuardianFightManager fight;
    private @Nullable UUID killerId;
    private @Nullable UUID lastAttacker;
    private long lastAttackTime;
    private @Nullable UUID vendettaTarget;
    private @Nullable GuardianMemory pendingMemory;
    private int growlTime = 160;
    private int strikeSoundCooldown;
    private Vec3 headPos = Vec3.ZERO, neckPos = Vec3.ZERO, bodyPos = Vec3.ZERO;
    private boolean allowRemoval;
    /** Flying home after straying past the leash (see {@link GuardianLeash}). */
    private boolean returning;
    /** Client: last phase sync counter seen; -1 until the initial value arrives (which is not a phase event). */
    private int lastSyncCount = -1;

    public DraconicGuardian(EntityType<? extends DraconicGuardian> type, Level level) {
        super(type, level);
        AttributeInstance maxHealth = getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) maxHealth.setBaseValue(GuardianConfig.current().chaosGuardianHealth());
        setHealth(getMaxHealth());
        noPhysics = true;
        setPersistenceRequired();
        phaseManager = new GuardianPhaseManager(this);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, GuardianConfig.DEFAULTS.chaosGuardianHealth()).add(Attributes.CAMERA_DISTANCE, 16.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_PHASE, GuardianPhase.IDLE.id());
        builder.define(DATA_CRYSTAL, -1);
        builder.define(DATA_SHIELD, 0F);
        builder.define(DATA_MAX_SHIELD, (float) GuardianConfig.current().guardianShield());
        builder.define(DATA_ORIGIN, Optional.empty());
        builder.define(DATA_DEATH_TICKS, 0);
        builder.define(DATA_BEAM_START, new Vector3f());
        builder.define(DATA_BEAM_END, new Vector3f());
        builder.define(DATA_BEAM_POWER, 0F);
        builder.define(DATA_SYNC_VALUE, 0);
        builder.define(DATA_SYNC_COUNT, 0);
        builder.define(DATA_DEVOURER_TRANSFORM, 0);
    }

    // region accessors

    public static GuardianRules rules() { return DraconicNext.core().guardianRules(); }

    public GuardianPhaseManager phases() { return phaseManager; }

    /** Server-side decision/damage state; created lazily from the active core. */
    public GuardianController controller() {
        if (controller == null) {
            controller = DraconicNext.core().createGuardianController(GuardianConfig.current().settings()
                    .withHealth(Math.max(1, (int) getMaxHealth())), getUUID().getLeastSignificantBits() ^ level().getGameTime());
            if (pendingMemory != null) controller.restore(pendingMemory);
            pendingMemory = null;
        }
        return controller;
    }

    public @Nullable GuardianFightManager fight() { return fight; }

    public void setFight(@Nullable GuardianFightManager fight) { this.fight = fight; }

    public @Nullable BlockPos arenaOrigin() { return entityData.get(DATA_ORIGIN).orElse(null); }

    public void setArenaOrigin(@Nullable BlockPos origin) { entityData.set(DATA_ORIGIN, Optional.ofNullable(origin)); }

    /** The arena origin, or the guardian's own position for a guardian without a fight. */
    public BlockPos arenaOrFallback() {
        BlockPos origin = arenaOrigin();
        return origin == null ? blockPosition() : origin;
    }

    /** Arena-relative offset as an absolute block centre. */
    public Vec3 arenaPoint(GuardianRules.Offset offset) {
        BlockPos origin = arenaOrFallback();
        return Vec3.atCenterOf(origin.offset(offset.x(), offset.y(), offset.z()));
    }

    public float getShieldPower() { return entityData.get(DATA_SHIELD); }

    public void setShieldPower(float shield) {
        entityData.set(DATA_SHIELD, Math.max(0F, shield));
        if (fight != null) fight.guardianUpdate(this);
    }

    /** Maximum aegis at the current fight size (synchronised for rendering). */
    public float maxShield() { return entityData.get(DATA_MAX_SHIELD); }

    public float shieldFraction() {
        float max = maxShield();
        return max <= 0 ? 0F : Math.clamp(getShieldPower() / max, 0F, 1F);
    }

    public int aliveCrystals() {
        return fight == null ? 0 : fight.crystalsCounted() ? fight.aliveCrystals() : fight.totalCrystals();
    }

    public int totalCrystals() { return fight == null ? 0 : fight.totalCrystals(); }

    public int getDeathTicks() { return entityData.get(DATA_DEATH_TICKS); }

    public void setDeathTicks(int ticks) { entityData.set(DATA_DEATH_TICKS, ticks); }

    public boolean isDeathSequence() { return phaseManager.currentType() == GuardianPhase.DYING; }

    /** Zero is a normal death, -1 is the Devourer hand-off before the rise and positive values are rise ticks. */
    public int getDevourerTransformTicks() { return entityData.get(DATA_DEVOURER_TRANSFORM); }

    public void setDevourerTransformTicks(int ticks) { entityData.set(DATA_DEVOURER_TRANSFORM, ticks); }

    public boolean isDevourerDeath() { return getDevourerTransformTicks() != 0; }

    /** No damage at all: emerging, drawing on the Chaos Crystal or dying. */
    public boolean isImmune() { return tickCount < EMERGENCE_TICKS && !level().isClientSide() || phaseManager.current().invulnerable(); }

    public boolean isExposed() { return !level().isClientSide() && controller != null && controller.exposed(); }

    /** The crystal currently feeding the guardian (drawn as the chaos tether). */
    public @Nullable GuardianCrystal linkedCrystal() {
        if (level().isClientSide()) {
            int id = entityData.get(DATA_CRYSTAL);
            return id >= 0 && level().getEntity(id) instanceof GuardianCrystal crystal ? crystal : null;
        }
        return linkedCrystal;
    }

    /** Beam start (absolute), end (absolute) and power; power zero means no beam. Above 1 is the lance flash. */
    public void setBeam(@Nullable Vec3 start, @Nullable Vec3 end, float power) {
        if (start == null || end == null || power <= 0) {
            if (entityData.get(DATA_BEAM_POWER) != 0) entityData.set(DATA_BEAM_POWER, 0F);
            return;
        }
        Vec3 pos = position();
        entityData.set(DATA_BEAM_START, new Vector3f((float) (start.x - pos.x), (float) (start.y - pos.y), (float) (start.z - pos.z)));
        entityData.set(DATA_BEAM_END, new Vector3f((float) (end.x - pos.x), (float) (end.y - pos.y), (float) (end.z - pos.z)));
        entityData.set(DATA_BEAM_POWER, power);
    }

    public float beamPower() { return entityData.get(DATA_BEAM_POWER); }
    public Vector3fc beamStart() { return entityData.get(DATA_BEAM_START); }
    public Vector3fc beamEnd() { return entityData.get(DATA_BEAM_END); }

    /** Small phase events for clients (e.g. a charge restart), delivered to the current phase through synchronised data. */
    public void sendPhaseSync(int func, int value) {
        entityData.set(DATA_SYNC_VALUE, (func & 0xFF) << 24 | (value & 0xFFFFFF));
        entityData.set(DATA_SYNC_COUNT, entityData.get(DATA_SYNC_COUNT) + 1);
    }

    /** Alive, non-creative, non-spectator players within 300 blocks. */
    public boolean isAgroTarget(@Nullable Player player) {
        return player != null && player.isAlive() && !player.isSpectator() && !player.isCreative() && player.level() == level()
                && player.distanceToSqr(this) <= 300 * 300;
    }

    /** Valid attack targets: agro targets within the target range of the arena. */
    public List<Player> targetOptions() {
        List<Player> options = new ArrayList<>();
        BlockPos origin = arenaOrigin();
        double range = rules().targetRange();
        for (Player player : level().players()) {
            if (origin != null && player.distanceToSqr(Vec3.atCenterOf(origin)) > range * range) continue;
            if (isAgroTarget(player)) options.add(player);
        }
        return options;
    }

    /** Picks the player an attack goes after. */
    public @Nullable Player pickTarget(AttackDecision.Target mode) {
        if (mode == AttackDecision.Target.NONE) return null;
        List<Player> options = targetOptions();
        if (mode == AttackDecision.Target.VENDETTA && vendettaTarget != null) {
            for (Player player : options) if (player.getUUID().equals(vendettaTarget)) return player;
        }
        if (options.isEmpty()) return null;
        // Recent attackers draw its attention half of the time.
        if (lastAttacker != null && level().getGameTime() - lastAttackTime < 200 && random.nextBoolean()) {
            for (Player player : options) if (player.getUUID().equals(lastAttacker)) return player;
        }
        return options.get(random.nextInt(options.size()));
    }

    /** Distance to the vendetta player, or -1. */
    public double vendettaDistance() {
        if (vendettaTarget == null) return -1;
        for (Player player : targetOptions()) if (player.getUUID().equals(vendettaTarget)) return player.distanceTo(this);
        return -1;
    }

    /** Starts what the planner decided: charged attacks ascend first, targeted attacks need a player. */
    public void startAttack(AttackDecision decision) {
        GuardianPhase phase = decision.phase();
        if (phase == null) return;
        if (phase.charged()) {
            phaseManager.<AscendPhase>set(GuardianPhase.ASCEND).launch(phase);
            return;
        }
        Player target = pickTarget(decision.target());
        if (phase.targeted() && target == null) {
            controller().attackStarted(phase);
            controller().attackFinished(phase, false);
            return;
        }
        GuardianPhaseInstance instance = phaseManager.set(phase);
        if (target != null) instance.setTarget(target);
    }

    /** Where bolts leave the mouth. */
    public Vec3 mouth() {
        Vec3 forward = forward();
        return headPos.add(forward.scale(1.5D)).add(0, 0.5D, 0);
    }

    public Vec3 headPosition() { return headPos; }

    /** Unit vector the glider faces (dragon yaw convention: yaw 0 faces -z). */
    public Vec3 forward() {
        float yaw = getYRot() * Mth.DEG_TO_RAD;
        return new Vec3(Mth.sin(yaw), 0, -Mth.cos(yaw));
    }

    /** Dragon yaw that faces along (dx, dz). */
    public static float yawToward(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(dx, -dz));
    }

    /** Turns toward a point by at most {@code maxStep} degrees. */
    public void turnToward(Vec3 point, float maxStep) {
        float target = yawToward(point.x - getX(), point.z - getZ());
        float diff = Mth.wrapDegrees(target - getYRot());
        bank = Math.clamp(diff, -maxStep, maxStep);
        setYRot(getYRot() + bank);
        yBodyRot = getYRot();
    }

    // endregion

    // region tick / movement

    @Override
    public void tick() {
        super.tick();
        if (strikeSoundCooldown > 0) strikeSoundCooldown--;
        if (!(level() instanceof ServerLevel server)) return;
        validateMaxHealth();
        GuardianController brain = controller();
        brain.observe(fight == null ? targetOptions().size() : fight.engagedPlayers());
        float max = brain.maxShield();
        float previousMax = maxShield();
        if (Math.abs(max - previousMax) > 0.5F) {
            // Fight size changed: the aegis keeps its fraction.
            float fraction = previousMax <= 0 ? 1F : getShieldPower() / previousMax;
            entityData.set(DATA_MAX_SHIELD, max);
            setShieldPower(fraction * max);
        }
        if (!isDeathSequence()) {
            float shield = brain.regenerate(getShieldPower(), aliveCrystals(), totalCrystals());
            if (shield != getShieldPower()) setShieldPower(shield);
        }
        if (fight == null && tickCount % 20 == 0) {
            fight = GuardianFights.findForGuardian(server, getUUID());
            if (fight != null) fight.guardianUpdate(this);
        }
    }

    /** Re-asserts max health if another mod or bad save data zeroed it. */
    private void validateMaxHealth() {
        if (getMaxHealth() >= 1F) return;
        AttributeInstance attribute = getAttribute(Attributes.MAX_HEALTH);
        if (attribute == null) return;
        LOGGER.error("Guardian max health was {} (base {}). Restoring it.", getMaxHealth(), attribute.getBaseValue());
        attribute.removeModifiers();
        attribute.setBaseValue(GuardianConfig.current().chaosGuardianHealth());
        if (getHealth() < 1F) setHealth(getMaxHealth());
    }

    @Override
    public void aiStep() {
        GuardianPhaseInstance phase = phaseManager.current();
        if (level().isClientSide()) {
            setHealth(getHealth());
            clientSounds(phase);
        }
        oFlapTime = flapTime;
        flap(phase);
        setYRot(Mth.wrapDegrees(getYRot()));
        if (isNoAi()) {
            flapTime = 0.5F;
            return;
        }
        flightHistory.record(getY(), getYRot());

        if (level() instanceof ServerLevel server) {
            if (headPos == Vec3.ZERO) updateParts();
            updateLinkedCrystal(server);
            phase.serverTick(server);
            if (phaseManager.current() != phase) {
                phase = phaseManager.current();
                phase.serverTick(server);
            }
            phaseManager.globalServerTick();
            if (!isDeathSequence()) {
                Vec3 target = phase.targetLocation();
                BlockPos origin = arenaOrigin();
                if (origin != null) {
                    // The leash: goals stay over the arena, and a guardian that strayed flies home whatever it was doing.
                    returning = GuardianLeash.returning(returning, position(), origin);
                    target = returning ? GuardianLeash.home(origin) : target == null ? null : GuardianLeash.goal(target, origin);
                }
                if (phase.hovering() && !returning) hover(target, origin);
                else if (target != null) glide(phase, target, origin);
            }
        } else {
            getInterpolation().interpolate();
            phase.clientTick();
        }

        yBodyRot = getYRot();
        updateParts();

        if (level() instanceof ServerLevel server) {
            if (!isDeathSequence() && !phase.hovering()) contact(server);
            slowed = smash(server);
            if (fight != null) fight.guardianUpdate(this);
        }
    }

    private void clientSounds(GuardianPhaseInstance phase) {
        if (isSilent()) return;
        float now = Mth.sin(flapTime * Mth.TWO_PI), before = Mth.sin(oFlapTime * Mth.TWO_PI);
        // The downstroke: the wing passes through level on its way down.
        if (before > 0F && now <= 0F) {
            level().playLocalSound(getX(), getY(), getZ(), SoundEvents.ENDER_DRAGON_FLAP, getSoundSource(), 1.4F, 0.75F + random.nextFloat() * 0.25F, false);
        }
        if (!phase.hovering() && --growlTime < 0) {
            level().playLocalSound(getX(), getY(), getZ(), SoundEvents.ENDER_DRAGON_GROWL, getSoundSource(), 1.1F, 0.7F + random.nextFloat() * 0.25F, false);
            growlTime = 240 + random.nextInt(240);
        }
    }

    /** Wing beats: slow glides, fast climbs, steady beats while hovering. */
    private void flap(GuardianPhaseInstance phase) {
        Vec3 motion = getDeltaMovement();
        float rate;
        if (phase.hovering()) {
            rate = 0.085F;
        } else {
            float speed = (float) Math.min(1D, motion.horizontalDistance() / FULL_SPEED);
            float climb = Math.clamp((float) motion.y * 2F, 0F, 1F);
            rate = 0.03F + 0.05F * climb + 0.02F * (1F - speed);
        }
        if (slowed) rate *= 0.6F;
        flapTime += rate;
    }

    /** Whether the guardian is flying home after straying past the leash. */
    public boolean isReturning() { return returning; }

    /**
     * Banked glider: the yaw rate eases toward a turn limited by the phase's turn rate (less at speed), speed drops when
     * the goal is off the nose, and velocity eases toward the desired velocity so the body keeps its momentum. Near the
     * edge of the arena a guardian heading outward turns harder and slows, and no step carries it through the leash wall.
     */
    private void glide(GuardianPhaseInstance phase, Vec3 target, @Nullable BlockPos origin) {
        Vec3 to = target.subtract(position());
        double distance = to.length();
        float desiredYaw = yawToward(to.x, to.z);
        float diff = Mth.wrapDegrees(desiredYaw - getYRot());
        float speedNow = (float) getDeltaMovement().horizontalDistance();
        Vec3 heading = speedNow > 0.05F ? getDeltaMovement() : forward();
        double pressure = origin == null ? 0D : GuardianLeash.pressure(position(), heading, origin);
        float maxTurn = phase.turnRate() / (1F + speedNow * 0.6F) * (1F + 2F * (float) pressure);
        float wantedRate = Math.clamp(diff * 0.25F, -maxTurn, maxTurn);
        bank += (wantedRate - bank) * 0.3F;
        setYRot(getYRot() + bank);

        Vec3 forward = forward();
        double align = Math.max(0D, Math.cos(Math.toRadians(diff)));
        double speed = phase.cruiseSpeed() * (0.45D + 0.55D * align) * (1D - 0.5D * pressure);
        double arrival = phase.arrivalRadius();
        if (arrival > 0 && distance < arrival) speed *= Math.max(0.25D, distance / arrival);
        double climb = Math.clamp(to.y * 0.08D, -phase.climbRate(), phase.climbRate());
        Vec3 desired = forward.scale(speed).add(0, climb, 0);
        Vec3 velocity = getDeltaMovement().lerp(desired, Math.max(phase.acceleration(), 0.15D + 0.25D * pressure));
        if (slowed) velocity = velocity.scale(0.85D);
        step(velocity, origin);
    }

    /** Station keeping for hovering phases: drift to the point, bleed off speed. */
    private void hover(@Nullable Vec3 target, @Nullable BlockPos origin) {
        Vec3 velocity = getDeltaMovement().scale(0.8D);
        if (target != null) {
            Vec3 pull = target.subtract(position()).scale(0.05D);
            if (pull.length() > 0.45D) pull = pull.normalize().scale(0.45D);
            velocity = velocity.lerp(pull, 0.2D);
        }
        bank *= 0.8F;
        step(velocity, origin);
    }

    /** Moves by {@code velocity}, cut back at the leash wall (the cut is kept: momentum never pushes through it). */
    private void step(Vec3 velocity, @Nullable BlockPos origin) {
        if (origin != null) velocity = GuardianLeash.constrain(position(), velocity, origin);
        setDeltaMovement(velocity);
        move(MoverType.SELF, velocity);
    }

    /** Body geometry of the dragon model: head and neck ahead along the facing, lagging into turns. */
    private void updateParts() {
        float pitch = (float) (flightHistory.get(5).y() - flightHistory.get(10).y()) * 10.0F * Mth.DEG_TO_RAD;
        float yaw = (getYRot() - bank * 0.6F) * Mth.DEG_TO_RAD;
        Vec3 heading = new Vec3(Mth.sin(yaw) * Mth.cos(pitch), Mth.sin(pitch), -Mth.cos(yaw) * Mth.cos(pitch));
        float lift = phaseManager.current().hovering() ? -1.0F : (float) (flightHistory.get(5).y() - flightHistory.get(0).y());
        Vec3 pos = position();
        bodyPos = pos.add(forward().scale(0.5D));
        neckPos = pos.add(heading.scale(5.5D)).add(0, lift, 0);
        headPos = pos.add(heading.scale(6.5D)).add(0, lift, 0);
    }

    private static AABB box(Vec3 centre, double halfWidth, double height) {
        return new AABB(centre.x - halfWidth, centre.y, centre.z - halfWidth, centre.x + halfWidth, centre.y + height, centre.z + halfWidth);
    }

    /** Picks the living crystal nearest to the guardian (within 160 blocks) as the one feeding it. */
    private void updateLinkedCrystal(ServerLevel level) {
        if (linkedCrystal != null && (linkedCrystal.isRemoved() || isDeathSequence())) linkedCrystal = null;
        if (tickCount % 15 != 0 || isDeathSequence()) {
            if (linkedCrystal == null && entityData.get(DATA_CRYSTAL) != -1) entityData.set(DATA_CRYSTAL, -1);
            return;
        }
        GuardianCrystal nearest = null;
        double best = 160D * 160D;
        for (GuardianCrystal crystal : fight != null ? fight.crystals() : level.getEntitiesOfClass(GuardianCrystal.class, getBoundingBox().inflate(48))) {
            double distance = crystal.distanceToSqr(this);
            if (!crystal.isRemoved() && distance < best) {
                best = distance;
                nearest = crystal;
            }
        }
        linkedCrystal = nearest;
        entityData.set(DATA_CRYSTAL, nearest == null ? -1 : nearest.getId());
    }

    private static boolean ignores(Entity entity) {
        return !(entity instanceof LivingEntity) || entity instanceof GuardianWither
                || entity instanceof Player player && (player.isSpectator() || player.isCreative());
    }

    /** Ramming at speed throws things along the flight path; the jaws bite whatever they touch. */
    private void contact(ServerLevel level) {
        Vec3 velocity = getDeltaMovement();
        double speed = Math.min(1D, velocity.length() / FULL_SPEED);
        if (speed > 0.25D) {
            Vec3 shove = velocity.lengthSqr() < 1.0E-6 ? forward() : velocity.normalize();
            for (Entity entity : level.getEntities(this, box(bodyPos, 6, 4).move(0, -1, 0))) {
                if (ignores(entity)) continue;
                double power = 0.8D + 1.6D * speed;
                entity.push(shove.x * power, 0.4D, shove.z * power);
                entity.syncVelocity = true;
                entity.hurtServer(level, GuardianDamage.guardian(this), RAM_BASE + RAM_SPEED * (float) speed);
            }
        }
        for (Entity entity : level.getEntities(this, box(headPos, 1.5, 2).move(0, -0.5, 0))) {
            if (!ignores(entity)) entity.hurtServer(level, GuardianDamage.guardian(this), BITE_DAMAGE);
        }
    }

    /** Smashes non-immune blocks the body passes through (mob griefing); returns true when something held it back. */
    private boolean smash(ServerLevel level) {
        boolean griefing = level.getGameRules().get(GameRules.MOB_GRIEFING);
        boolean blocked = false, broke = false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (AABB area : new AABB[]{box(headPos, 0.75, 1.5), box(neckPos, 1.5, 3), box(bodyPos, 3, 3)}) {
            int x0 = Mth.floor(area.minX), y0 = Mth.floor(area.minY), z0 = Mth.floor(area.minZ);
            int x1 = Mth.floor(area.maxX), y1 = Mth.floor(area.maxY), z1 = Mth.floor(area.maxZ);
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
                pos.set(x, y, z);
                BlockState state = level.getBlockState(pos);
                if (state.isAir() || state.is(Blocks.FIRE)) continue;
                if (griefing && !isGuardianImmune(state)) broke |= level.removeBlock(pos, false);
                else blocked = true;
            }
        }
        if (broke && random.nextInt(3) == 0) level.levelEvent(2008, BlockPos.containing(bodyPos), 0);
        return blocked;
    }

    /** Dragon-immune blocks plus the island's arena treads, infused obsidian and the chaos crystal. */
    public static boolean isGuardianImmune(BlockState state) {
        if (state.is(BlockTags.DRAGON_IMMUNE) || state.is(Blocks.END_STONE_BRICKS) || state.is(Blocks.OBSIDIAN) || state.is(Blocks.END_STONE)) return true;
        var infused = DraconicNext.content().blocks.get("infused_obsidian");
        return (infused != null && state.is(infused.get())) || state.is(GuardianContent.get().chaosCrystal.get());
    }

    /** Ground height under a point if its chunk is loaded, else the arena origin height. */
    public int groundAt(double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        if (!level().hasChunk(bx >> 4, bz >> 4)) return arenaOrFallback().getY();
        return level().getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
    }

    // endregion

    // region damage and death

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        return hurtGuardian(level, source, damage, isWeakSpotHit(source));
    }

    /** A hit whose projectile, or whose attacker's line of sight, reaches the head or neck. */
    private boolean isWeakSpotHit(DamageSource source) {
        Entity direct = source.getDirectEntity();
        if (direct == null) return false;
        AABB weak = box(headPos, 1.75, 2.5).minmax(box(neckPos, 1.5, 2.5)).move(0, -0.75, 0);
        if (direct instanceof LivingEntity attacker) {
            Vec3 eye = attacker.getEyePosition();
            return weak.contains(eye) || weak.clip(eye, eye.add(attacker.getViewVector(1.0F).scale(10.0D))).isPresent();
        }
        return weak.intersects(direct.getBoundingBox().inflate(0.75D));
    }

    public boolean hurtGuardian(ServerLevel level, DamageSource source, float damage, boolean weakSpot) {
        if (isDeathSequence() || source.getEntity() == this || source.getEntity() instanceof GuardianWither) return false;
        if (source.getEntity() instanceof Player player) {
            lastAttacker = player.getUUID();
            lastAttackTime = level.getGameTime();
        }
        float shield = getShieldPower();
        if (isImmune()) {
            strikeSound(level, 0.6F);
            return false;
        }
        ShieldHit hit = controller().absorb(damage, shield, aliveCrystals(), totalCrystals(), weakSpot);
        if (shield > 0) strikeSound(level, hit.accepted() ? 1F : 0.6F);
        phaseManager.current().onDamaged(source, hit);
        switch (hit.outcome()) {
            case DEFLECTED -> {
                return false;
            }
            case SHIELD -> {
                setShieldPower(hit.shield());
                return true;
            }
            case HEALTH -> {
                if (hit.healthDamage() >= getHealth()) {
                    LOGGER.info("Chaos guardian unravelling. Killed by {} / {}", source.getMsgId(), source.getEntity());
                    beginDeathSequence(resolveKiller(source));
                    return true;
                }
                damageCooldownTime = 0;
                super.hurtServer(level, source, hit.healthDamage());
                return true;
            }
        }
        return false;
    }

    private void strikeSound(ServerLevel level, float pitch) {
        if (strikeSoundCooldown > 0) return;
        strikeSoundCooldown = 4;
        GuardianSounds.play(level, getX(), getY(), getZ(), "guardian_shield_strike", 12F, pitch + random.nextFloat() * 0.15F, 96);
    }

    /** A crystal of this fight was destroyed: backlash, fury and possibly a vendetta against the destroyer. */
    public void onCrystalDestroyed(GuardianCrystal crystal, DamageSource source) {
        if (!(level() instanceof ServerLevel) || isDeathSequence()) return;
        setShieldPower(controller().backlash(getShieldPower(), totalCrystals()));
        Player player = source.getEntity() instanceof Player p ? p : null;
        boolean marked = player != null && isAgroTarget(player) && player.distanceTo(this) <= 96;
        if (marked) vendettaTarget = player.getUUID();
        controller().crystalDestroyed(marked);
    }

    private @Nullable Player resolveKiller(@Nullable DamageSource cause) {
        if (cause != null) {
            if (cause.getEntity() instanceof Player player) return player;
            if (cause.getDirectEntity() instanceof Player player) return player;
        }
        return getLastHurtByPlayer();
    }

    public @Nullable UUID killerId() { return killerId; }

    /** Enters the scripted death; also used by commands so the full sequence and kill accounting run. */
    public void beginDeathSequence(@Nullable Player killer) {
        if (level().isClientSide() || isRemoved() || isDeathSequence()) return;
        if (killer != null) {
            killerId = killer.getUUID();
            setLastHurtByPlayer(killer, 100);
        }
        setShieldPower(0F);
        setDeathTicks(0);
        setHealth(1F);
        setBeam(null, null, 0);
        phaseManager.set(GuardianPhase.DYING);
    }

    /** Called by the dying phase at {@link GuardianTimeline#END_TICK}. */
    public void completeDeathSequence(ServerLevel level) {
        if (isRemoved() || getDeathTicks() < GuardianTimeline.END_TICK) return;
        if (fight != null) {
            fight.guardianUpdate(this);
            fight.processGuardianDeath(this);
        }
        allowRemoval = true;
        remove(RemovalReason.KILLED);
    }

    @Override
    public void die(DamageSource source) {
        // Health only reaches zero through external means; run the scripted death instead of vanilla death.
        if (level().isClientSide()) return;
        Player killer = resolveKiller(source);
        if (killer != null) killerId = killer.getUUID();
        // A draconic spear in hand at the killing blow awakens its Lunge IV.
        if (killer != null && source.getEntity() == killer && source.getDirectEntity() == killer) {
            net.solarspire.draconicnext.common.tools.DraconicSpearItem.guardianSlain(killer);
        }
        beginDeathSequence(killer);
        setHealth(1F);
    }

    @Override
    protected void tickDeath() {
        if (!level().isClientSide() && !isDeathSequence()) beginDeathSequence(getLastHurtByPlayer());
        setHealth(1F);
    }

    @Override
    public void kill(ServerLevel level) {
        // /kill starts the full death sequence rather than discarding the boss mid-fight.
        if (isDeathSequence() && getDeathTicks() < GuardianTimeline.END_TICK && !allowRemoval) return;
        if (!isDeathSequence()) {
            beginDeathSequence(null);
            return;
        }
        super.kill(level);
    }

    @Override
    public void knockback(double power, double x, double z, DamageSource source, float damage) {}

    @Override
    public void knockback(double power, double x, double z, DamageSource source, float damage, boolean fromPlayer) {}

    // endregion

    /** Puff of explosion particles where an attack lands. */
    public static void impactEffect(ServerLevel level, Vec3 pos, int count) {
        level.sendParticles(ParticleTypes.EXPLOSION, true, true, pos.x, pos.y, pos.z, count, 1.2, 1.2, 1.2, 0);
    }

    /** Called by the phase manager before the new phase initialises. */
    public void onPhaseChanged(GuardianPhase phase) {
        if (level().isClientSide()) return;
        entityData.set(DATA_PHASE, phase.id());
        if (fight != null) fight.guardianUpdate(this);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        super.onSyncedDataUpdated(accessor);
        if (phaseManager == null || !level().isClientSide()) return;
        if (DATA_PHASE.equals(accessor)) {
            phaseManager.set(GuardianPhase.byId(entityData.get(DATA_PHASE)));
        } else if (DATA_SYNC_COUNT.equals(accessor)) {
            int count = entityData.get(DATA_SYNC_COUNT);
            if (lastSyncCount >= 0 && count != lastSyncCount) {
                int value = entityData.get(DATA_SYNC_VALUE);
                phaseManager.current().handleSync(value >>> 24, value & 0xFFFFFF);
            }
            lastSyncCount = count;
        }
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putString("guardian_phase", phaseManager.currentType().name());
        output.storeNullable("arena_origin", BlockPos.CODEC, arenaOrigin());
        output.putFloat("shield_power", getShieldPower());
        output.putFloat("max_shield", maxShield());
        output.putInt("death_ticks", getDeathTicks());
        output.putInt("devourer_transform", getDevourerTransformTicks());
        output.storeNullable("killer", UUIDUtil.CODEC, killerId);
        GuardianMemory memory = controller != null ? controller.memory() : pendingMemory != null ? pendingMemory : GuardianMemory.FRESH;
        output.putInt("memory_schema", memory.schema());
        output.putInt("milestones", memory.milestones());
        output.putFloat("fury", memory.fury());
        output.putInt("fight_size", memory.fightSize());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        // Restored before the phase: the dying phase reads it to tell a normal death from the Devourer hand-off.
        setDevourerTransformTicks(input.getIntOr("devourer_transform", 0));
        setDeathTicks(Math.max(0, input.getIntOr("death_ticks", 0)));
        setArenaOrigin(input.read("arena_origin", BlockPos.CODEC).orElse(null));
        killerId = input.read("killer", UUIDUtil.CODEC).orElse(null);
        GuardianMemory memory = new GuardianMemory(input.getIntOr("memory_schema", GuardianMemory.SCHEMA), input.getIntOr("milestones", 0),
                input.getFloatOr("fury", 0F), input.getIntOr("fight_size", 1)).sanitized();
        if (controller != null) controller.restore(memory);
        else pendingMemory = memory;
        if (level() instanceof ServerLevel server) {
            fight = GuardianFights.findForGuardian(server, getUUID());
            if (fight != null) setArenaOrigin(fight.origin());
        }
        float max = input.getFloatOr("max_shield", (float) GuardianConfig.current().guardianShield());
        entityData.set(DATA_MAX_SHIELD, Float.isFinite(max) && max >= 0 ? max : (float) GuardianConfig.current().guardianShield());
        float shield = input.getFloatOr("shield_power", 0F);
        entityData.set(DATA_SHIELD, Float.isFinite(shield) ? Math.max(0F, shield) : 0F);
        // After the origin and fight: phases such as DYING anchor to the arena when they initialise. Older saves used
        // other phase names and fall back to circling.
        String phase = input.getStringOr("guardian_phase", input.getStringOr("dragon_phase", "CIRCLE"));
        GuardianPhase restored = GuardianPhase.byName(phase, GuardianPhase.CIRCLE);
        // Attacks don't survive a reload (their targets are gone): resume circling.
        phaseManager.set(restored == GuardianPhase.DYING ? GuardianPhase.DYING : GuardianPhase.CIRCLE);
    }

    @Override public void checkDespawn() {}
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public boolean isPickable() { return true; }
    @Override public boolean isPushable() { return false; }
    @Override public void push(Entity entity) {}
    @Override public boolean canUsePortal(boolean ignorePassenger) { return false; }
    @Override public SoundSource getSoundSource() { return SoundSource.HOSTILE; }
    @Override protected SoundEvent getAmbientSound() { return SoundEvents.ENDER_DRAGON_AMBIENT; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.ENDER_DRAGON_HURT; }
    @Override protected float getSoundVolume() { return 5.0F; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 1024 * 1024; }

    /** Only beneficial effects apply (lets operators heal it for testing). */
    @Override
    public boolean addEffect(MobEffectInstance effect, @Nullable Entity source) {
        return effect.getEffect().value().isBeneficial() && super.addEffect(effect, source);
    }

    @Override
    public void remove(RemovalReason reason) {
        // Never removed mid death-sequence by incidental kills; unloading and dimension changes are unaffected.
        if (reason == RemovalReason.KILLED && !allowRemoval && isDeathSequence() && getDeathTicks() < GuardianTimeline.END_TICK) return;
        super.remove(reason);
    }
}
