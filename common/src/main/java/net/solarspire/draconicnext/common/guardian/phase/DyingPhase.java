package net.solarspire.draconicnext.common.guardian.phase;

import net.solarspire.draconicnext.api.guardian.GuardianPhase;
import net.solarspire.draconicnext.api.guardian.ShieldHit;
import net.solarspire.draconicnext.common.guardian.ChaosCrystalRise;
import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.solarspire.draconicnext.common.guardian.GuardianFightManager;
import net.solarspire.draconicnext.common.guardian.GuardianSounds;
import net.solarspire.draconicnext.common.guardian.GuardianWither;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import static net.solarspire.draconicnext.api.guardian.GuardianTimeline.*;

/**
 * The scripted death (docs/next/guardian.md section 1.8), following the original mod's death: a failing spiral in
 * toward the Chaos Crystal, the crystal's death beam reeling the guardian into a tight orbit while it tears a crater out
 * of the island, suspension on the death point, disintegration, the collapse into the core and the shockwave. The
 * server drives the movement, the crater, the Devourer crystal rise, the sound cues, the shockwave knockback and the
 * experience; clients add the particles here while the renderer draws the body coming apart.
 */
public class DyingPhase extends GuardianPhaseInstance {
    /** Radius the spiral settles onto before the death beam takes hold. */
    private static final double SPIRAL_RADIUS = 28D;
    /** Radius of the tight orbit the death beam reels the guardian into. */
    private static final double REACTION_RADIUS = 7D;
    /** The spiral ends this far above the death point. */
    private static final double SPIRAL_LIFT = 5D;
    /** Turns (in radians) covered by the spiral and by the reaction orbit. */
    private static final double SPIRAL_SWEEP = Math.PI * 1.6D, REACTION_SWEEP = Math.PI * 1.4D;
    /** Ticks over which the guardian's own momentum hands over to the script. */
    private static final float MOMENTUM_HANDOVER = 20F;

    private boolean devourerDeath;
    private @Nullable Vec3 anchor;
    private Vec3 startPosition = Vec3.ZERO;
    private Vec3 startMotion = Vec3.ZERO;
    private double startRadius;
    private double startAngle;

    public DyingPhase(DraconicGuardian guardian) { super(guardian); }

    @Override public GuardianPhase type() { return GuardianPhase.DYING; }

    @Override
    public void init() {
        guardian.setHealth(1F);
        anchor = null;
        if (guardian.level().isClientSide()) {
            devourerDeath = guardian.isDevourerDeath();
            return;
        }
        GuardianFightManager fight = guardian.fight();
        devourerDeath = guardian.isDevourerDeath() || (fight != null && fight.willSummonDevourer());
        // A save taken mid-rise keeps its transform tick count.
        if (!devourerDeath) guardian.setDevourerTransformTicks(0);
        else if (guardian.getDevourerTransformTicks() == 0) guardian.setDevourerTransformTicks(-1);
        if (guardian.getShieldPower() > 0) guardian.setShieldPower(0F);
        for (GuardianWither wither : guardian.level().getEntitiesOfClass(GuardianWither.class, guardian.getBoundingBox().inflate(512D))) wither.discard();
        initializePath();
    }

    /** Fixes the death point over the crystal and remembers where and how fast the guardian was going when it died. */
    private void initializePath() {
        BlockPos origin = guardian.arenaOrFallback();
        anchor = new Vec3(origin.getX() + 0.5D, origin.getY() + (devourerDeath ? DEVOURER_ANCHOR_HEIGHT : DEATH_ANCHOR_HEIGHT), origin.getZ() + 0.5D);
        startPosition = guardian.position();
        startMotion = guardian.getDeltaMovement();
        double dx = startPosition.x - anchor.x, dz = startPosition.z - anchor.z;
        startRadius = Math.max(Math.sqrt(dx * dx + dz * dz), 18D);
        startAngle = Math.atan2(dz, dx);
    }

    // region server

    @Override
    public void serverTick(ServerLevel level) {
        int ticks = guardian.getDeathTicks() + 1;
        guardian.setDeathTicks(ticks);
        guardian.setHealth(1F);
        if (anchor == null) initializePath();
        if (ticks < BUILDUP_END) followScript(ticks);
        else settle();
        if (crateringAt(ticks)) crater(level, ticks);
        if (devourerDeath) driveCrystalRise(level, ticks);
        cues(level, ticks);
        if (ticks >= END_TICK) {
            int experience = experienceAt(ticks);
            if (experience > 0 && level.getGameRules().get(GameRules.MOB_DROPS)) ExperienceOrb.award(level, guardian.position(), experience);
            guardian.completeDeathSequence(level);
        }
    }

    /** Where the script wants the guardian on this tick. */
    private Vec3 scriptedPoint(int ticks) {
        double settled = Math.min(startRadius, SPIRAL_RADIUS);
        switch (stageAt(ticks)) {
            case SPIRAL -> {
                // Spiralling in on failing wings: the radius closes, the height drifts to just above the death point and
                // every so often a wing gives out and the body drops.
                float p = smooth(progress(ticks, 0, SPIRAL_END));
                double radius = Mth.lerp(p, startRadius, settled);
                double angle = startAngle + p * SPIRAL_SWEEP;
                double stall = Math.max(0D, Math.sin(p * Math.PI * 4D) - 0.72D) * -10D;
                double y = Mth.lerp(p, startPosition.y, anchor.y + SPIRAL_LIFT) + Math.sin(angle * 1.1D) * 3D + stall;
                return new Vec3(anchor.x + Math.cos(angle) * radius, y, anchor.z + Math.sin(angle) * radius);
            }
            case REACTION -> {
                // The death beam takes hold and winds it into a tight orbit round the death point.
                float p = smooth(progress(ticks, SPIRAL_END, REACTION_END));
                double radius = Mth.lerp(p, settled, REACTION_RADIUS);
                double angle = startAngle + SPIRAL_SWEEP + p * REACTION_SWEEP;
                double y = anchor.y + SPIRAL_LIFT * (1D - p) + Math.sin(angle * 1.3D) * (1D - p) * 2D;
                return new Vec3(anchor.x + Math.cos(angle) * radius, y, anchor.z + Math.sin(angle) * radius);
            }
            default -> {
                // Dragged onto the death point and held there.
                float p = smooth(progress(ticks, REACTION_END, SUSPENSION_END));
                Vec3 pos = guardian.position();
                return pos.add(anchor.subtract(pos).scale(p));
            }
        }
    }

    private void followScript(int ticks) {
        Vec3 pull = scriptedPoint(ticks).subtract(guardian.position()).scale(ticks < SPIRAL_END ? 0.16D : 0.24D);
        // The guardian's own momentum fades out over the first second so the death does not snap its flight.
        float handover = smooth(Math.clamp(ticks / MOMENTUM_HANDOVER, 0F, 1F));
        Vec3 motion = startMotion.scale(1F - handover).add(guardian.getDeltaMovement().scale(0.35D * handover)).add(pull.scale(0.65D * handover));
        guardian.setDeltaMovement(motion);
        guardian.move(MoverType.SELF, motion);
        if (motion.horizontalDistanceSqr() > 0.002D) {
            float yaw = DraconicGuardian.yawToward(motion.x, motion.z);
            guardian.setYRot(guardian.getYRot() + Mth.wrapDegrees(yaw - guardian.getYRot()) * 0.28F);
        }
        guardian.setXRot(Math.clamp((float) (-motion.y * 18D), -45F, 45F));
        guardian.yBodyRot = guardian.getYRot();
    }

    /** From the buildup on the remains only bleed off what motion they have left. */
    private void settle() {
        Vec3 motion = guardian.getDeltaMovement().scale(0.35D);
        guardian.setDeltaMovement(motion);
        if (motion.lengthSqr() > 1.0E-4D) guardian.move(MoverType.SELF, motion);
    }

    private void cues(ServerLevel level, int ticks) {
        double x = guardian.getX(), y = guardian.getY(), z = guardian.getZ();
        switch (ticks) {
            case SPIRAL_END -> GuardianSounds.play(level, x, y, z, "guardian_crystal_unstable", 8F, 0.55F, 256D);
            case SUSPENSION_END -> GuardianSounds.play(level, x, y, z, "guardian_electric_buzz", 10F, 0.45F, 256D);
            case DISINTEGRATION_END -> level.playSound(null, x, y, z, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 18F, 0.42F);
            case BUILDUP_END -> GuardianSounds.play(level, x, y, z, "guardian_discharge", 14F, 0.35F, 256D);
            case SHOCKWAVE_TICK -> {
                shockwave(level);
                GuardianSounds.play(level, x, y, z, "guardian_explosion", 24F, 0.7F, 512D);
            }
            default -> {}
        }
    }

    /** Knocks everything near the core outward and up, harder the closer it is. Knockback only. */
    private void shockwave(ServerLevel level) {
        Vec3 core = guardian.position().add(0, CORE_HEIGHT, 0);
        for (Entity entity : level.getEntities(guardian, guardian.getBoundingBox().inflate(SHOCKWAVE_RADIUS))) {
            if (entity instanceof DraconicGuardian || entity instanceof GuardianWither) continue;
            Vec3 offset = entity.position().subtract(core);
            double distance = Math.max(offset.length(), 1D);
            if (distance > SHOCKWAVE_RADIUS) continue;
            double strength = (1D - distance / SHOCKWAVE_RADIUS) * 3.5D;
            Vec3 push = offset.scale(1D / distance);
            entity.push(push.x * strength, 0.25D + strength * 0.22D, push.z * strength);
            entity.syncVelocity = true;
        }
    }

    /**
     * While it reels the guardian in, the crystal tears the top off its own island: a bowl growing outward from the
     * crystal, deepest at the centre so the island's rim survives, with blasts going off round the growing edge.
     */
    private void crater(ServerLevel level, int ticks) {
        BlockPos origin = guardian.arenaOrigin();
        if (origin == null || !level.getGameRules().get(GameRules.MOB_GRIEFING)) return;
        double from = craterReach(ticks - 1), to = craterReach(ticks);
        if (to <= from) return;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int reach = (int) Math.ceil(to);
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                double distance = Math.sqrt(dx * dx + dz * dz);
                if (distance < from || distance > to) continue;
                for (int y = origin.getY() - craterDepth(distance); y <= origin.getY() + CRATER_HEIGHT; y++) {
                    pos.set(origin.getX() + dx, y, origin.getZ() + dz);
                    if (pos.equals(origin)) continue;
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir() || state.getDestroySpeed(level, pos) < 0) continue;
                    if (random.nextInt(40) == 0) level.levelEvent(2001, pos, Block.getId(state));
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        if (ticks % CRATER_BLAST_INTERVAL == 0) {
            double bx = origin.getX() + 0.5D + (random.nextDouble() - 0.5D) * to * 2D, bz = origin.getZ() + 0.5D + (random.nextDouble() - 0.5D) * to * 2D;
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, true, true, bx, origin.getY() + 2D, bz, 2, 1D, 1D, 1D, 0D);
            GuardianSounds.play(level, origin.getX() + 0.5D, origin.getY() + 0.5D, origin.getZ() + 0.5D, "guardian_boom", 12F, 0.5F, 256D);
        }
    }

    /** Devourer ending: the crystal tears out of its socket and climbs; the server bores the shaft it climbs through. */
    private void driveCrystalRise(ServerLevel level, int ticks) {
        int transform = devourerTransformAt(ticks);
        if (transform <= 0) return;
        int previous = Math.max(0, guardian.getDevourerTransformTicks());
        guardian.setDevourerTransformTicks(transform);
        for (int tick = previous + 1; tick <= transform; tick++) bore(level, tick);
    }

    /** Clears the slice of island the crystal climbed through on this transform tick. */
    private void bore(ServerLevel level, int transformTicks) {
        BlockPos origin = guardian.arenaOrigin();
        if (origin == null || !level.getGameRules().get(GameRules.MOB_GRIEFING)) return;
        float duration = DEVOURER_TRANSFORM_DURATION;
        double before = ChaosCrystalRise.riseAt(Math.min((transformTicks - 1) / duration, 1F));
        double now = ChaosCrystalRise.riseAt(Math.min(transformTicks / duration, 1F));
        if (now <= before) return;
        int from = (int) Math.floor(origin.getY() + Math.max(before, 0D));
        int to = (int) Math.ceil(origin.getY() + now) + 2;
        int r = ChaosCrystalRise.BORE_RADIUS;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = from; y <= to; y++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dz * dz > r * r) continue;
                    pos.set(origin.getX() + dx, y, origin.getZ() + dz);
                    // The crystal block itself goes when the crystal shatters at the end.
                    if (pos.equals(origin)) continue;
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir() || state.getDestroySpeed(level, pos) < 0) continue;
                    if (random.nextInt(6) == 0) level.levelEvent(2001, pos, Block.getId(state));
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        }
    }

    // endregion

    // region client

    @Override
    public void clientTick() {
        int ticks = guardian.getDeathTicks();
        if (ticks <= 0) return;
        boolean devourer = guardian.isDevourerDeath();
        if (anchor == null || devourer != devourerDeath) {
            // The transform flag may arrive after the phase change; re-anchor when it does.
            devourerDeath = devourer;
            initializePath();
        }
        Vec3 core = guardian.position().add(0, CORE_HEIGHT, 0);
        switch (stageAt(ticks)) {
            case SPIRAL -> ventTrail(core, ticks);
            case REACTION, SUSPENSION -> {
                ventTrail(core, ticks);
                deathArcs(core, ticks);
            }
            case DISINTEGRATION, BUILDUP -> {
                deathArcs(core, ticks);
                energyStreams(core, ticks);
                if (ticks % 2 == 0) deathArcs(core, SUSPENSION_END);
            }
            case COLLAPSE -> collapseInrush(core, ticks);
            case AFTERMATH -> {
                if (ticks == SHOCKWAVE_TICK) shockwaveBurst(core);
            }
        }
    }

    private void particle(ParticleOptions type, Vec3 pos, double mx, double my, double mz) {
        guardian.level().addParticle(type, true, true, pos.x, pos.y, pos.z, mx, my, mz);
    }

    /** Damaged flight: a ribbon of embers streaming off the body, thickening as it degrades, and smoke coughed from the wings. */
    private void ventTrail(Vec3 core, int ticks) {
        float severity = progress(ticks, 0, SUSPENSION_END);
        Vec3 back = guardian.getDeltaMovement().scale(-1D);
        back = back.length() < 0.01D ? new Vec3(0D, -1D, 0D) : back.normalize();
        int embers = 2 + (int) (severity * 4F);
        double spread = 1.2D + severity * 2.5D;
        for (int i = 0; i < embers; i++) {
            Vec3 at = core.add(back.scale(6D * i / embers)).add((random.nextDouble() - 0.5D) * spread, (random.nextDouble() - 0.5D) * spread * 0.6D,
                    (random.nextDouble() - 0.5D) * spread);
            particle(ParticleTypes.FLAME, at, back.x * 0.09D, back.y * 0.09D - 0.02D, back.z * 0.09D);
        }
        // A wing failing: a short burst of smoke rather than a constant haze.
        if (random.nextFloat() < 0.12F + severity * 0.25F) {
            double side = random.nextBoolean() ? 7D : -7D;
            double yaw = Math.toRadians(guardian.yBodyRot);
            Vec3 wing = core.add(Math.cos(yaw) * side, -0.5D, Math.sin(yaw) * side);
            for (int i = 0; i < 6; i++) {
                particle(ParticleTypes.LARGE_SMOKE, wing, (random.nextDouble() - 0.5D) * 0.12D, -0.08D - random.nextDouble() * 0.1D,
                        (random.nextDouble() - 0.5D) * 0.12D);
            }
        }
    }

    /** Two wavering strands of light linking the death point to the core, stronger as the beam takes hold. */
    private void deathArcs(Vec3 core, int ticks) {
        if (anchor == null) return;
        Vec3 line = core.subtract(anchor);
        double length = line.length();
        if (length < 0.1D) return;
        Vec3 dir = line.scale(1D / length);
        Vec3 side = dir.cross(Math.abs(dir.y) > 0.9D ? new Vec3(1D, 0D, 0D) : new Vec3(0D, 1D, 0D)).normalize();
        double amplitude = 0.6D + progress(ticks, SPIRAL_END, SUSPENSION_END) * 0.9D;
        int steps = (int) Math.min(length, 40D);
        if (steps <= 0) return;
        for (int strand = 0; strand < 2; strand++) {
            double phase = ticks * 0.35D + strand * Math.PI;
            for (int i = 0; i <= steps; i++) {
                double along = i / (double) steps;
                Vec3 at = anchor.add(line.scale(along)).add(side.scale(Math.sin(along * 12D + phase) * amplitude));
                particle(ParticleTypes.END_ROD, at, dir.x * 0.05D, dir.y * 0.05D, dir.z * 0.05D);
            }
        }
    }

    /** Disintegration: energy leaving the body in tight streams that curl back into the core. */
    private void energyStreams(Vec3 core, int ticks) {
        float p = progress(ticks, SUSPENSION_END, BUILDUP_END);
        int streams = 3 + (int) (p * 5F);
        double radius = 9D * (1D - p * 0.55D);
        for (int s = 0; s < streams; s++) {
            double angle = ticks * 0.22D + s * Math.PI * 2D / streams;
            for (int i = 0; i < 4; i++) {
                double t = i / 4D;
                double spin = angle + t * 1.6D, r = radius * (1D - t * 0.4D);
                Vec3 at = core.add(Math.cos(spin) * r, -1.5D + t * 5D, Math.sin(spin) * r);
                Vec3 pull = core.subtract(at).scale(0.06D + p * 0.09D);
                particle(ParticleTypes.END_ROD, at, pull.x, pull.y, pull.z);
            }
        }
    }

    /** The collapse: everything nearby snapping inward to a single point. */
    private void collapseInrush(Vec3 core, int ticks) {
        float p = progress(ticks, BUILDUP_END, SHOCKWAVE_TICK);
        double radius = 14D * (1D - p * 0.6D);
        for (int i = 0; i < 12; i++) {
            double theta = random.nextDouble() * Math.PI * 2D;
            double phi = Math.acos(1D - 2D * random.nextDouble());
            Vec3 at = core.add(Math.sin(phi) * Math.cos(theta) * radius, Math.cos(phi) * radius * 0.6D, Math.sin(phi) * Math.sin(theta) * radius);
            Vec3 pull = core.subtract(at).scale(0.22D + p * 0.3D);
            particle(ParticleTypes.END_ROD, at, pull.x, pull.y, pull.z);
        }
    }

    /** The little explosion at the heart of the shockwave plus a scatter of embers; the wave itself is drawn by the renderer. */
    private void shockwaveBurst(Vec3 core) {
        particle(ParticleTypes.EXPLOSION_EMITTER, core, 0, 0, 0);
        for (int i = 0; i < 40; i++) {
            double theta = random.nextDouble() * Math.PI * 2D;
            double speed = 0.8D + random.nextDouble() * 0.6D;
            particle(ParticleTypes.FLAME, core, Math.cos(theta) * speed, (random.nextDouble() - 0.4D) * 0.3D, Math.sin(theta) * speed);
        }
    }

    // endregion

    @Override public boolean invulnerable() { return true; }
    @Override public void onDamaged(DamageSource source, ShieldHit hit) {}
    @Override public @Nullable Vec3 targetLocation() { return null; }
}
