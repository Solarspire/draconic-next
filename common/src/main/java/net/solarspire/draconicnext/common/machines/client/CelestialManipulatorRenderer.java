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
 * Celestial manipulator renderer and client effects (effect trackers, sparks and looping sounds):
 * the weather ritual (eight linked orbs rising, expanding and shooting into the sky) and the sun dial (sun and moon orbs
 * orbiting with the time of day, ten coloured orbs and attracted sparks), with their looping and one-shot sounds.
 */
public final class CelestialManipulatorRenderer implements BlockEntityRenderer<CelestialManipulatorBlockEntity, CelestialManipulatorRenderer.State> {

    static final class Tracker {
        final Random random = new Random();
        Vec3 pos, prevPos, focus, link;
        float rotation = random.nextInt(1000), rotationSpeed = 2, scale = 1, red = .1F, green = .1F, blue = 1, alpha = 1;
        boolean renderBolts = true;
        long boltSeed;
        Tracker(Vec3 pos) { this.pos = prevPos = focus = pos; }
        void update(Effects effects) {
            prevPos = pos;
            boltSeed = random.nextLong();
            effects.sparks.add(DEEffects.Spark.sub(effects.random, focus, 1));
            rotationSpeed = -1;
            rotation += rotationSpeed;
        }
    }

    /** Sparks drawn into one of the sun/moon orbs. */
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

    static final class AttractedSpark extends DEEffects.Spark {
        private final Tracker target;
        private boolean targetMode;
        AttractedSpark(Random random, Vec3 pos, Tracker target) {
            super(random, pos);
            this.target = target;
            mx = -.5 + random.nextDouble(); my = -.5 + random.nextDouble(); mz = -.5 + random.nextDouble();
            maxAge = 150 + random.nextInt(10);
            red = 0;
        }
        @Override protected void update() {
            Vec3 here = new Vec3(x, y, z), dir = target.pos.subtract(here);
            tint(this, here, target.focus);
            double distance = dir.length() * .8;
            dir = dir.normalize();
            if (distance > 2 && random.nextInt(90) == 0) targetMode = true;
            double drag = distance <= 0 ? 0 : .95 / distance, speed = .01 * distance;
            mx = mx * drag + dir.x * speed; my = my * drag + dir.y * speed; mz = mz * drag + dir.z * speed;
            if (targetMode) { mx = dir.x * .1; my = dir.y * .1; mz = dir.z * .1; }
            int remaining = maxAge - age;
            if (remaining < 10) scale = remaining / 10F;
            x += mx; y += my; z += mz;
            if (distance < .5) age += 4;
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
        final List<Tracker> trackers = new ArrayList<>();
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
        effects.trackers.clear();
        if (effects.sound != null) { effects.sound.kill(); effects.sound = null; }
    }
    private static void start(Effects effects, Vec3 centre, int count, boolean weather, SoundEvent loop, float volume) {
        clear(effects);
        effects.weather = weather;
        for (int i = 0; i < count; i++) effects.trackers.add(new Tracker(centre.add(0, 1.5, 0)));
        effects.sound = new LoopSound(loop);
        effects.sound.update(weather ? centre.add(0, 1, 0) : centre, volume, .5F);
        Minecraft.getInstance().getSoundManager().play(effects.sound);
    }

    /** Weather ritual: orbs rise, spread into a ring, then shoot into the sky; timings scale with the ritual length. */
    private static void weather(Level level, Effects effects, Vec3 centre, int timer) {
        if (!effects.weather || effects.trackers.size() < 8 || effects.sound == null) {
            start(effects, centre, 8, true, DEEffects.ELECTRIC_BUZZ, .01F);
            Vec3 above = centre.add(0, 1, 0);
            level.playLocalSound(above.x, above.y, above.z, DEEffects.FUSION_COMPLETE, SoundSource.BLOCKS, loudVolume(), .5F, false);
            return;
        }
        double ritual = MachinesContent.rules().ritualTicks();
        int riseEnd = (int) (ritual * .1), boomAt = (int) (ritual * .97);
        double expandStart = ritual * .25, expandEnd = ritual * .45, ascendStop = ritual * .9, ascendHeight = 500;
        int ascendStart = (int) (ritual * .62);
        double height = Math.min(riseEnd, timer) / (double) riseEnd * 3, expansion = timer > expandStart ? (Math.min(expandEnd, timer) - expandStart) / (expandEnd - expandStart) : 0;
        double secondary = 0, ascent = 0;
        if (timer > ascendStart) {
            ascent = (timer - ascendStart) / (ascendStop - ascendStart);
            height += ascent * (ascendHeight * ascent);
            secondary = ascent * ascent * 100;
        }
        Vec3 focus = centre.add(0, height, 0);
        if (timer == riseEnd) level.playLocalSound(focus.x, focus.y, focus.z, DEEffects.FUSION_COMPLETE, SoundSource.BLOCKS, 1, 1, false);
        else if (timer == ascendStart) {
            level.playLocalSound(focus.x, focus.y, focus.z, DEEffects.FUSION_COMPLETE, SoundSource.BLOCKS, 1, 2, false);
            for (int i = 0; i < 100; i++) effects.sparks.add(new OuterSpark(effects.random, effects.trackers.get(effects.random.nextInt(effects.trackers.size())).pos, focus, 2));
        }
        effects.sound.update(focus.add(0, -height * .8, 0), (float) expansion, (float) expansion + .5F);
        for (Tracker tracker : effects.trackers) tracker.update(effects);
        double rotation = timer * expansion * .05;
        int count = effects.trackers.size();
        for (int i = 0; i < count; i++) {
            Tracker tracker = effects.trackers.get(i);
            tracker.focus = focus;
            tracker.scale = (float) expansion * (1 + (float) (ascent * 5));
            double radius = expansion * (3 + secondary);
            double offset = i / (double) count * Math.PI * 2, next = (i + 1D) / count * Math.PI * 2;
            tracker.pos = focus.add(Math.sin(rotation + offset) * radius, 0, Math.cos(rotation + offset) * radius);
            tracker.link = focus.add(Math.sin(rotation + next) * radius, 0, Math.cos(rotation + next) * radius);
        }
        if (timer >= boomAt) {
            level.playLocalSound(focus.x, focus.y, focus.z, DEEffects.BOOM, SoundSource.BLOCKS, MachinesContent.config().disableLoudCelestialManipulator() ? 1 : 100, 1, false);
            clear(effects);
            effects.finished = true;
        }
    }

    /** Time warp: sun and moon orbs circle a rising focus while the sky turns; fades in over the spin-up. */
    private static void sun(Level level, Effects effects, Vec3 centre, int timer) {
        if (effects.weather || effects.trackers.size() < 2 || effects.sound == null) {
            start(effects, centre, 12, false, DEEffects.SUN_DIAL, loudVolume());
            for (int i = 2; i < 12; i++) effects.trackers.get(i).renderBolts = false;
            Tracker sun = effects.trackers.get(0), moon = effects.trackers.get(1);
            sun.red = 1; sun.green = .821F; sun.blue = .174F; sun.renderBolts = false;
            moon.red = moon.green = moon.blue = 1; moon.renderBolts = false;
        }
        double progress = Math.clamp(timer / (double) MachinesContent.rules().warpSpinUpTicks(), 0, 1);
        Vec3 focus = centre.add(0, 5.5 * progress, 0);
        effects.sound.update(focus, (float) progress, .5F + (float) progress);
        if (timer % 4 == 0) for (int i = 0; i < (timer % 20 <= 10 ? 10 : 2); i++) effects.sparks.add(new AttractedSpark(effects.random, focus, effects.trackers.get(i % 2)));
        double rotation = (level.getDefaultClockTime() % 24000) / 24000D;
        for (int i = 0; i < 2; i++) {
            Tracker tracker = effects.trackers.get(i);
            tracker.scale = (float) progress;
            tracker.update(effects);
            double offset = rotation * Math.PI * 2;
            tracker.pos = focus.add(Math.cos(offset) * 2.5 * progress, Math.sin(offset) * 2.5 * progress, 0);
            tracker.focus = focus;
            rotation += .5;
        }
        rotation = timer / 50D;
        double increment = 1D / (effects.trackers.size() - 2);
        for (int i = 2; i < effects.trackers.size(); i++) {
            Tracker tracker = effects.trackers.get(i);
            double offset = rotation * Math.PI * 2, x = Math.cos(offset) * progress, z = Math.sin(offset) * progress;
            tracker.scale = (float) progress;
            tracker.update(effects);
            tracker.pos = focus.add(x, (i % 2 == 0 ? x : -x) * .8, z);
            if (i % 2 == 0) { tracker.red = .9F; tracker.green = .5F; tracker.blue = .1F; }
            else { tracker.red = .3F; tracker.green = .2F; tracker.blue = 1; }
            tracker.focus = focus;
            rotation += increment;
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
        float[] orbs = new float[effects.trackers.size() * STRIDE];
        int i = 0;
        for (Tracker t : effects.trackers) {
            orbs[i++] = (float) (Mth.lerp(partialTick, t.prevPos.x, t.pos.x) - origin.getX());
            orbs[i++] = (float) (Mth.lerp(partialTick, t.prevPos.y, t.pos.y) - origin.getY());
            orbs[i++] = (float) (Mth.lerp(partialTick, t.prevPos.z, t.pos.z) - origin.getZ());
            // Big glowing orbs, as in the original; they grow with the ritual's scale.
            orbs[i++] = ORB_RADIUS * t.scale;
            orbs[i++] = t.rotation + partialTick * t.rotationSpeed;
            orbs[i++] = Float.intBitsToFloat(DEEffects.argb(t.alpha, t.red, t.green, t.blue));
            orbs[i++] = t.scale;
            orbs[i++] = (float) (t.focus.x - origin.getX()); orbs[i++] = (float) (t.focus.y - origin.getY()); orbs[i++] = (float) (t.focus.z - origin.getZ());
            orbs[i++] = t.link == null ? Float.NaN : (float) (t.link.x - origin.getX());
            orbs[i++] = t.link == null ? Float.NaN : (float) (t.link.y - origin.getY());
            orbs[i++] = t.link == null ? Float.NaN : (float) (t.link.z - origin.getZ());
            orbs[i++] = t.renderBolts ? 1 : 0;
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
