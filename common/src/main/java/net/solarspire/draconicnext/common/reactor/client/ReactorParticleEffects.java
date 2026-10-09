package net.solarspire.draconicnext.common.reactor.client;

import net.solarspire.draconicnext.api.reactor.ReactorPhase;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions.Plasma;
import net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity;
import net.solarspire.draconicnext.common.reactor.ReactorPlasma;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Client shader particles of a reactor going critical ({@code docs/next/visuals.md} section 10), driven by the synced
 * reactor state instead of server particle packets: during the fuse the core vents smoke and sheds embers from its whole
 * surface, more as the countdown runs out; in the stellar collapse (the last twenty seconds, {@link ReactorCollapse})
 * the venting dies down and streams of embers and sparks fall inward instead, swirling in mostly along the stabilizer plane;
 * the detonation throws one burst of smoke and embers. Shown up to 160 blocks away; the particle setting thins them out (decreased: half, minimal: none).
 */
final class ReactorParticleEffects {
    private static final double RANGE = 160;
    /** Countdown (ticks) over which the fuse effects build up. */
    private static final int BUILD_UP = 1500;

    private ReactorParticleEffects() {}

    static void tick(ReactorCoreBlockEntity core) {
        if (!(core.getLevel() instanceof ClientLevel level) || core.detonationAge() >= 0) return;
        if (core.controller().snapshot().phase() != ReactorPhase.BEYOND_HOPE) return;
        float density = density(core);
        if (density <= 0) return;
        RandomSource random = level.getRandom();
        Vec3 centre = Vec3.atCenterOf(core.getBlockPos());
        double radius = Math.max(0.5, core.controller().coreDiameter() / 2);
        int countdown = core.explosionCountdown();
        float urgency = countdown < 0 ? 0 : 1F - Math.min(1F, countdown / (float) BUILD_UP);
        float collapse = ReactorCollapse.progress(core, 0);
        if (collapse > 0) infall(level, core, centre, radius, collapse, density, random);
        // The collapse chokes the venting: it dies down as the streams fall in.
        float vent = density * (1 - 0.85F * collapse);
        int tick = core.clientTicks;
        if (tick % 2 == 0) {
            int puffs = count(random, (1 + urgency * 2.5F + random.nextFloat()) * vent);
            for (int i = 0; i < puffs; i++) {
                Vec3 out = direction(random);
                emit(level, CustomParticleOptions.plasma(Plasma.SMOKE, 1, 0.9F, (float) (0.8 + radius * 0.25 + urgency * 0.6)), centre, out,
                        radius * 1.02, out.scale(0.03 + 0.04 * random.nextDouble()).add(0, 0.02, 0));
            }
        }
        int embers = count(random, (1 + urgency * 2 + random.nextFloat()) * vent);
        for (int i = 0; i < embers; i++) {
            Vec3 out = direction(random);
            emit(level, CustomParticleOptions.plasma(Plasma.EMBER, 0.75F + 0.25F * random.nextFloat(), 0, 0.8F + 0.5F * random.nextFloat()), centre,
                    out, radius * 1.05, out.scale(0.05 + 0.1 * random.nextDouble()).add(0, 0.03, 0));
        }
    }

    /**
     * Collapse streams: embers and sparks appear 3 to 5.5 contracted radii out and fall in, seven in ten along the
     * stabilizer plane with a common swirl (they feed the accretion ring), the rest from anywhere. Their colour climbs with
     * the collapse from the critical core's orange-red to blue-white.
     */
    private static void infall(ClientLevel level, ReactorCoreBlockEntity core, Vec3 centre, double radius, float collapse, float density, RandomSource random) {
        double coreRadius = radius * ReactorCollapse.contraction(collapse, core.clientTicks, 0);
        Direction.Axis axis = core.stabilizerAxis();
        Vec3 normal = new Vec3(axis == Direction.Axis.X ? 1 : 0, axis == Direction.Axis.Y ? 1 : 0, axis == Direction.Axis.Z ? 1 : 0);
        float heat = 0.85F - 0.75F * collapse;
        for (int i = count(random, (1.5F + 4.5F * collapse) * density); i > 0; i--) {
            boolean plane = random.nextFloat() < 0.7F;
            Vec3 out = direction(random);
            if (plane) {
                out = out.subtract(normal.scale(out.dot(normal) * 0.88));
                out = out.lengthSqr() < 1.0E-6 ? direction(random) : out.normalize();
            }
            double distance = coreRadius * (3 + 2.5 * random.nextDouble());
            Vec3 swirl = normal.cross(out);
            swirl = swirl.lengthSqr() < 1.0E-6 ? Vec3.ZERO : swirl.normalize().scale((plane ? 0.07 : 0.02) + 0.05 * random.nextDouble());
            Vec3 velocity = swirl.add(out.scale(-0.04 - 0.04 * random.nextDouble()));
            int type = random.nextFloat() < 0.35F ? Plasma.SPARK : Plasma.EMBER;
            var options = CustomParticleOptions.plasmaInfall(type, heat, 0, 0.6F + 0.5F * random.nextFloat(), 70, centre);
            emit(level, options, centre, out, distance, velocity);
        }
    }

    /** The detonation flash moment: one outward burst of smoke and embers sized to the core. */
    static void detonation(ReactorCoreBlockEntity core) {
        if (!(core.getLevel() instanceof ClientLevel level)) return;
        float density = density(core);
        if (density <= 0) return;
        RandomSource random = level.getRandom();
        Vec3 centre = Vec3.atCenterOf(core.getBlockPos());
        double radius = Math.max(0.5, core.controller().coreDiameter() / 2);
        float heat = ReactorPlasma.heat(core.controller().snapshot());
        for (int i = count(random, 40 * density); i > 0; i--) {
            Vec3 out = direction(random);
            emit(level, CustomParticleOptions.plasma(Plasma.SMOKE, heat, 1, (float) (1.5 + radius * 0.5)), centre, out, radius,
                    out.scale(0.15 + 0.35 * random.nextDouble()));
        }
        for (int i = count(random, 90 * density); i > 0; i--) {
            Vec3 out = direction(random);
            emit(level, CustomParticleOptions.plasma(Plasma.EMBER, heat, 0, 1 + random.nextFloat()), centre, out, radius,
                    out.scale(0.3 + 0.6 * random.nextDouble()));
        }
    }

    /** 1 normally, 0.5 with decreased particles, 0 with minimal particles or out of range. */
    private static float density(ReactorCoreBlockEntity core) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.gameRenderer.mainCamera().position().distanceToSqr(Vec3.atCenterOf(core.getBlockPos())) > RANGE * RANGE) return 0;
        ParticleStatus status = minecraft.options.particles().get();
        return status == ParticleStatus.ALL ? 1 : status == ParticleStatus.DECREASED ? 0.5F : 0;
    }

    /** Rounds a fractional count randomly, so fractional rates keep their average. */
    private static int count(RandomSource random, float amount) {
        int whole = (int) amount;
        return whole + (random.nextFloat() < amount - whole ? 1 : 0);
    }

    private static Vec3 direction(RandomSource random) {
        Vec3 d = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian());
        return d.lengthSqr() < 1.0E-6 ? new Vec3(0, 1, 0) : d.normalize();
    }

    /** Spawns past the vanilla 32 block particle limiter (the range check above stands in for it). */
    private static void emit(ClientLevel level, CustomParticleOptions options, Vec3 centre, Vec3 out, double distance, Vec3 velocity) {
        Vec3 at = centre.add(out.scale(distance));
        level.addParticle(options, true, false, at.x, at.y, at.z, velocity.x, velocity.y, velocity.z);
    }
}
