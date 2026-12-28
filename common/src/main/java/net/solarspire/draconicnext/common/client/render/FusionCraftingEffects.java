package net.solarspire.draconicnext.common.client.render;

import net.solarspire.draconicnext.api.fusion.FusionController.Phase;
import net.solarspire.draconicnext.api.fusion.FusionPlan;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.FusionBlock;
import net.solarspire.draconicnext.common.block.FusionCoreBlockEntity;
import net.solarspire.draconicnext.common.block.FusionInjectorBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client animation of one fusion core (docs/next/fusion.md section 11), modelled on the classic Draconic Evolution
 * sequence and driven only by the synced craft state (phase and progress of the core, participants and plan from its
 * update tag, each injector's charge step). Ticked by the core's client ticker, drawn by {@link FusionCoreRenderer}
 * with the geometry of {@link FusionCrystals}.
 * <ol>
 * <li><b>Charging</b>: over each injector a glowing cyan crystal ball fades and swells in around the ingredient as that
 * injector charges (the ingredient vanishes into it once nearly full); jagged cyan lightning jumps to the core now and
 * then, more often as it fills, each arc with a crackle.</li>
 * <li><b>Release</b> (fusing 0-{@value #FORM_END}): the full balls flash with a low chime and hold.</li>
 * <li><b>Drift</b> (to {@link FusionCoreBlockEntity#LIFT_END}): the balls float in, each at its own pace, to a ring around
 * the core; a louder chime when the ring closes, and the rotation hum starts.</li>
 * <li><b>Orbit</b> (to {@link FusionCoreBlockEntity#CONVERGE_START}): the ring turns faster and faster on a gently
 * wobbling plane, small arcs snap from the balls to the core (and now and then to the next ball), sparks drift off
 * them; the hum's pitch climbs with the spin.</li>
 * <li><b>Closing</b> (to the end): still accelerating, the ring tightens onto the core and the balls darken to navy, then
 * smoulder red; from {@value #COLLAPSE_START} a seething dark-red star grows in the core with cyan lightning spikes and
 * the balls sink into it.</li>
 * <li><b>Complete</b>: the star bursts and fades with a ring of lightning spikes and a spray of sparks, the completion
 * chime; the result appears in the core. <b>Abort</b>: red sparks, an electric buzz.</li>
 * </ol>
 * The balls, arcs and burst always draw (with or without shaders); the renderer-owned sparks follow the particle
 * setting (all, half, a quarter) and only spawn within 64 blocks.
 */
public final class FusionCraftingEffects {
    /** Tier tints (basic cyan-blue, wyvern violet, draconic orange, chaotic crimson); they only tinge the balls. */
    static final int[] TIER_RGB = {0x3FB2FF, 0xA548FF, 0xFF8C1F, 0xFF2440};
    /** Crystal glass and lightning glow colours. */
    static final int CYAN = 0x28D2F0, ARC_GLOW = 0x3CCBFF;
    static final float FORM_END = .06F, DRIFT_END = FusionCoreBlockEntity.LIFT_END, CLOSE_START = FusionCoreBlockEntity.CONVERGE_START,
            COLLAPSE_START = .86F;
    /** Ring radius around the core centre, ball radius over the injector, in the ring and closing in. */
    static final double RING = 1.2;
    static final float BALL_HOME = .42F, BALL_RING = .27F, BALL_CLOSE = .19F;
    /** Fastest ring spin, radians per tick. */
    static final double MAX_SPIN = .5;
    static final int AFTERMATH_TICKS = 12;
    private static final double SPARK_RANGE = 64;
    /** Injector position -> last game tick its ingredient was shown as a ball. */
    private static final Map<BlockPos, Long> LIFTED = new ConcurrentHashMap<>();

    /** Whether the injector's ingredient is currently shown as a crystal ball (its renderer hides the item). */
    static boolean lifted(Level level, BlockPos injector) {
        Long until = LIFTED.get(injector);
        if (until == null) return false;
        if (level == null || until < level.getGameTime()) { LIFTED.remove(injector, until); return false; }
        return true;
    }

    /** The crystal ball of one participating injector. */
    static final class Ball {
        final BlockPos injector;
        /** Plan order, and the ring slot (slots follow the injectors' directions around the core, so no ball crosses it). */
        final int index;
        int slot;
        /** Where the item hovers, where the ball forms, and the injector face normal. */
        final Vec3 item, home, facing;
        /** Drift pace (1 = the slowest ball arrives exactly at the end of the drift). */
        final double pace;
        Vec3 pos, prevPos;
        float radius, prevRadius, spin, prevSpin, dark, prevDark, red, prevRed, alpha, prevAlpha, charge;
        boolean arrived;
        Ball(BlockPos injector, int index, Vec3 item, Vec3 home, Vec3 facing, double pace) {
            this.injector = injector;
            this.index = index;
            this.item = item;
            this.home = home;
            this.facing = facing;
            this.pace = pace;
            pos = prevPos = home;
        }
    }

    /** A lightning arc; an end attached to a ball ({@code fromBall}/{@code toBall} >= 0) follows it. */
    static final class Arc {
        final int fromBall, toBall, life;
        final Vec3 from, to;
        final float width, jag;
        long seed;
        int age;
        Arc(int fromBall, Vec3 from, int toBall, Vec3 to, int life, float width, float jag, long seed) {
            this.fromBall = fromBall; this.from = from; this.toBall = toBall; this.to = to;
            this.life = life; this.width = width; this.jag = jag; this.seed = seed;
        }
    }

    final List<Ball> balls = new ArrayList<>();
    final List<Arc> arcs = new ArrayList<>();
    final DEEffects.SparkList sparks = new DEEffects.SparkList();
    private final Random random = new Random();
    private List<BlockPos> tracked = List.of();
    Phase phase = Phase.IDLE;
    private Phase lastPhase = Phase.IDLE;
    float progress, prevProgress;
    /** Recipe tier of the running craft and the ball tint. */
    int tier, tint = CYAN;
    /** Collapse star growth (0..1) and its seethe seed; completion aftermath age (-1 none). */
    float collapse, prevCollapse;
    long burstSeed;
    int aftermath = -1;
    double itemSpin, prevItemSpin;
    double omega;
    private double orbit;
    private boolean formed, locked;
    private int soundCooldown;
    private RotationSound sound;

    public static void tick(FusionCoreBlockEntity core) {
        FusionCraftingEffects effects = core.clientEffects() instanceof FusionCraftingEffects existing ? existing : new FusionCraftingEffects();
        core.clientEffects(effects);
        effects.update(core);
    }

    private void update(FusionCoreBlockEntity core) {
        Level level = core.getLevel();
        if (level == null) return;
        Vec3 centre = Vec3.atCenterOf(core.getBlockPos());
        prevProgress = progress; prevCollapse = collapse; prevItemSpin = itemSpin;
        for (Ball ball : balls) {
            ball.prevPos = ball.pos; ball.prevRadius = ball.radius; ball.prevSpin = ball.spin;
            ball.prevDark = ball.dark; ball.prevRed = ball.red; ball.prevAlpha = ball.alpha;
        }
        sparks.tick();
        // Arcs crackle: a new shape every tick until they expire.
        arcs.removeIf(arc -> ++arc.age >= arc.life);
        for (Arc arc : arcs) arc.seed = random.nextLong();
        if (aftermath >= 0 && ++aftermath > AFTERMATH_TICKS) aftermath = -1;
        if (aftermath >= 0 && aftermath < 6 && random.nextBoolean()) spike(centre, .9 + .7 * random.nextDouble(), 3, .03F);
        if (soundCooldown > 0) soundCooldown--;
        if (level.getGameTime() % 5 == 0) burstSeed = random.nextLong();
        float density = density(centre);

        for (int[] event = core.pollClientEvent(); event != null; event = core.pollClientEvent()) {
            if (event[0] == FusionCoreBlockEntity.EVENT_COMPLETE) complete(level, centre, density);
            else if (event[0] == FusionCoreBlockEntity.EVENT_ABORT) abort(level, centre, density);
        }

        phase = core.clientPhase();
        FusionPlan plan = core.plan();
        if (plan != null) {
            tier = Math.clamp(plan.recipeTier(), 0, 3);
            tint = mix(CYAN, TIER_RGB[tier], .16F);
        }
        if (phase == Phase.IDLE || plan == null) {
            if (!balls.isEmpty()) balls.clear();
            tracked = List.of();
            progress = 0;
            collapse = 0;
            lastPhase = Phase.IDLE;
            formed = locked = false;
            omega = 0;
            itemSpin += .8;
            return;
        }
        if (!core.participants().equals(tracked)) rebuild(core, level);

        float target = core.progressPermille() / 1000F;
        if (phase != lastPhase) {
            progress = prevProgress = phase == Phase.FUSING ? 0 : target;
            lastPhase = phase;
        }
        if (phase == Phase.FUSING) {
            int total = Math.max(1, DraconicNext.core().fusionRules().fusingTicks(plan.recipeTier(), plan.injectorTier()));
            progress = Math.clamp(progress + 1F / total, target - .05F, target + .05F);
        } else if (phase == Phase.READY) {
            progress = 1;
        } else {
            progress += (target - progress) * .3F;
        }
        progress = Math.clamp(progress, 0, 1);

        if (phase == Phase.CHARGING) charging(level, centre, density);
        else fusing(core, level, centre, density);
        itemSpin += .8 + 8 * omega;
    }

    private void rebuild(FusionCoreBlockEntity core, Level level) {
        balls.clear();
        List<BlockPos> participants = core.participants();
        Random paceRandom = new Random(core.getBlockPos().asLong());
        double[] paces = new double[participants.size()];
        double slowest = 0;
        for (int i = 0; i < paces.length; i++) slowest = Math.max(slowest, paces[i] = .7 + .3 * paceRandom.nextDouble());
        for (int i = 0; i < participants.size(); i++) {
            BlockPos pos = participants.get(i);
            Direction facing = level.getBlockEntity(pos) instanceof FusionInjectorBlockEntity injector
                    ? injector.getBlockState().getValue(FusionBlock.FACING) : Direction.UP;
            Vec3 normal = new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ());
            Vec3 centre = Vec3.atCenterOf(pos);
            // The slowest ball arrives exactly at the end of the drift.
            // The ball forms centred on the hovering ingredient, big enough to enclose it.
            Ball ball = new Ball(pos.immutable(), i, centre.add(normal.scale(.5)), centre.add(normal.scale(.5)), normal, paces[i] / slowest);
            if (level.getBlockEntity(pos) instanceof FusionInjectorBlockEntity injector) ball.charge = injector.clientCharge();
            balls.add(ball);
        }
        // Ring slots in order of each injector's direction around the core.
        Vec3 middle = Vec3.atCenterOf(core.getBlockPos());
        List<Ball> byAzimuth = new ArrayList<>(balls);
        byAzimuth.sort(java.util.Comparator.comparingDouble(ball -> azimuth(ball.home, middle)));
        for (int i = 0; i < byAzimuth.size(); i++) byAzimuth.get(i).slot = i;
        tracked = List.copyOf(participants);
    }

    // ---- Charging ----

    private void charging(Level level, Vec3 centre, float density) {
        omega = 0;
        float sparkDensity = sparkDensity(density);
        for (Ball ball : balls) {
            float target = level.getBlockEntity(ball.injector) instanceof FusionInjectorBlockEntity injector ? injector.clientCharge() : progress;
            ball.charge += (target - ball.charge) * .2F;
            ball.pos = ball.home;
            float c = ball.charge;
            // The ball fades in around the charging ingredient (full size from the start, enclosing it), so it is a full energy ball by the time the
            // craft starts; the ingredient vanishes into it as it fills.
            float grow = (float) ease(Math.clamp(c * 1.1F, 0, 1));
            ball.radius = c <= .005F ? 0 : BALL_HOME;
            ball.alpha = Math.clamp(.12F + .88F * grow, 0, 1);
            ball.spin += (float) Math.toRadians(1 + 3 * c);
            ball.dark = ball.red = 0;
            if (c > .85F) LIFTED.put(ball.injector, level.getGameTime() + 3);
            // Motes flicking off the charging ingredient.
            if (random.nextFloat() < sparkDensity * (.02F + .12F * c)) {
                Vec3 out = unit();
                sparks.add(spark(ball.item.add(out.scale(.18)), out.scale(.02).add(0, .01, 0), .5F + .3F * c, 8 + random.nextInt(8), CYAN));
            }
            // Lightning from the ingredient to the core.
            if (random.nextFloat() < .006F + .045F * c) {
                arcs.add(new Arc(-1, ball.item, -1, centre.add(unit().scale(.1)), 3, .028F, .14F, random.nextLong()));
                crackle(level, centre, 1F, .9F + random.nextFloat() * .2F);
                for (int i = 0; i < 3; i++) {
                    sparks.add(spark(centre, unit().scale(.04), .6F, 8 + random.nextInt(8), CYAN));
                    sparks.add(spark(ball.item, unit().scale(.03), .5F, 6 + random.nextInt(6), CYAN));
                }
            }
        }
    }

    // ---- Fusing ----

    private void fusing(FusionCoreBlockEntity core, Level level, Vec3 centre, float density) {
        float f = progress;
        float sparkDensity = sparkDensity(density);
        long now = level.getGameTime();
        int count = balls.size();
        if (!formed) {
            // Craft start: the ingredients turn into crystal balls.
            formed = true;
            locked = false;
            // Start the ring turned so every ball's slot lies towards its own injector (circular mean of the offsets).
            double sin = 0, cos = 0;
            for (Ball ball : balls) {
                double offset = azimuth(ball.home, centre) - Math.PI * 2 * ball.slot / Math.max(1, count);
                sin += Math.sin(offset);
                cos += Math.cos(offset);
            }
            orbit = Math.atan2(sin, cos);
            level.playLocalSound(centre.x, centre.y, centre.z, DEEffects.FUSION_COMPLETE, SoundSource.BLOCKS, .5F, .5F, false);
            for (Ball ball : balls) {
                for (int i = 0; i < 10; i++) sparks.add(spark(ball.home, unit().scale(.05), .7F, 8 + random.nextInt(8), CYAN));
            }
        }
        double s = Math.clamp((f - FORM_END) / (1 - FORM_END), 0, 1);
        omega = f < FORM_END ? 0 : .012 + (MAX_SPIN - .012) * Math.pow(s, 2.3);
        orbit += omega;
        float close = Math.clamp((f - CLOSE_START) / (1 - CLOSE_START), 0, 1);
        // Wide enough that the balls do not overlap.
        double ring = Math.max(RING, count * .62 / (Math.PI * 2)) * (1 - close);
        float dark = (float) ease(Math.clamp(close * 1.6F, 0, 1));
        float red = (float) ease(Math.clamp((close - .5F) / .4F, 0, 1));
        collapse = Math.clamp((f - COLLAPSE_START) / (1 - COLLAPSE_START), 0, 1);
        // The ring plane wobbles: tilted up to 0.2 rad, the tilt axis turning slowly against the spin.
        double precession = -orbit * .2, tilt = .2 * (1 - close);
        boolean allArrived = count > 0;
        for (Ball ball : balls) {
            double angle = orbit + Math.PI * 2 * ball.slot / Math.max(1, count);
            Vec3 slot = centre.add(Math.cos(angle) * ring, Math.sin(tilt) * ring * Math.sin(angle - precession), Math.sin(angle) * ring);
            double drift = Math.clamp((f - FORM_END) / ((DRIFT_END - FORM_END) * ball.pace), 0, 1);
            double eased = ease(drift);
            ball.arrived = drift >= 1;
            allArrived &= ball.arrived;
            ball.pos = ball.arrived ? slot : ball.home.add(slot.subtract(ball.home).scale(eased)).add(0, .35 * Math.sin(Math.PI * eased), 0);
            float size = (float) Mth.lerp(eased, BALL_HOME, BALL_RING);
            size = Mth.lerp(close, size, BALL_CLOSE);
            size *= 1 - (float) ease(Math.clamp((collapse - .55F) / .45F, 0, 1));
            // Already full energy balls from the charge; the start only flashes them.
            ball.radius = size;
            ball.alpha = 1;
            ball.spin += (float) Math.toRadians(1 + 20 * s);
            ball.dark = dark;
            ball.red = red;
            LIFTED.put(ball.injector, now + 3);
            if (ball.radius <= .01F) continue;
            // Sparks drifting off the ball.
            if (random.nextFloat() < sparkDensity * (.04F + .5F * (float) s)) {
                Vec3 out = unit();
                sparks.add(spark(ball.pos.add(out.scale(ball.radius * .8)), out.scale(.025), .5F + .3F * (float) s, 8 + random.nextInt(10),
                        mix(CYAN, 0x8A1018, red)));
            }
            // Small arcs from the orbiting balls to the core, now and then to the next ball.
            if (ball.arrived && collapse < .7F && random.nextFloat() < .012F + .09F * (float) s) {
                int next = neighbour(ball);
                boolean toNeighbour = count > 1 && random.nextFloat() < .3F;
                arcs.add(toNeighbour ? new Arc(ball.index, null, next, null, 2, .016F, .22F, random.nextLong())
                        : new Arc(ball.index, null, -1, centre.add(unit().scale(.12)), 2, .02F, .2F, random.nextLong()));
                crackle(level, ball.pos, .7F, .95F + random.nextFloat() * .2F);
            }
        }
        if (allArrived && !locked) {
            // The ring closes: every ball has arrived.
            locked = true;
            level.playLocalSound(centre.x, centre.y, centre.z, DEEffects.FUSION_COMPLETE, SoundSource.BLOCKS, 1.5F, .5F, false);
        }
        if (locked && (sound == null || sound.isStopped())) {
            sound = new RotationSound(core, this, centre);
            Minecraft.getInstance().getSoundManager().play(sound);
        }
        if (collapse > 0) {
            // Lightning spikes out of the collapsing star.
            if (prevCollapse <= 0) crackle(level, centre, 1.2F, .6F);
            if (random.nextFloat() < .35F + .5F * collapse) spike(centre, .45 + .7 * collapse * random.nextDouble(), 2, .022F);
            if (random.nextFloat() < sparkDensity * collapse) sparks.add(spark(centre, unit().scale(.06), .7F, 8 + random.nextInt(8), CYAN));
        }
    }

    /** A lightning spike from the core centre outward. */
    private void spike(Vec3 centre, double length, int life, float width) {
        arcs.add(new Arc(-1, centre, -1, centre.add(unit().scale(length)), life, width, .25F, random.nextLong()));
    }

    /** An energy bolt crackle, at most one every other tick. */
    private void crackle(Level level, Vec3 at, float volume, float pitch) {
        if (soundCooldown > 0) return;
        soundCooldown = 2;
        level.playLocalSound(at.x, at.y, at.z, DEEffects.ENERGY_BOLT, SoundSource.BLOCKS, volume, pitch, false);
    }

    // ---- Endings ----

    private void complete(Level level, Vec3 centre, float density) {
        aftermath = 0;
        burstSeed = random.nextLong();
        int sparkCount = Math.round(100 * sparkDensity(density));
        for (int i = 0; i < sparkCount; i++) {
            sparks.add(spark(centre, unit().scale(.04 + random.nextDouble() * .1), .9F, 10 + random.nextInt(12), i % 4 == 0 ? 0xFFFFFF : CYAN));
        }
        for (int i = 0; i < 8; i++) spike(centre, .8 + .8 * random.nextDouble(), 3 + random.nextInt(3), .03F);
        level.playLocalSound(centre.x, centre.y, centre.z, DEEffects.FUSION_COMPLETE, SoundSource.BLOCKS, 2F, 1F, false);
        level.playLocalSound(centre.x, centre.y, centre.z, DEEffects.ENERGY_BOLT, SoundSource.BLOCKS, 1.2F, .7F, false);
        endCraft();
    }

    private void abort(Level level, Vec3 centre, float density) {
        float sparkDensity = sparkDensity(density);
        for (Ball ball : balls) {
            if (ball.radius <= .01F) continue;
            for (int i = 0; i < Math.round(12 * sparkDensity); i++) {
                sparks.add(spark(ball.pos, new Vec3(random.nextDouble() - .5, random.nextDouble() - .2, random.nextDouble() - .5).scale(.2), .9F,
                        12 + random.nextInt(12), 0xFF5030));
            }
        }
        for (int i = 0; i < Math.round(30 * sparkDensity); i++) sparks.add(spark(centre, unit().scale(.12), .9F, 10 + random.nextInt(10), 0xFF5030));
        level.playLocalSound(centre.x, centre.y, centre.z, DEEffects.ELECTRIC_BUZZ, SoundSource.BLOCKS, 1.2F, .6F, false);
        level.playLocalSound(centre.x, centre.y, centre.z, DEEffects.BOOM, SoundSource.BLOCKS, .5F, 1.6F, false);
        endCraft();
    }

    private void endCraft() {
        balls.clear();
        arcs.removeIf(arc -> arc.fromBall >= 0 || arc.toBall >= 0);
        tracked = List.of();
        formed = locked = false;
        collapse = prevCollapse = 0;
        omega = 0;
    }

    // ---- Helpers ----

    /** Direction of {@code at} around {@code centre} in the ring's angle convention (x = cos, z = sin). */
    private static double azimuth(Vec3 at, Vec3 centre) { return Math.atan2(at.z - centre.z, at.x - centre.x); }

    /** Plan index of the ball in the next ring slot. */
    private int neighbour(Ball ball) {
        int slot = (ball.slot + 1) % balls.size();
        for (Ball other : balls) if (other.slot == slot) return other.index;
        return ball.index;
    }

    static int mix(int from, int to, float t) {
        t = Math.clamp(t, 0, 1);
        int r = (int) Mth.lerp(t, from >> 16 & 0xFF, to >> 16 & 0xFF), g = (int) Mth.lerp(t, from >> 8 & 0xFF, to >> 8 & 0xFF), b = (int) Mth.lerp(t, from & 0xFF, to & 0xFF);
        return r << 16 | g << 8 | b;
    }

    /** 1 with all particles, 0.5 decreased, 0 minimal; 0 beyond {@link #SPARK_RANGE}. */
    private static float density(Vec3 centre) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gameRenderer.mainCamera().position().distanceToSqr(centre) > SPARK_RANGE * SPARK_RANGE) return 0;
        ParticleStatus status = minecraft.options.particles().get();
        return status == ParticleStatus.ALL ? 1 : status == ParticleStatus.DECREASED ? .5F : 0;
    }

    /** Renderer-owned sparks: all, half, or a quarter on minimal particles; none out of range. */
    private static float sparkDensity(float density) { return density > 0 ? density : .25F; }

    private Vec3 unit() { return DEEffects.randomUnit(random); }

    private DEEffects.Spark spark(Vec3 at, Vec3 motion, float scale, int age, int tint) {
        DEEffects.Spark spark = new DEEffects.Spark(random, at);
        spark.mx = motion.x; spark.my = motion.y; spark.mz = motion.z;
        spark.maxAge = age;
        spark.scale = spark.baseScale = scale;
        spark.red = (tint >> 16 & 0xFF) / 255F; spark.green = (tint >> 8 & 0xFF) / 255F; spark.blue = (tint & 0xFF) / 255F;
        return spark;
    }

    static double ease(double t) { t = Math.clamp(t, 0, 1); return t * t * (3 - 2 * t); }
    /** Ease-out with a little overshoot, for the balls popping into shape. */
    static float popIn(float t) {
        if (t >= 1) return 1;
        float c = 1.7F, u = t - 1;
        return 1 + (c + 1) * u * u * u + c * u * u;
    }

    /** The rotation hum: loops while the ring turns, its pitch following the spin (classic: rising through fusing). */
    private static final class RotationSound extends AbstractTickableSoundInstance {
        private final FusionCoreBlockEntity core;
        private final FusionCraftingEffects effects;
        RotationSound(FusionCoreBlockEntity core, FusionCraftingEffects effects, Vec3 centre) {
            super(DEEffects.FUSION_ROTATION, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.core = core;
            this.effects = effects;
            x = centre.x; y = centre.y; z = centre.z;
            looping = true;
            volume = 1.5F;
            pitch = .5F;
        }
        @Override public void tick() {
            if (core.isRemoved() || core.clientEffects() != effects || !effects.locked || (effects.phase != Phase.FUSING && effects.phase != Phase.READY)) { stop(); return; }
            float spin = (float) (effects.omega / MAX_SPIN);
            pitch = .5F + 1.5F * Math.clamp(spin, 0, 1);
            volume = 1.5F + .5F * spin;
        }
    }
}
