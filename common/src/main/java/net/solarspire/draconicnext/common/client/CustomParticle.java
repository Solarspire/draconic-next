package net.solarspire.draconicnext.common.client;

import net.solarspire.draconicnext.common.client.particle.DEParticleLayers;
import net.solarspire.draconicnext.common.client.particle.DEFxParticles;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import java.util.List;

/**
 * The particle generator's particle ({@code docs/next/visuals.md}, section 5): visible for {@code life} ticks, then
 * fading for {@code fade} ticks. Gravity is integrated at the half step with 1 % drag per tick; with collision on it
 * bounces off blocks. It blooms in at spawn and shrinks while it fades; the starburst texture twinkles.
 */
public final class CustomParticle extends SingleQuadParticle {
    private static final double DRAG = 0.99, RESTITUTION = 0.35, LANDING_FRICTION = 0.75;
    private final int texture, life, fade;
    private final float baseAlpha, baseSize, twinkle;
    private float size, sizeO;

    public CustomParticle(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, CustomParticleOptions options, SpriteSet sprites) {
        super(level, x, y, z, sprites.first());
        texture = options.texture();
        life = options.life();
        fade = options.fade();
        lifetime = Math.max(1, life + fade);
        gravity = options.gravity();
        hasPhysics = options.collision();
        xd = dx; yd = dy; zd = dz;
        baseSize = options.scale() * .1F;
        setColor(((options.argb() >> 16) & 255) / 255F, ((options.argb() >> 8) & 255) / 255F, (options.argb() & 255) / 255F);
        baseAlpha = ((options.argb() >>> 24) & 255) / 255F;
        twinkle = random.nextFloat() * Mth.TWO_PI;
        size = sizeO = baseSize * bloom(0);
        setAlpha(baseAlpha);
    }

    /** Size factor: 50 % to 100 % over the first quarter of the visible life (at most 4 ticks), then 100 %. */
    private float bloom(int age) {
        float ticks = Math.max(1, Math.min(4, life / 4F));
        return 0.5F + 0.5F * Math.clamp(age / ticks, 0, 1);
    }

    @Override public void tick() {
        xo = x; yo = y; zo = z;
        sizeO = size;
        if (age++ >= lifetime) {
            remove();
            return;
        }
        double g = gravity;
        travel(xd, yd - g * 0.5, zd);
        yd -= g;
        xd *= DRAG; yd *= DRAG; zd *= DRAG;

        float fading = fade <= 0 || age <= life ? 0 : Math.clamp((age - life) / (float) fade, 0, 1);
        float falloff = 1 - fading * fading * (3 - 2 * fading);
        size = baseSize * bloom(age) * (1 - 0.4F * fading);
        float sparkle = texture == 4 ? 0.85F + 0.15F * Mth.sin(age * 0.9F + twinkle) : 1;
        setAlpha(baseAlpha * falloff * sparkle);
    }

    /** Moves by the requested step, colliding with blocks when physics is on; blocked axes bounce back. */
    private void travel(double dx, double dy, double dz) {
        double mx = dx, my = dy, mz = dz;
        if (hasPhysics && (dx != 0 || dy != 0 || dz != 0) && dx * dx + dy * dy + dz * dz < 10_000) {
            Vec3 allowed = Entity.collideBoundingBox(CollisionContext.positionContext(y), new Vec3(dx, dy, dz), getBoundingBox(), level, List.of());
            mx = allowed.x; my = allowed.y; mz = allowed.z;
        }
        if (mx != 0 || my != 0 || mz != 0) {
            setBoundingBox(getBoundingBox().move(mx, my, mz));
            setLocationFromBoundingbox();
        }
        if (!hasPhysics) return;
        if (Math.abs(my - dy) > 1.0E-7) {
            boolean landed = dy < 0;
            yd = -yd * RESTITUTION;
            if (Math.abs(yd) < 0.01) yd = 0;
            if (landed) { xd *= LANDING_FRICTION; zd *= LANDING_FRICTION; }
        }
        if (Math.abs(mx - dx) > 1.0E-7) xd = -xd * RESTITUTION;
        if (Math.abs(mz - dz) > 1.0E-7) zd = -zd * RESTITUTION;
    }

    @Override public float getQuadSize(float partialTick) { return Mth.lerp(partialTick, sizeO, size); }
    /** Drawn over the world and not darkened by world light, like the other DE particles. */
    @Override protected Layer getLayer() { return DEParticleLayers.OVERLAY; }
    @Override protected int getLightCoords(float partialTick) { return LightCoordsUtil.FULL_BRIGHT; }
    @Override protected float getU0() { return sprite.getU0() + (sprite.getU1() - sprite.getU0()) * (texture % 4) / 4; }
    @Override protected float getU1() { return getU0() + (sprite.getU1() - sprite.getU0()) / 4; }
    @Override protected float getV0() { return sprite.getV0() + (sprite.getV1() - sprite.getV0()) * (texture / 4) / 4; }
    @Override protected float getV1() { return getV0() + (sprite.getV1() - sprite.getV0()) / 4; }

    public static ParticleProvider<CustomParticleOptions> provider(SpriteSet sprites) {
        return (options, level, x, y, z, dx, dy, dz, random) -> options.kind() == CustomParticleOptions.Kind.CUSTOM
                ? new CustomParticle(level, x, y, z, dx, dy, dz, options, sprites)
                : DEFxParticles.create(options, level, x, y, z, dx, dy, dz);
    }
}
