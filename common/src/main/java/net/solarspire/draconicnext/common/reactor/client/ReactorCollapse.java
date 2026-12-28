package net.solarspire.draconicnext.common.reactor.client;

import net.solarspire.draconicnext.api.reactor.ReactorPhase;
import net.solarspire.draconicnext.common.client.shader.ShaderSettings;
import net.solarspire.draconicnext.common.reactor.ReactorCollapsePayload;
import net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Client timeline of reactor stellar collapses (docs/next/explosion.md, "Stellar collapse"): the last
 * {@link ReactorCollapsePayload#COLLAPSE_TICKS} ticks of a critical reactor's fuse and the sky aftermath of its
 * detonation. Fed by {@link ReactorCollapsePayload} (every player of the dimension within the configured sky radius) and,
 * where the core is loaded, by the core itself every tick. Entries count down between updates, fade out when updates stop
 * and never survive a change of level, so nothing leaks into another dimension.
 * <p>
 * The queries here feed the core renderer (contraction), the camera shake mixin, {@link ReactorCollapseSky} (sky and fog
 * colours) and {@link ReactorCollapsePass} (lens, sky glitch, supernova shell). Vanilla's Distortion Effects slider scales
 * the shake and the lens; Hide Lightning Flashes or the client switch {@code reactorFlashes} soften every flash.
 */
public final class ReactorCollapse {
    static final int COLLAPSE = ReactorCollapsePayload.COLLAPSE_TICKS;
    /** Ticks the sky aftermath lasts after the detonation. */
    static final int AFTERMATH = 280;
    /** Updates may pause this long before an entry starts fading, and it then fades over {@link #FADE} ticks. */
    private static final int STALE = 40, FADE = 20;
    /** The shake fades out at this distance; the lens at {@link #LENS_RANGE}. */
    private static final double SHAKE_RANGE = 320, LENS_RANGE = 288;
    /**
     * The bright point on the sky stands in for a core too far away to see: hidden within {@link #POINT_NEAR} blocks (the
     * core and its own effects are in view there) and full beyond {@link #POINT_FAR}.
     */
    private static final float POINT_NEAR = 192, POINT_FAR = 448;
    /** Degrees of shake at the core at the end of the collapse, and the detonation jolt. */
    private static final float SHAKE_COLLAPSE = 0.5F, SHAKE_JOLT = 1.3F;

    static final class Event {
        final BlockPos pos;
        final Vec3 centre;
        final float seed;
        float ticksLeft = COLLAPSE, diameter = 1;
        int blastRadius = -1, skyRadius, detonationAge = -1, stale;
        float fade = 1, fadeO = 1;
        Event(BlockPos pos) {
            this.pos = pos.immutable();
            centre = Vec3.atCenterOf(pos);
            seed = seed(pos);
        }
        /** Collapse progress 0..1 (1 from the detonation on). */
        float progress(float partialTick) {
            if (detonationAge >= 0) return 1;
            return Math.clamp(1 - (ticksLeft - partialTick) / COLLAPSE, 0, 1) * Mth.lerp(partialTick, fadeO, fade);
        }
        /** Ticks since the detonation, or -1 before it. */
        float sinceDetonation(float partialTick) { return detonationAge < 0 ? -1 : detonationAge + partialTick; }
        /** True for the large detonation (a small burst gets a dimmer flash and no shell). */
        boolean large() { return blastRadius != 0; }
    }

    private static final List<Event> EVENTS = new ArrayList<>();
    private static @Nullable ClientLevel level;

    private ReactorCollapse() {}

    // region Feed

    /** Payload handler (client thread). Payloads for another dimension than the one the player is in are dropped. */
    public static void accept(ReactorCollapsePayload payload) {
        ClientLevel current = Minecraft.getInstance().level;
        if (current == null || !current.dimension().identifier().equals(payload.dimension())) return;
        follow(current);
        Event event = event(payload.pos());
        event.skyRadius = payload.skyRadius();
        event.blastRadius = payload.blastRadius();
        event.diameter = Math.max(0.25F, payload.coreDiameter());
        event.stale = 0;
        if (payload.detonated()) detonate(event);
        else if (event.detonationAge < 0) {
            event.ticksLeft = payload.ticksLeft();
            event.fade = Math.max(event.fade, 1);
        }
    }

    /** Per client tick from a loaded reactor core: keeps its entry exact while the core is in view range. */
    static void local(ReactorCoreBlockEntity core) {
        if (!(core.getLevel() instanceof ClientLevel coreLevel) || coreLevel != Minecraft.getInstance().level) return;
        follow(coreLevel);
        if (core.detonationAge() >= 0) {
            Event event = find(core.getBlockPos());
            if (core.detonationAge() < 20 && (event == null || event.detonationAge < 0)) detonate(event == null ? event(core.getBlockPos()) : event);
            return;
        }
        float progress = progress(core, 0);
        if (progress <= 0) return;
        Event event = event(core.getBlockPos());
        event.ticksLeft = core.explosionCountdown();
        event.diameter = (float) Math.max(0.25, core.controller().coreDiameter());
        event.stale = 0;
        event.fade = 1;
    }

    private static void detonate(Event event) {
        if (event.detonationAge >= 0) return;
        event.detonationAge = 0;
        event.ticksLeft = 0;
        event.fade = event.fadeO = 1;
    }

    private static Event event(BlockPos pos) {
        Event event = find(pos);
        if (event == null) EVENTS.add(event = new Event(pos));
        return event;
    }

    private static @Nullable Event find(BlockPos pos) {
        for (Event event : EVENTS) if (event.pos.equals(pos)) return event;
        return null;
    }

    /** Entries belong to one level; joining another (or leaving the world) drops them. */
    private static void follow(@Nullable ClientLevel current) {
        if (current != level) {
            EVENTS.clear();
            level = current;
        }
    }

    /** Once per client tick. */
    static void tick() {
        var minecraft = Minecraft.getInstance();
        follow(minecraft.level);
        if (minecraft.level == null || minecraft.isPaused()) return;
        EVENTS.removeIf(event -> {
            event.fadeO = event.fade;
            if (event.detonationAge >= 0) return ++event.detonationAge > AFTERMATH;
            event.ticksLeft = Math.max(0, event.ticksLeft - 1);
            if (++event.stale > STALE) event.fade -= 1F / FADE;
            return event.fade <= 0;
        });
    }

    static boolean active() { return !EVENTS.isEmpty(); }

    // endregion
    // region Core

    /** A per-reactor phase for the convulsions and the shake. */
    public static float seed(BlockPos pos) { return (pos.hashCode() & 1023) * 0.37F; }

    /** The loaded core's collapse progress 0..1 from its own countdown (0 outside the collapse and once it detonated). */
    public static float progress(ReactorCoreBlockEntity core, float partialTick) {
        if (core.detonationAge() >= 0 || core.controller().snapshot().phase() != ReactorPhase.BEYOND_HOPE) return 0;
        int countdown = core.explosionCountdown();
        if (countdown < 0 || countdown > COLLAPSE) return 0;
        return Math.clamp(1 - (countdown - partialTick) / COLLAPSE, 0, 1);
    }

    /**
     * Core diameter factor during the collapse: it draws in to about 58 % (smoothstep), with irregular convulsions (three
     * incommensurate swells) that grow as it tightens. {@code time} in ticks.
     */
    public static float contraction(float progress, float time, float seed) {
        if (progress <= 0) return 1;
        float ease = progress * progress * (3 - 2 * progress);
        float pulse = 0.026F * Mth.sin(time * 0.31F + seed) + 0.018F * Mth.sin(time * 0.77F + seed * 2.3F) + 0.012F * Mth.sin(time * 1.93F + seed * 0.7F);
        return 1 - 0.42F * ease + pulse * (0.3F + progress * 1.4F) * progress;
    }

    // endregion
    // region Accessibility

    /** Vanilla's Distortion Effects slider (0..1). */
    static float distortionScale() { return (float) (double) Minecraft.getInstance().options.screenEffectScale().get(); }

    /** True when flashes must stay soft: vanilla's Hide Lightning Flashes or the client switch {@code reactorFlashes}. */
    static boolean gentle() { return Minecraft.getInstance().options.hideLightningFlash().get() || !ShaderSettings.reactorFlashes(); }

    // endregion
    // region Sky

    /**
     * What the sky shows for the strongest collapse in range this frame. {@code tint}: how far the sky and fog colours lean
     * toward the core's light ({@code r, g, b}); {@code glitch}: sky glitch strength; {@code flicker}: the current glitch
     * step's colour jolt (0 between jolts, always 0 when gentle); {@code flash}: white-out; {@code glow}: lingering
     * afterglow; {@code starDim}; {@code point}: the bright point on the sky in direction {@code (dx, dy, dz)};
     * {@code shell}: supernova shell progress (0 = none); {@code weight}: the distance weight.
     */
    public record Sky(float tint, float r, float g, float b, float glitch, float flicker, float flash, float glow, float starDim, float point,
            float dx, float dy, float dz, float shell, float weight, boolean gentle) {}

    /** Sky state for the camera, or null when no collapse reaches it. */
    public static @Nullable Sky sky(float partialTick) {
        if (EVENTS.isEmpty()) return null;
        var minecraft = Minecraft.getInstance();
        Vec3 eye = minecraft.gameRenderer.mainCamera().position();
        Event best = null;
        float bestScore = 0, bestWeight = 0;
        for (Event event : EVENTS) {
            float weight = skyWeight(event, eye);
            float score = weight * Math.max(event.progress(partialTick), event.detonationAge >= 0 ? 1 : 0);
            if (score > bestScore) { best = event; bestScore = score; bestWeight = weight; }
        }
        if (best == null) return null;
        boolean gentle = gentle();
        float w = bestWeight, c = best.progress(partialTick), since = best.sinceDetonation(partialTick);
        float time = (float) (minecraft.level == null ? 0 : minecraft.level.getGameTime() % 24000) + partialTick;
        // The core's light: the critical core's red-orange climbing to blue-white as it tightens (in step with the core,
        // blue-white from about fifteen seconds in).
        float blue = smooth(0.4F, 0.8F, c);
        float r = Mth.lerp(blue, 1.0F, 0.66F), g = Mth.lerp(blue, 0.46F, 0.8F), b = Mth.lerp(blue, 0.28F, 1.0F);
        float tint, glitch, flash = 0, glow = 0, shell = 0, point;
        float far = smooth(POINT_NEAR, POINT_FAR, (float) eye.distanceTo(best.centre));
        if (since < 0) {
            tint = 0.5F * (float) Math.pow(c, 1.6) * w;
            // The sky starts to glitch fifteen seconds into the collapse and is at full strength at the detonation.
            glitch = smooth(0.75F, 1F, c) * w;
            point = w * c * c * far;
        } else {
            float size = best.large() ? 1 : 0.3F;
            flash = flash(since, gentle) * flashPeak(w) * size;
            glow = afterglow(since) * w * size;
            shell = best.large() ? Math.clamp(since / 150F, 0, 1) : 0;
            float fadeGlitch = Math.max(0, 1 - since / 16F);
            glitch = fadeGlitch * w;
            tint = Math.max(0.5F * w * fadeGlitch, glow * 0.7F);
            // Gone with the glitch: the afterglow lights the sky broadly, so no dot lingers over the blast.
            point = w * fadeGlitch * far;
            // The afterglow cools from blue-white to a pale gold.
            float cool = Math.clamp(since / AFTERMATH, 0, 1);
            r = Mth.lerp(cool, 0.78F, 1.0F); g = Mth.lerp(cool, 0.86F, 0.78F); b = Mth.lerp(cool, 1.0F, 0.6F);
        }
        float flicker = gentle ? 0 : flicker(glitch, time, best.seed);
        Vec3 toward = best.centre.subtract(eye);
        double horizontal = Math.sqrt(toward.x * toward.x + toward.z * toward.z);
        // Pinned at least 3 degrees above the horizon, so a distant or buried core still lights the sky above it.
        double minY = horizontal * Math.tan(Math.toRadians(3));
        Vec3 dir = new Vec3(toward.x, Math.max(toward.y, minY), toward.z);
        dir = dir.lengthSqr() < 1.0E-6 ? new Vec3(0, 1, 0) : dir.normalize();
        // Close to straight above the core the horizontal direction flips with every step: settle on the zenith.
        if (horizontal < 16) dir = dir.lerp(new Vec3(0, 1, 0), 1 - horizontal / 16).normalize();
        float starDim = Math.clamp(Math.max(c * w, flash + glow), 0, 1);
        return new Sky(Math.clamp(tint, 0, 1), r, g, b, Math.clamp(glitch, 0, 1), flicker, Math.clamp(flash, 0, 1), Math.clamp(glow, 0, 1), starDim,
                point, (float) dir.x, (float) dir.y, (float) dir.z, shell, w, gentle);
    }

    /** Sky effect weight by distance: 1 at the core, fading (softly at first) to 0 at the sky radius. */
    static float skyWeight(Event event, Vec3 eye) {
        if (event.skyRadius <= 0) return 0;
        double distance = eye.distanceTo(event.centre);
        return (float) Math.pow(Math.clamp(1 - distance / event.skyRadius, 0, 1), 0.6);
    }

    /** Peak white-out by distance weight: full near the core, a soft wash at the edge of the radius. */
    static float flashPeak(float weight) { return weight <= 0 ? 0 : 0.25F + 0.75F * weight * weight; }

    /**
     * Detonation white-out over the ticks since it: a 4 tick rise, held 6 ticks, then a decay to a few percent over about
     * three seconds. Gentle: a 20 tick rise to at most 35 %, then the same decay.
     */
    static float flash(float since, boolean gentle) {
        int rise = gentle ? 20 : 4;
        float peak = gentle ? 0.35F : 1;
        if (since < rise) return peak * smooth(0, rise, since);
        if (since < rise + 6) return peak;
        return peak * (float) Math.exp(-(since - rise - 6) / 18.0);
    }

    /** The lingering glow after the flash: swells over the first two seconds, then fades out by the end of the aftermath. */
    static float afterglow(float since) {
        float swell = smooth(0, 40, since);
        return 0.85F * swell * (float) Math.exp(-since / 110.0) * (1 - smooth(AFTERMATH * 0.7F, AFTERMATH, since));
    }

    /**
     * Glitch jolts: the sky lurches in hue and brightness for a moment on random steps of a third of a second (never more
     * than three jolts a second), more often the stronger the glitch. Returns the jolt strength of the current step.
     */
    static float flicker(float glitch, float time, float seed) {
        if (glitch <= 0) return 0;
        int step = (int) Math.floor(time / 7F);
        float roll = hash(step * 12.9898F + seed);
        float within = (time - step * 7F) / 7F;
        // A jolt lasts the first half of its step.
        return roll < glitch * 0.55F && within < 0.5F ? glitch * (0.45F + 0.55F * hash(step * 78.233F + seed)) : 0;
    }

    private static float hash(float value) {
        float s = Mth.sin(value) * 43758.5453F;
        return s - (float) Math.floor(s);
    }

    static float smooth(float from, float to, float value) {
        float t = Math.clamp((value - from) / (to - from), 0F, 1F);
        return t * t * (3 - 2 * t);
    }

    // endregion
    // region Lens and shake

    /**
     * The collapse the lens shows this frame: the nearest event within {@link #LENS_RANGE} with a collapse or a fresh
     * detonation, its strength (0..1, scaled by Distortion Effects) and display radius.
     */
    record Lens(Vec3 centre, float radius, float strength, float shimmer, float ringRadius, float ring) {}

    static @Nullable Lens lens(Vec3 eye, float partialTick) {
        float scale = distortionScale();
        if (scale <= 0) return null;
        Lens best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Event event : EVENTS) {
            double distance = eye.distanceTo(event.centre);
            if (distance > LENS_RANGE || distance >= bestDistance) continue;
            float near = (float) Math.sqrt(1 - distance / LENS_RANGE);
            float since = event.sinceDetonation(partialTick);
            Lens lens;
            if (since < 0) {
                float c = event.progress(partialTick);
                if (c <= 0) continue;
                float radius = event.diameter / 2 * contraction(c, 0, 0);
                lens = new Lens(event.centre, radius, (float) Math.pow(c, 1.3) * near * scale, smooth(0.1F, 0.9F, c) * near * scale, 0, 0);
            } else {
                // A refraction ring rides the leading shock wave out for two seconds.
                if (since > 40) continue;
                float reach = 1 - (1 - since / 40) * (1 - since / 40);
                float radius = Math.max(8, event.blastRadius) * reach;
                lens = new Lens(event.centre, 0, 0, 0, radius, (1 - since / 40) * near * scale * (event.large() ? 1 : 0.4F));
            }
            best = lens;
            bestDistance = distance;
        }
        return best;
    }

    /** Camera hook: yaw and pitch offsets (degrees) for this frame, or null when nothing shakes the camera. */
    public static float @Nullable [] cameraShake(float partialTick) {
        if (EVENTS.isEmpty() || !ShaderSettings.reactorCameraShake()) return null;
        var minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.getCameraEntity() == null) return null;
        Vec3 eye = minecraft.getCameraEntity().getEyePosition(partialTick);
        float amplitude = 0, seed = 0;
        for (Event event : EVENTS) {
            double distance = eye.distanceTo(event.centre);
            float since = event.sinceDetonation(partialTick), shake;
            if (since < 0) {
                float near = (float) Math.clamp(1 - distance / SHAKE_RANGE, 0, 1);
                float c = event.progress(partialTick);
                shake = SHAKE_COLLAPSE * c * c * near * near;
            } else {
                double reach = Math.max(SHAKE_RANGE, event.blastRadius * 4.0);
                float near = (float) Math.clamp(1 - distance / reach, 0, 1);
                shake = SHAKE_JOLT * (event.large() ? 1 : 0.4F) * near * near * (float) Math.exp(-since / 14.0);
            }
            if (shake > amplitude) { amplitude = shake; seed = event.seed; }
        }
        amplitude *= distortionScale();
        if (amplitude < 0.002F) return null;
        float t = (float) (minecraft.level.getGameTime() % 100_000) + partialTick;
        // Incommensurate frequencies so the rumble never settles into a visible loop.
        float yaw = (Mth.sin(t * 1.21F + seed) + 0.45F * Mth.sin(t * 2.83F + seed * 3)) * amplitude * 0.6F;
        float pitch = (Mth.cos(t * 1.07F + seed * 2) + 0.45F * Mth.sin(t * 2.41F + seed)) * amplitude * 0.45F;
        return new float[]{yaw, pitch};
    }

    // endregion
}
