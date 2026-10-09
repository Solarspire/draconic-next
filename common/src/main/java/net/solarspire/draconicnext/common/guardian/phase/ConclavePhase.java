package net.solarspire.draconicnext.common.guardian.phase;

import net.solarspire.draconicnext.api.guardian.GuardianPhase;
import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.solarspire.draconicnext.common.guardian.GuardianContent;
import net.solarspire.draconicnext.common.guardian.GuardianProjectile;
import net.solarspire.draconicnext.common.guardian.GuardianSounds;
import net.solarspire.draconicnext.common.guardian.GuardianWither;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

/**
 * Conclave: summons a pack of guardian withers around the arena, waits until most of them are down, then spirals a
 * two-armed bolt maelstrom out over the arena and finishes with a bolt rain.
 */
public class ConclavePhase extends ChargeUpPhase {
    private enum Stage { SUMMON, WAIT, MAELSTROM, RAIN }

    private static final int CHARGE = 80;
    private static final int WAIT_LIMIT = 1500;
    private static final int MAELSTROM_TICKS = 160;
    private static final int RAIN_TICKS = 100;
    private static final double WITHER_RANGE = 200D;
    private static final int MAX_WITHERS = 12;

    private final List<GuardianWither> summoned = new ArrayList<>();
    private Stage stage = Stage.SUMMON;
    private int toSummon;
    private int summonedCount;
    private int nextSpawn;
    private int stageTicks;
    private float spiral;

    public ConclavePhase(DraconicGuardian guardian) {
        super(guardian, CHARGE);
        trapPlayers = denyFlight = true;
    }

    @Override public GuardianPhase type() { return GuardianPhase.CONCLAVE; }

    @Override
    public void init() {
        super.init();
        summoned.clear();
        stage = Stage.SUMMON;
        summonedCount = stageTicks = nextSpawn = 0;
        spiral = random.nextFloat() * 360F;
        toSummon = 0;
        if (!guardian.level().isClientSide() && guardian.level() instanceof ServerLevel level) {
            int existing = existingWithers(level).size();
            toSummon = Math.max(0, Math.min(MAX_WITHERS - existing, DraconicGuardian.rules().conclaveWithers(guardian.controller().fightSize())));
        }
    }

    private List<GuardianWither> existingWithers(ServerLevel level) {
        return level.getEntitiesOfClass(GuardianWither.class, guardian.getBoundingBox().inflate(WITHER_RANGE), GuardianWither::isAlive);
    }

    @Override
    public void serverTick(ServerLevel level) {
        super.serverTick(level);
        if (!isCharged()) return;
        stageTicks++;
        summoned.removeIf(wither -> !wither.isAlive());
        switch (stage) {
            case SUMMON -> {
                if (summonedCount >= toSummon) {
                    next(Stage.WAIT);
                } else if (--nextSpawn <= 0) {
                    summon(level);
                    nextSpawn = 6 + random.nextInt(5);
                }
            }
            case WAIT -> {
                huntPlayers(level);
                if (summoned.size() <= toSummon / 3 || stageTicks >= WAIT_LIMIT) next(Stage.MAELSTROM);
                else guardian.setYRot(guardian.getYRot() + 1.5F);
            }
            case MAELSTROM -> {
                huntPlayers(level);
                if (stageTicks % 2 == 0) maelstrom(level);
                if (stageTicks >= MAELSTROM_TICKS) next(Stage.RAIN);
            }
            case RAIN -> {
                if (stageTicks % 3 == 0) rain(level);
                if (stageTicks >= RAIN_TICKS) finish(true);
            }
        }
    }

    private void next(Stage stage) {
        this.stage = stage;
        stageTicks = 0;
    }

    private void summon(ServerLevel level) {
        summonedCount++;
        GuardianWither wither = GuardianContent.get().wither.get().create(level, EntitySpawnReason.MOB_SUMMONED);
        if (wither == null) return;
        BlockPos origin = guardian.arenaOrFallback();
        double angle = random.nextDouble() * Math.PI * 2D, radius = 30D + random.nextDouble() * 20D;
        double x = origin.getX() + 0.5 + Math.cos(angle) * radius, z = origin.getZ() + 0.5 + Math.sin(angle) * radius;
        double y = Math.max(origin.getY() + 12D + random.nextDouble() * 8D, guardian.groundAt(x, z) + 3D);
        wither.snapTo(x, y, z, random.nextFloat() * 360F, 0);
        wither.setCustomName(Component.translatable("entity.draconicnext.guardian_wither"));
        wither.setInvulnerableTicks(40);
        level.addFreshEntity(wither);
        wither.suppressBlockBreaking();
        summoned.add(wither);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, true, true, x, y + 1.5, z, 40, 0.6, 1.2, 0.6, 0.15);
        GuardianSounds.play(level, x, y, z, SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 3F, 1.2F, 160);
    }

    private void huntPlayers(ServerLevel level) {
        if (stageTicks % 20 != 0) return;
        for (GuardianWither wither : summoned) {
            Player close = level.getNearestPlayer(wither.getX(), wither.getY(), wither.getZ(), WITHER_RANGE, false);
            if (close != null && !close.isCreative() && !close.isSpectator()) wither.setTarget(close);
        }
    }

    /** Two arms 180 degrees apart sweep round, landing bolts further out every pass. */
    private void maelstrom(ServerLevel level) {
        BlockPos origin = guardian.arenaOrFallback();
        spiral += 7F;
        int arm = (stageTicks / 2) % 2;
        double angle = Math.toRadians(spiral + arm * 180F);
        double radius = 10D + (stageTicks * 0.45D) % 60D;
        Vec3 aim = new Vec3(origin.getX() + 0.5 + Math.cos(angle) * radius, origin.getY() + 1D, origin.getZ() + 0.5 + Math.sin(angle) * radius);
        guardian.turnToward(aim, 20F);
        Vec3 mouth = guardian.mouth();
        GuardianProjectile.fire(level, guardian, mouth, aim.subtract(mouth), aim, DraconicGuardian.BOLT_RADIUS, DraconicGuardian.BOLT_POWER);
        if (stageTicks % 8 == 0) {
            GuardianSounds.play(level, guardian.getX(), guardian.getY(), guardian.getZ(), SoundEvents.ENDER_DRAGON_SHOOT, SoundSource.HOSTILE, 6F,
                    0.7F + random.nextFloat() * 0.2F, 160);
        }
    }

    private void rain(ServerLevel level) {
        BlockPos origin = guardian.arenaOrFallback();
        Vec3 mouth = guardian.mouth();
        for (int i = 0; i < 2; i++) {
            double angle = random.nextDouble() * Math.PI * 2D, radius = Math.sqrt(random.nextDouble()) * 80D;
            Vec3 aim = new Vec3(origin.getX() + 0.5 + Math.cos(angle) * radius, origin.getY() + 1D, origin.getZ() + 0.5 + Math.sin(angle) * radius);
            GuardianProjectile.fire(level, guardian, mouth, aim.subtract(mouth), aim, DraconicGuardian.BOLT_RADIUS, DraconicGuardian.BOLT_POWER);
        }
        guardian.setYRot(guardian.getYRot() + 4F);
    }
}
