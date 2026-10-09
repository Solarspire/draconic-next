package net.solarspire.draconicnext.common.machines.client;

import net.solarspire.draconicnext.common.client.render.DEEffects;
import net.solarspire.draconicnext.common.machines.CelestialManipulatorBlockEntity;
import net.solarspire.draconicnext.common.machines.MachinesContent;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Celestial manipulator renderer and client effects (orbs, sparks and looping sounds):
 * the weather ritual (eight linked orbs climb, bloom into a rocking ring and spiral up into the sky) and the time warp
 * (sun and moon orbs on a tilted day circle, two counter-rotating orb rings, swirling sparks), with their sounds.
 */
public final class CelestialManipulatorRenderer implements BlockEntityRenderer<CelestialManipulatorBlockEntity, CelestialManipulatorRenderer.State> {

    /** One glowing orb of an effect: its place, the point it arcs to, the orb it links to and its colour. */
    static final class Orb {
        final Random random = new Random();
        Vec3 pos, prevPos, focus, link;
        float spin = random.nextFloat() * 360, spinRate = -1, scale = 1, red = .1F, green = .1F, blue = 1, alpha = 1;
        boolean bolts = true;
        long boltSeed;
        Orb(Vec3 pos) { this.pos = prevPos = focus = pos; }
        /** Begins a tick: keeps the last position for interpolation, reseeds its bolts and sheds a spark where it is. */
        void step(Effects effects) {
            prevPos = pos;
            boltSeed = random.nextLong();
            spin += spinRate;
            effects.sparks.add(DEEffects.Spark.sub(effects.random, pos, .8F));
        }
    }

    /** Orb radius at full scale. */
    static final float ORB_RADIUS = .32F;
    /** Spark gradient: blue at the ritual's heart, violet far out. */
    private static final float[] HEART = {.25F, .5F, 1F}, OUTER = {.72F, .28F, 1F};
    /** Colours a spark by its distance from the ritual focus: blue within a block and a half, violet beyond six. */
    static void tint(DEEffects.Spark spark, Vec3 at, Vec3 focus) {
        float t = focus == null ? 1 : (float) Math.clamp((at.distanceTo(focus) - 1.5) / 4.5, 0, 1);
        t = t * t * (3 - 2 * t);
        spark.red = Mth.lerp(t, HEART[0], OUTER[0]);
        spark.green = Mth.lerp(t, HEART[1], OUTER[1]);
        spark.blue = Mth.lerp(t, HEART[2], OUTER[2]);
    }
    /** A free spark thrown out of the ritual: it carries the gradient as it flies away from the focus. */
    static final class OuterSpark extends DEEffects.Spark {
        private final Vec3 focus;
        OuterSpark(java.util.Random random, Vec3 pos, Vec3 focus, float scale) {
            super(random, pos);
            this.focus = focus;
            var base = DEEffects.Spark.sub(random, pos, scale);
            mx = base.mx; my = base.my; mz = base.mz;
            maxAge = base.maxAge;
            this.scale = scale;
            baseScale(scale);
            tint(this, pos, focus);
        }
        @Override protected void update() {
            super.update();
            tint(this, new Vec3(x, y, z), focus);
        }
    }

    /**
     * A spark caught by the sun or moon orb: it swirls in, its sideways speed bleeding off as it closes, and is gone once
     * it reaches the orb.
     */
    static final class SwirlSpark extends DEEffects.Spark {
        private final Orb target;
        private final double swirl;
        SwirlSpark(Random random, Vec3 pos, Orb target) {
            super(random, pos);
            this.target = target;
            swirl = random.nextBoolean() ? .18 : -.18;
            maxAge = 60 + random.nextInt(40);
        }
        @Override protected void update() {
            Vec3 here = new Vec3(x, y, z), toward = target.pos.subtract(here);
            tint(this, here, target.focus);
            double distance = toward.length();
            if (distance < .35) { age = maxAge + 1; return; }
            Vec3 in = toward.scale(1 / distance), side = in.cross(new Vec3(0, 1, 0));
            if (side.lengthSqr() < 1e-6) side = new Vec3(1, 0, 0);
            side = side.normalize().scale(swirl * Math.min(1, distance / 3));
            double pull = .04 + .02 * Math.min(distance, 4);
            mx = mx * .82 + in.x * pull + side.x; my = my * .82 + in.y * pull + side.y; mz = mz * .82 + in.z * pull + side.z;
            x += mx; y += my; z += mz;
            int left = maxAge - age;
            if (left < 8) scale = left / 8F;
        }
    }

    /** A loop sound kept alive by position/volume/pitch updates, dying 20 ticks after the last one. */
    static final class LoopSound extends AbstractTickableSoundInstance {
        private int idle;
        LoopSound(SoundEvent sound) {
            super(sound, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            looping = true;
        }
        void update(Vec3 pos, float volume, float pitch) {
            idle = 0;
            x = pos.x; y = pos.y; z = pos.z;
            this.volume = volume; this.pitch = pitch;
        }
        void kill() { stop(); }
        @Override public void tick() { if (++idle > 20) stop(); }
    }

    static final class Effects {
        final Random random = new Random();
        final DEEffects.SparkList sparks = new DEEffects.SparkList();
        final List<Orb> orbs = new ArrayList<>();
        LoopSound sound;
        boolean weather, finished;
    }

    private static float loudVolume() { return MachinesContent.config().disableLoudCelestialManipulator() ? 1 : 10; }

    public static void tick(CelestialManipulatorBlockEntity manipulator) {
        Level level = manipulator.getLevel();
        if (level == null) return;
        Effects effects = manipulator.clientEffects() instanceof Effects existing ? existing : new Effects();
        manipulator.clientEffects(effects);
        effects.sparks.tick();
        Vec3 centre = Vec3.atCenterOf(manipulator.getBlockPos());
        if (manipulator.weatherRunning()) {
            if (!effects.finished) weather(level, effects, centre, manipulator.timer());
        } else if (manipulator.timeWarpRunning() || manipulator.timeWarpStopping() && manipulator.timer() >= 0) {
            effects.finished = false;
            sun(level, effects, centre, manipulator.timer());
        } else {
            effects.finished = false;
            clear(effects);
            effects.sparks.add(DEEffects.Spark.sub(effects.random, centre, .2F));
        }
    }
    private static void clear(Effects effects) {
        effects.orbs.clear();
        if (effects.sound != null) { effects.sound.kill(); effects.sound = null; }
    }
    private static void start(Effects effects, Vec3 centre, int count, boolean weather, SoundEvent loop, float volume) {
        clear(effects);
        effects.weather = weather;
        for (int i = 0; i < count; i++) effects.orbs.add(new Orb(centre.add(0, 1, 0)));
        effects.sound = new LoopSound(loop);
        effects.sound.update(centre.add(0, 1, 0), volume, .5F);
        Minecraft.getInstance().getSoundManager().play(effects.sound);
    }
    /** 0 below 0, 1 above 1, eased in between. */
    private static double ease(double x) {
        x = Math.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }
    private static final int WEATHER_ORBS = 8, WARP_RING = 5;

    /**
     * Weather ritual, as fractions of its length: the orbs climb out of the block (first eighth), bloom into a ring that
     * rocks and breathes (a fifth to a half), then launch: the ring spirals wider as it races into the sky, and bursts
     * as the weather turns at the end.
     */
    private static void weather(Level level, Effects effects, Vec3 centre, int timer) {
        if (!effects.weather || effects.orbs.size() != WEATHER_ORBS || effects.sound == null) {
            start(effects, centre, WEATHER_ORBS, true, DEEffects.ELECTRIC_BUZZ, .01F);
            level.playLocalSound(centre.x, centre.y + 1, centre.z, DEEffects.FUSION_COMPLETE, SoundSource.BLOCKS, loudVolume(), .5F, false);
            return;
        }
        int ritual = MachinesContent.rules().ritualTicks(), launchTick = (int) (ritual * .6);
        double t = timer / (double) ritual;
        double climb = ease(t / .125), bloom = ease((t - .2) / .3), launch = Math.max(0, (t - .6) / .4);
        double height = 1 + 2.5 * climb + 450 * launch * launch * launch;
        Vec3 focus = centre.add(0, height, 0);
        if (timer == (int) (ritual * .125)) level.playLocalSound(focus.x, focus.y, focus.z, DEEffects.FUSION_COMPLETE, SoundSource.BLOCKS, 1, 1, false);
        if (timer == launchTick) {
            level.playLocalSound(focus.x, focus.y, focus.z, DEEffects.FUSION_COMPLETE, SoundSource.BLOCKS, 1, 2, false);
            for (Orb orb : effects.orbs) for (int k = 0; k < 12; k++) effects.sparks.add(new OuterSpark(effects.random, orb.pos, focus, 2));
        }
        effects.sound.update(centre.add(0, 1 + 2.5 * climb, 0), (float) bloom, .5F + (float) bloom);
        double radius = bloom * (2.4 + .35 * Math.sin(timer * .21)) * (1 + 14 * launch * launch);
        double rock = .3 * bloom * Math.sin(timer * .045), turn = timer * (.02 + .08 * bloom + .2 * launch);
        float scale = (float) (bloom * (1 + 4 * launch));
        Vec3[] ring = new Vec3[WEATHER_ORBS];
        for (int i = 0; i < WEATHER_ORBS; i++) {
            double angle = turn + i * Math.PI * 2 / WEATHER_ORBS;
            ring[i] = focus.add(Math.cos(angle) * radius, Math.sin(angle) * radius * rock, Math.sin(angle) * radius);
        }
        for (int i = 0; i < WEATHER_ORBS; i++) {
            Orb orb = effects.orbs.get(i);
            orb.step(effects);
            orb.pos = timer < 2 ? focus : ring[i];
            orb.link = ring[(i + 1) % WEATHER_ORBS];
            orb.focus = focus;
            orb.scale = scale;
        }
        if (timer >= ritual - 4) {
            level.playLocalSound(focus.x, focus.y, focus.z, DEEffects.BOOM, SoundSource.BLOCKS, MachinesContent.config().disableLoudCelestialManipulator() ? 1 : 100, 1, false);
            clear(effects);
            effects.finished = true;
        }
    }

    /**
     * Time warp: the sun and moon orbs ride a tilted day circle (sun at the top at noon) round a rising focus, inside two
     * rings of five orbs, amber and violet, turning against each other; sparks swirl into the sun and moon.
     */
    private static void sun(Level level, Effects effects, Vec3 centre, int timer) {
        if (effects.weather || effects.orbs.size() != 2 + 2 * WARP_RING || effects.sound == null) {
            start(effects, centre, 2 + 2 * WARP_RING, false, DEEffects.SUN_DIAL, loudVolume());
            for (Orb orb : effects.orbs) orb.bolts = false;
            Orb sun = effects.orbs.get(0), moon = effects.orbs.get(1);
            sun.red = 1; sun.green = .82F; sun.blue = .2F;
            moon.red = .92F; moon.green = .95F; moon.blue = 1;
            for (int i = 0; i < WARP_RING; i++) {
                Orb amber = effects.orbs.get(2 + i), violet = effects.orbs.get(2 + WARP_RING + i);
                amber.red = 1; amber.green = .55F; amber.blue = .12F;
                violet.red = .45F; violet.green = .25F; violet.blue = 1;
            }
        }
        double rise = ease(timer / (double) MachinesContent.rules().warpSpinUpTicks());
        Vec3 focus = centre.add(0, 1 + 4.5 * rise, 0);
        effects.sound.update(focus, (float) rise, .5F + (float) rise);
        if (timer % 3 == 0) {
            for (int k = 0; k < 3; k++) {
                Vec3 from = focus.add((effects.random.nextDouble() - .5) * 7, (effects.random.nextDouble() - .5) * 5, (effects.random.nextDouble() - .5) * 7);
                effects.sparks.add(new SwirlSpark(effects.random, from, effects.orbs.get(effects.random.nextInt(2))));
            }
        }
        // Day angle: the sun at the top at noon (6000), the moon opposite.
        double day = ((level.getDefaultClockTime() + 18000) % 24000) / 24000D * Math.PI * 2;
        for (int i = 0; i < 2; i++) {
            Orb orb = effects.orbs.get(i);
            orb.step(effects);
            double angle = day + i * Math.PI, r = 2.8 * rise;
            orb.pos = focus.add(Math.cos(angle) * r * .9, Math.sin(angle) * r, Math.cos(angle) * r * .45);
            orb.focus = focus;
            orb.scale = (float) rise;
        }
        for (int i = 0; i < 2 * WARP_RING; i++) {
            Orb orb = effects.orbs.get(2 + i);
            orb.step(effects);
            boolean amber = i < WARP_RING;
            double angle = (amber ? 1 : -1) * timer * .06 + (i % WARP_RING) * Math.PI * 2 / WARP_RING;
            double r = (amber ? 1.3 : 1.7) * rise, lift = amber ? .35 : -.35;
            orb.pos = focus.add(Math.cos(angle) * r, lift * rise + Math.sin(angle * 2) * .15, Math.sin(angle) * r);
            orb.focus = focus;
            orb.scale = (float) rise * .8F;
        }
    }

    // ---- Rendering ----

    public static final class State extends BlockEntityRenderState {
        Identifier texture = DEEffects.FUSION_ORB;
        /** Per orb: x, y, z, radius, spin, argb bits, scale, focus x/y/z, link x/y/z (NaN without link), bolts flag, seed bits. */
        float[] orbs = new float[0];
        float[] sparks = new float[0];
    }
    private static final int STRIDE = 16;
    public CelestialManipulatorRenderer(BlockEntityRendererProvider.Context context) {}
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(CelestialManipulatorBlockEntity manipulator, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(manipulator, state, partialTick, camera, overlay);
        if (!(manipulator.clientEffects() instanceof Effects effects)) { state.orbs = new float[0]; state.sparks = new float[0]; return; }
        BlockPos origin = manipulator.getBlockPos();
        state.texture = effects.weather ? DEEffects.FUSION_ORB : DEEffects.CELESTIAL_ORB;
        float[] orbs = new float[effects.orbs.size() * STRIDE];
        int i = 0;
        for (Orb t : effects.orbs) {
            orbs[i++] = (float) (Mth.lerp(partialTick, t.prevPos.x, t.pos.x) - origin.getX());
            orbs[i++] = (float) (Mth.lerp(partialTick, t.prevPos.y, t.pos.y) - origin.getY());
            orbs[i++] = (float) (Mth.lerp(partialTick, t.prevPos.z, t.pos.z) - origin.getZ());
            // Big glowing orbs; they grow with the effect's scale.
            orbs[i++] = ORB_RADIUS * t.scale;
            orbs[i++] = t.spin + partialTick * t.spinRate;
            orbs[i++] = Float.intBitsToFloat(DEEffects.argb(t.alpha, t.red, t.green, t.blue));
            orbs[i++] = t.scale;
            orbs[i++] = (float) (t.focus.x - origin.getX()); orbs[i++] = (float) (t.focus.y - origin.getY()); orbs[i++] = (float) (t.focus.z - origin.getZ());
            orbs[i++] = t.link == null ? Float.NaN : (float) (t.link.x - origin.getX());
            orbs[i++] = t.link == null ? Float.NaN : (float) (t.link.y - origin.getY());
            orbs[i++] = t.link == null ? Float.NaN : (float) (t.link.z - origin.getZ());
            orbs[i++] = t.bolts ? 1 : 0;
            orbs[i++] = Float.intBitsToFloat((int) t.boltSeed);
            orbs[i++] = Float.intBitsToFloat((int) (t.boltSeed >>> 32));
        }
        state.orbs = orbs;
        state.sparks = effects.sparks.extract(origin, partialTick);
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        float[] o = state.orbs;
        for (int i = 0; i + STRIDE - 1 < o.length; i += STRIDE) {
            DEEffects.submitOrb(pose, collector, state.texture, o[i], o[i + 1], o[i + 2], o[i + 3], o[i + 4], Float.floatToRawIntBits(o[i + 5]));
            float scale = o[i + 6];
            if (scale <= 0) continue;
            long seed = (Float.floatToRawIntBits(o[i + 14]) & 0xFFFFFFFFL) | ((long) Float.floatToRawIntBits(o[i + 15]) << 32);
            Vec3 at = new Vec3(o[i], o[i + 1], o[i + 2]);
            int segments = Math.max(4, (int) (8 * scale));
            if (o[i + 13] > 0) DEEffects.submitBolt(pose, collector, at, new Vec3(o[i + 7], o[i + 8], o[i + 9]), .05 * scale, scale * .5, segments, seed, false);
            if (!Float.isNaN(o[i + 10])) DEEffects.submitBolt(pose, collector, at, new Vec3(o[i + 10], o[i + 11], o[i + 12]), .05 * scale, scale * .5, segments, seed, false);
        }
        DEEffects.submitSparks(pose, collector, camera, state.sparks);
    }
    @Override public boolean shouldRenderOffScreen() { return true; }
    @Override public int getViewDistance() { return 256; }
}
