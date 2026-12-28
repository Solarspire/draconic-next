package net.solarspire.draconicnext.common.client.particle;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions.Kind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.data.AtlasIds;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The Draconic Next sheet particles ({@code docs/next/visuals.md}, section 5): camera-facing, full-bright quads from the
 * 8x8 sheet {@code textures/particle/particles.png} (row 0 orbs, row 1 sparks, row 2 dust, row 3 starbursts). They fly
 * through the world without collision; size is interpolated between ticks. One factory method dispatches on
 * {@link CustomParticleOptions#kind()}.
 */
public final class DEFxParticles {
    private static final Vec3 UP = new Vec3(0, 1, 0);

    private DEFxParticles() {}

    private static TextureAtlasSprite sheet() {
        return Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES).getSprite(DraconicNext.id("particles"));
    }

    /** Creates the particle for a non-custom {@link CustomParticleOptions} kind, or null for an unknown kind. */
    public static Particle create(CustomParticleOptions o, ClientLevel level, double x, double y, double z, double dx, double dy, double dz) {
        return switch (o.kind()) {
            case Kind.ENERGY -> new Energy(level, x, y, z, o);
            case Kind.ENERGY_CORE -> new EnergyCore(level, x, y, z, o);
            case Kind.LINE_INDICATOR -> new LineIndicator(level, x, y, z, dx, dy, dz, o);
            case Kind.PORTAL -> new Portal(level, x, y, z, o);
            case Kind.DRAGON_HEART -> new DragonHeart(level, x, y, z, o);
            case Kind.SOUL_EXTRACTION -> new SoulExtraction(level, x, y, z, o);
            case Kind.STAR_SPARK -> new StarSpark(level, x, y, z, dx, dy, dz, o);
            case Kind.AXE_SELECTION -> new AxeSelection(level, x, y, z);
            case Kind.PLASMA -> ShaderParticle.create(o, level, x, y, z, dx, dy, dz);
            default -> null;
        };
    }

    static float smootherstep(float t) {
        t = Math.clamp(t, 0, 1);
        return t * t * t * (t * (t * 6 - 15) + 10);
    }

    static float easeOut(float t) {
        float r = 1 - Math.clamp(t, 0, 1);
        return 1 - r * r * r;
    }

    /** Distance from {@code target} to the segment {@code from -> from + step}. */
    static double segmentDistance(Vec3 from, Vec3 step, Vec3 target) {
        double length2 = step.lengthSqr();
        if (length2 < 1.0E-12) return from.distanceTo(target);
        double t = Math.clamp(target.subtract(from).dot(step) / length2, 0, 1);
        return from.add(step.scale(t)).distanceTo(target);
    }

    /** Shared sheet particle: cell, size in sheet units (0.1 block half-extent each), tint and alpha. */
    private abstract static class Sheet extends SingleQuadParticle {
        protected float size, sizeO;
        protected int cellX, cellY;
        protected final Vec3 target;
        protected final float baseAlpha;
        protected final int framePhase;

        Sheet(ClientLevel level, double x, double y, double z, CustomParticleOptions o) {
            super(level, x, y, z, sheet());
            hasPhysics = false;
            gravity = 0;
            xd = yd = zd = 0;
            target = new Vec3(o.targetX(), o.targetY(), o.targetZ());
            int argb = o.argb();
            setColor(((argb >> 16) & 255) / 255F, ((argb >> 8) & 255) / 255F, (argb & 255) / 255F);
            baseAlpha = ((argb >>> 24) & 255) / 255F;
            alpha = baseAlpha;
            framePhase = random.nextInt(5);
            lifetime = 400;
        }
        /** Start of a tick: remember the previous position, size and roll for interpolation. */
        protected void beginTick() {
            xo = x; yo = y; zo = z;
            sizeO = size;
            oRoll = roll;
        }
        /** Steps through the five spark frames, two ticks each. */
        protected void sparkFrames() {
            cellY = 1;
            cellX = (framePhase + age / 2) % 5;
        }
        protected Vec3 position() { return new Vec3(x, y, z); }
        protected void moveBy(Vec3 step) { setPos(x + step.x, y + step.y, z + step.z); }
        protected void fade(float visibility) { alpha = baseAlpha * Math.clamp(visibility, 0, 1); }
        @Override public float getQuadSize(float partialTick) { return 0.1F * Mth.lerp(partialTick, sizeO, size); }
        @Override protected int getLightCoords(float partialTick) { return LightCoordsUtil.FULL_BRIGHT; }
        @Override protected SingleQuadParticle.Layer getLayer() { return DEParticleLayers.OVERLAY; }
        @Override protected float getU0() { return sprite.getU(cellX / 8F); }
        @Override protected float getU1() { return sprite.getU((cellX + 1) / 8F); }
        @Override protected float getV0() { return sprite.getV(cellY / 8F); }
        @Override protected float getV1() { return sprite.getV((cellY + 1) / 8F); }
    }

    /**
     * Energy (pylon and core transfer): launches slowly with a sideways kick, accelerates and steers onto its target,
     * steering harder the closer it gets so it never circles.
     */
    private static final class Energy extends Sheet {
        private final float fullSize;
        private Vec3 heading;
        private double speed = 0.12;

        Energy(ClientLevel level, double x, double y, double z, CustomParticleOptions o) {
            super(level, x, y, z, o);
            fullSize = o.scale() <= 0 ? 1 : o.scale();
            size = sizeO = fullSize * 0.4F;
            Vec3 kick = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).scale(0.35);
            Vec3 aim = target.subtract(position());
            heading = aim.lengthSqr() < 1.0E-9 ? UP : aim.normalize().add(kick).normalize();
            sparkFrames();
        }
        @Override public void tick() {
            beginTick();
            Vec3 toTarget = target.subtract(position());
            double distance = toTarget.length();
            if (distance <= speed || age++ >= lifetime) {
                remove();
                return;
            }
            sparkFrames();
            double steer = 0.35 + 0.65 * Math.clamp(1 - distance / 3, 0, 1);
            Vec3 blended = heading.scale(1 - steer).add(toTarget.scale(steer / distance));
            heading = blended.lengthSqr() < 1.0E-9 ? toTarget.scale(1 / distance) : blended.normalize();
            speed = Math.min(0.7, speed * 1.12);
            moveBy(heading.scale(Math.min(speed, distance)));
            float grow = Math.min(1, age / 4F);
            size = fullSize * (0.4F + 0.6F * grow) * (float) Math.min(1, distance / 1.5);
        }
    }

    /**
     * Energy core stabilizer streams. Data packs {@code phase << 2 | large << 1 | toCore}. Streams into the core aim at a
     * point circling the core centre around the stream axis; streams out run into the stabilizer and slow down on arrival.
     */
    private static final class EnergyCore extends Sheet {
        private final boolean toCore, large;
        private final double phase;
        private final Direction.Axis axis;

        EnergyCore(ClientLevel level, double x, double y, double z, CustomParticleOptions o) {
            super(level, x, y, z, o);
            toCore = (o.data() & 1) != 0;
            large = (o.data() & 2) != 0;
            phase = (o.data() >> 2) / 100D;
            lifetime = 70;
            size = sizeO = large ? 1.8F : 1F;
            Vec3 dir = target.subtract(position());
            axis = Direction.getApproximateNearest(dir.x, dir.y, dir.z).getAxis();
            sparkFrames();
        }
        private Vec3 aim() {
            if (!toCore) return target;
            double angle = phase + level.getGameTime() * 0.09, radius = large ? 1.4 : 0.3;
            double a = Math.cos(angle) * radius, b = Math.sin(angle) * radius;
            return switch (axis) {
                case X -> target.add(0, a, b);
                case Y -> target.add(a, 0, b);
                case Z -> target.add(a, b, 0);
            };
        }
        @Override public void tick() {
            beginTick();
            Vec3 aim = aim(), toAim = aim.subtract(position());
            double distance = toAim.length();
            double speed = toCore ? 0.35 * Math.min(1, (age + 1) / 5D) : Math.min(0.2, 0.05 + distance * 0.25);
            if (distance <= Math.max(speed, toCore ? 0.25 : 0.1) || age++ >= lifetime) {
                remove();
                return;
            }
            sparkFrames();
            moveBy(toAim.scale(Math.min(speed, distance) / distance));
            fade((float) (distance / 0.6));
        }
    }

    /** Line indicator: a dot that drifts to rest, popping in and then shrinking away (sheet cell 0, 0). */
    private static final class LineIndicator extends Sheet {
        private final float fullSize;

        LineIndicator(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, CustomParticleOptions o) {
            super(level, x, y, z, o);
            xd = dx; yd = dy; zd = dz;
            lifetime = o.life() > 0 ? o.life() : 60;
            fullSize = o.scale() <= 0 ? 1 : o.scale();
            size = sizeO = 0;
        }
        @Override public void tick() {
            beginTick();
            if (age++ >= lifetime) {
                remove();
                return;
            }
            setPos(x + xd, y + yd, z + zd);
            xd *= 0.9; yd *= 0.9; zd *= 0.9;
            float t = (float) age / lifetime;
            size = fullSize * Math.min(1, t / 0.06F) * (float) Math.pow(1 - t, 1.5);
            fade((1 - t) / 0.2F);
        }
    }

    /** Portal: a ring easing along a smootherstep path to its target, swelling and shrinking on the way. */
    private static final class Portal extends Sheet {
        private final Vec3 start;
        private final float fullSize;
        private final int duration;

        Portal(ClientLevel level, double x, double y, double z, CustomParticleOptions o) {
            super(level, x, y, z, o);
            start = position();
            duration = 24 + random.nextInt(17);
            setColor(1, 1, 1);
            var player = Minecraft.getInstance().player;
            float viewer = player == null ? 0 : (float) player.position().distanceTo(start);
            fullSize = (0.08F + viewer * 0.006F) * (1 + 1.5F * random.nextFloat());
            size = sizeO = 0;
            alpha = 0.9F;
            cellX = 6;
            cellY = 0;
            roll = random.nextFloat() * Mth.TWO_PI;
        }
        // Drawn through the portal's own surface: the star falls into the portal, away from the viewer, so it seems to
        // stream in towards the middle of the opening (perspective) while it shrinks and fades.
        @Override protected SingleQuadParticle.Layer getLayer() { return DEParticleLayers.THROUGH; }
        @Override public void tick() {
            beginTick();
            age++;
            float p = Math.min(1, (float) age / duration);
            Vec3 at = start.lerp(target, p * p);
            setPos(at.x, at.y, at.z);
            size = fullSize * Math.min(1, age / 3F) * (1 - p);
            alpha = 0.9F * (1 - p * p);
            roll += 0.05F;
            if (p >= 1) remove();
        }
    }

    /**
     * Dragon heart: approaches its target exponentially (9 % of the remaining distance per tick, at least 0.03 blocks)
     * while swirling around the target's vertical axis; the swirl dies down as it arrives.
     */
    private static final class DragonHeart extends Sheet {
        private final double startDistance;

        DragonHeart(ClientLevel level, double x, double y, double z, CustomParticleOptions o) {
            super(level, x, y, z, o);
            startDistance = Math.max(1.0E-6, position().distanceTo(target));
            lifetime = 300;
            size = sizeO = 1.2F;
            alpha = 0;
        }
        @Override public void tick() {
            beginTick();
            Vec3 relative = position().subtract(target);
            double remaining = relative.length();
            if (remaining < 0.08 || age++ >= lifetime) {
                remove();
                return;
            }
            double fraction = Math.min(1, remaining / startDistance);
            double step = Math.min(remaining, Math.max(0.03, remaining * 0.09));
            relative = relative.scale((remaining - step) / remaining);
            double swirl = 0.15 * fraction, cos = Math.cos(swirl), sin = Math.sin(swirl);
            relative = new Vec3(relative.x * cos - relative.z * sin, relative.y, relative.x * sin + relative.z * cos);
            setPos(target.x + relative.x, target.y + relative.y, target.z + relative.z);
            size = (float) (0.4 + 0.8 * fraction);
            fade(age / 5F);
        }
    }

    /**
     * Soul extraction: dark dust that bursts out, then is pulled into the manipulator while swirling sideways. The
     * {@code data} cluster size adds that many extra motes on the first tick.
     */
    private static final class SoulExtraction extends Sheet {
        private int cluster;
        private final int colour;

        SoulExtraction(ClientLevel level, double x, double y, double z, CustomParticleOptions o) {
            super(level, x, y, z, o);
            colour = o.argb();
            cluster = o.data();
            lifetime = 200;
            size = sizeO = 2.4F;
            cellY = 2;
            cellX = framePhase;
            Vec3 burst = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian());
            burst = burst.lengthSqr() < 1.0E-9 ? UP : burst.normalize();
            xd = burst.x * 0.2;
            yd = burst.y * 0.2 + 0.05;
            zd = burst.z * 0.2;
            roll = random.nextFloat() * Mth.TWO_PI;
        }
        @Override public void tick() {
            for (; cluster > 0; cluster--) {
                Minecraft.getInstance().particleEngine.add(new SoulExtraction(level, x, y, z,
                        CustomParticleOptions.effect(Kind.SOUL_EXTRACTION, colour, 1, target, 0)));
            }
            beginTick();
            Vec3 here = position(), toTarget = target.subtract(here);
            double distance = toTarget.length();
            if (distance < 0.35 || age++ >= lifetime) {
                remove();
                return;
            }
            Vec3 dir = toTarget.scale(1 / distance);
            double pull = Math.min(0.14, 0.02 + 0.015 * distance);
            // The swirl fades out within 4 blocks so the motes spiral in rather than orbit.
            Vec3 side = dir.cross(UP);
            side = side.lengthSqr() < 1.0E-6 ? Vec3.ZERO : side.normalize().scale(0.035 * Math.min(1, distance / 4));
            xd = xd * 0.9 + dir.x * pull + side.x;
            yd = yd * 0.9 + dir.y * pull + side.y;
            zd = zd * 0.9 + dir.z * pull + side.z;
            Vec3 step = new Vec3(xd, yd, zd);
            if (segmentDistance(here, step, target) < 0.35) {
                remove();
                return;
            }
            moveBy(step);
            cellX = (framePhase + age / 3) % 5;
            roll += 0.12F;
            size = 2.4F * (float) Math.min(1, distance / 1.5);
        }
    }

    /**
     * Star spark (entity detector): drifts with {@code (dx, dy, dz)}, vertical acceleration {@code gravity} (positive
     * rises), drag {@code data / 1000}; plays the starburst frames over its life and eases to the burn-out size
     * {@code targetX} at the end.
     */
    private static final class StarSpark extends Sheet {
        private final float baseSize, burnout, drag, lift;

        StarSpark(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, CustomParticleOptions o) {
            super(level, x, y, z, o);
            xd = dx; yd = dy; zd = dz;
            baseSize = o.scale();
            lifetime = Math.max(1, o.life());
            burnout = o.targetX() <= 0 ? 0.5F : (float) o.targetX();
            drag = Math.clamp(o.data() / 1000F, 0, 1);
            lift = o.gravity();
            size = sizeO = 0;
            cellY = 3;
        }
        @Override public void tick() {
            beginTick();
            if (age++ >= lifetime) {
                remove();
                return;
            }
            yd += lift;
            xd *= 1 - drag; yd *= 1 - drag; zd *= 1 - drag;
            setPos(x + xd, y + yd, z + zd);
            float t = (float) age / lifetime;
            cellX = Math.min(7, (int) (t * 8));
            if (t < 0.15F) size = baseSize * easeOut(t / 0.15F);
            else if (t < 0.7F) size = baseSize;
            else size = Mth.lerp(smootherstep((t - 0.7F) / 0.3F), baseSize, burnout);
            fade((1 - t) / 0.1F);
        }
    }

    /** Axe selection: the selected block's sprite rising slowly, growing (ease-out) and fading, drawn over the world. */
    private static final class AxeSelection extends SingleQuadParticle {
        private float sizeO;

        AxeSelection(ClientLevel level, double x, double y, double z) {
            super(level, x, y, z, blockSprite(level, x, y, z));
            hasPhysics = false;
            lifetime = 36;
            quadSize = sizeO = 0.12F;
            alpha = 1;
        }
        private static TextureAtlasSprite blockSprite(ClientLevel level, double x, double y, double z) {
            BlockPos pos = BlockPos.containing(x, y, z);
            BlockState state = level.getBlockState(pos);
            return Minecraft.getInstance().getModelManager().getBlockStateModelSet().getParticleMaterial(state).sprite();
        }
        @Override public void tick() {
            xo = x; yo = y; zo = z;
            sizeO = quadSize;
            if (age++ >= lifetime) {
                remove();
                return;
            }
            setPos(x, y + 0.004, z);
            float t = (float) age / lifetime;
            quadSize = 0.12F + 0.4F * easeOut(t);
            alpha = (1 - t) * (1 - t);
        }
        @Override public float getQuadSize(float partialTick) { return Mth.lerp(partialTick, sizeO, quadSize); }
        @Override protected int getLightCoords(float partialTick) { return LightCoordsUtil.FULL_BRIGHT; }
        @Override protected SingleQuadParticle.Layer getLayer() { return DEParticleLayers.OVERLAY_BLOCKS; }
    }
}
