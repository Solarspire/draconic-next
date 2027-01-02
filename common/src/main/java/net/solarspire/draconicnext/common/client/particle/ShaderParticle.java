package net.solarspire.draconicnext.common.client.particle;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.ShaderSettings;
import net.solarspire.draconicnext.common.guardian.client.GuardianRenderTypes;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions.Plasma;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.data.AtlasIds;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Shader particles ({@code docs/next/visuals.md} section 10, {@link CustomParticleOptions#plasma}): plasma embers, plasma
 * sparks and smoke drawn procedurally by {@code shaders/core/de_particle.fsh} on one quad each. The quad's UV, colour and
 * light slots carry the shader inputs instead of sprite coordinates (see {@code de_particle.vsh}): the corner signs, the
 * particle's own clock, a seed, the life fraction, the kind, heat, inner glow and the world light at the particle.
 * <p>
 * With shaders off ({@link ShaderSettings#useShaders}) the same motion draws sheet sprites instead: an additive orb or
 * spark tinted by heat, or a dark alpha-blended dust puff.
 */
public final class ShaderParticle extends SingleQuadParticle {
    /** Additive layers would hide smoke; one premultiplied layer carries all three kinds. */
    static final SingleQuadParticle.Layer LAYER = new SingleQuadParticle.Layer(true, TextureAtlas.LOCATION_PARTICLES, DEShaders.SHADER_PARTICLE);
    /** The particle clock wraps after this many ticks (the shader patterns never repeat within a lifetime). */
    private static final int CLOCK_WRAP = 1200;

    private final int kind, seed;
    private final float heat, glow, baseSize, phase, spin, baseAlpha;
    private final boolean infall;
    /** Asked every frame: a shader pack can be switched on while the particle lives. */
    private boolean shader;
    private final double targetX, targetY, targetZ;
    private float size, sizeO, partialTick;
    private int worldLight = LightCoordsUtil.FULL_SKY;

    private ShaderParticle(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, CustomParticleOptions options) {
        super(level, x, y, z, Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES).getSprite(DraconicNext.id("particles")));
        int data = options.data();
        kind = Math.clamp(data & 15, 0, Plasma.COUNT - 1);
        heat = ((data >> 4) & 255) / 255F;
        glow = ((data >> 12) & 127) / 127F;
        int argb = options.argb();
        setColor(((argb >> 16) & 255) / 255F, ((argb >> 8) & 255) / 255F, (argb & 255) / 255F);
        baseAlpha = ((argb >>> 24) & 255) / 255F;
        xd = dx;
        yd = dy;
        zd = dz;
        gravity = 0;
        infall = (data & CustomParticleOptions.PLASMA_INFALL) != 0;
        targetX = options.targetX();
        targetY = options.targetY();
        targetZ = options.targetZ();
        hasPhysics = kind == Plasma.SPARK && !infall;
        setSize(0.05F, 0.05F);
        float scale = options.scale() <= 0 ? 1 : options.scale();
        float jitter = 0.8F + 0.4F * random.nextFloat();
        seed = random.nextInt(256);
        phase = random.nextFloat() * Mth.TWO_PI;
        spin = (random.nextFloat() - 0.5F) * 0.06F;
        switch (kind) {
            case Plasma.EMBER -> {
                lifetime = 24 + random.nextInt(30);
                baseSize = 0.24F * scale * jitter;
            }
            case Plasma.SPARK -> {
                lifetime = 10 + random.nextInt(14);
                baseSize = 0.11F * scale * jitter;
            }
            default -> {
                lifetime = 50 + random.nextInt(50);
                baseSize = 0.55F * scale * jitter;
                roll = oRoll = random.nextFloat() * Mth.TWO_PI;
            }
        }
        if (options.life() > 0) lifetime = options.life();
        updateShape();
        sizeO = size;
        sampleLight();
    }

    /** Factory for {@link CustomParticleOptions.Kind#PLASMA}. */
    static ShaderParticle create(CustomParticleOptions options, ClientLevel level, double x, double y, double z, double dx, double dy, double dz) {
        return new ShaderParticle(level, x, y, z, dx, dy, dz, options);
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        oRoll = roll;
        sizeO = size;
        if (age++ >= lifetime) {
            remove();
            return;
        }
        if (infall) {
            fall();
            updateShape();
            return;
        }
        // Embers rise and curl quickly, smoke billows up and drifts lazily, sparks fly ballistic and land.
        double curl = phase + age * (kind == Plasma.EMBER ? 0.35 : 0.12);
        switch (kind) {
            case Plasma.EMBER -> {
                xd = xd * 0.93 + Math.cos(curl) * 0.006;
                yd = yd * 0.93 + 0.0035;
                zd = zd * 0.93 + Math.sin(curl) * 0.006;
            }
            case Plasma.SPARK -> {
                xd *= 0.96;
                yd = yd * 0.96 - 0.025;
                zd *= 0.96;
                if (onGround) {
                    xd *= 0.6;
                    zd *= 0.6;
                }
            }
            default -> {
                xd = xd * 0.95 + Math.cos(curl) * 0.003;
                yd = yd * 0.95 + 0.0025;
                zd = zd * 0.95 + Math.sin(curl) * 0.003;
                roll += spin;
            }
        }
        move(xd, yd, zd);
        updateShape();
        if ((age & 3) == 0) sampleLight();
    }

    /** Infall: swirl decays slowly while the pull toward the target grows as it closes in; arriving burns it out. */
    private void fall() {
        double dx = targetX - x, dy = targetY - y, dz = targetZ - z;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double speed = Math.sqrt(xd * xd + yd * yd + zd * zd);
        if (distance < 0.3 || distance < speed) {
            remove();
            return;
        }
        double pull = (0.01 + 0.06 / Math.max(0.6, distance)) / distance;
        xd = xd * 0.975 + dx * pull;
        yd = yd * 0.975 + dy * pull;
        zd = zd * 0.975 + dz * pull;
        setPos(x + xd, y + yd, z + zd);
    }

    private float life() { return Math.min(1F, (float) age / lifetime); }

    /** Size and fade for the current age. */
    private void updateShape() {
        float t = life();
        switch (kind) {
            case Plasma.EMBER -> {
                size = baseSize * Math.min(1F, age / 3F) * (1 - 0.5F * smooth(0.6F, 1F, t));
                alpha = baseAlpha * (1 - smooth(0.75F, 1F, t));
            }
            case Plasma.SPARK -> {
                size = baseSize;
                alpha = baseAlpha * (1 - smooth(0.7F, 1F, t));
            }
            default -> {
                size = baseSize * (0.35F + 0.65F * DEFxParticles.easeOut(Math.min(1F, t * 1.6F))) * (1 + 0.5F * t);
                alpha = baseAlpha * Math.min(1F, t / 0.12F) * (1 - smooth(0.55F, 1F, t));
            }
        }
    }

    private static float smooth(float from, float to, float value) {
        float t = Mth.clamp((value - from) / (to - from), 0F, 1F);
        return t * t * (3 - 2 * t);
    }

    private void sampleLight() { worldLight = super.getLightCoords(0); }

    @Override
    public void extract(QuadParticleRenderState state, Camera camera, float partialTickTime) {
        shader = ShaderSettings.useShaders();
        partialTick = partialTickTime;
        Quaternionf rotation = new Quaternionf(camera.rotation());
        Vec3 eye = camera.position();
        float px = (float) (Mth.lerp(partialTickTime, xo, x) - eye.x());
        float py = (float) (Mth.lerp(partialTickTime, yo, y) - eye.y());
        float pz = (float) (Mth.lerp(partialTickTime, zo, z) - eye.z());
        if (kind == Plasma.SPARK) {
            // Streak along the velocity as seen on screen.
            Vector3f right = new Vector3f(1, 0, 0).rotate(rotation), up = new Vector3f(0, 1, 0).rotate(rotation);
            float along = (float) (xd * right.x + yd * right.y + zd * right.z), lift = (float) (xd * up.x + yd * up.y + zd * up.z);
            if (along * along + lift * lift > 1.0E-8F) rotation.rotateZ((float) Math.atan2(lift, along));
        } else {
            float turn = Mth.lerp(partialTickTime, oRoll, roll);
            if (turn != 0) rotation.rotateZ(turn);
            if (kind == Plasma.SMOKE && shader) {
                // Pull big puffs half their size toward the camera so blocks and the ground cut them less sharply.
                float distance = (float) Math.sqrt(px * px + py * py + pz * pz);
                if (distance > 1.0E-3F) {
                    float pull = Math.max(0, Math.min(getQuadSize(partialTickTime) * 0.5F, Math.min(distance * 0.5F, distance - 1F))) / distance;
                    px -= px * pull;
                    py -= py * pull;
                    pz -= pz * pull;
                }
            }
        }
        extractRotatedQuad(state, rotation, px, py, pz, partialTickTime);
    }

    @Override public float getQuadSize(float partialTickTime) { return Mth.lerp(partialTickTime, sizeO, size); }

    @Override
    protected SingleQuadParticle.Layer getLayer() {
        if (shader) return LAYER;
        return kind == Plasma.SMOKE ? DEParticleLayers.DEPTH : GuardianRenderTypes.ADDITIVE_PARTICLES;
    }

    // region Vertex data
    // Shader: UV0 = (+-(1 + clock), +-(1 + seed + life)); vanilla emits (u1, v1), (u1, v0), (u0, v0), (u0, v1) for the
    // corners (+1, -1), (+1, +1), (-1, +1), (-1, -1), so u0/v1 carry the negative signs.
    private float clock() { return (Math.floorMod(age, CLOCK_WRAP) + partialTick) / 20F; }
    private float lifeSeed() { return 1 + seed + Math.min(0.999F, (age + partialTick) / lifetime); }

    @Override protected float getU0() { return shader ? -(1 + clock()) : cellU(0); }
    @Override protected float getU1() { return shader ? 1 + clock() : cellU(1); }
    @Override protected float getV0() { return shader ? lifeSeed() : cellV(0); }
    @Override protected float getV1() { return shader ? -lifeSeed() : cellV(1); }

    /** Sheet cell: row 0 orb, row 1 spark frames, row 2 dust frames. */
    private float cellU(int edge) {
        int column = kind == Plasma.EMBER ? 0 : (seed + age / 2) % 5;
        return sprite.getU((column + edge) / 8F);
    }

    private float cellV(int edge) { return sprite.getV((kind + edge) / 8F); }

    @Override
    protected int getLightCoords(float partialTickTime) {
        if (!shader) return kind == Plasma.SMOKE ? worldLight : LightCoordsUtil.FULL_BRIGHT;
        int low = kind | LightCoordsUtil.block(worldLight) << 4 | LightCoordsUtil.sky(worldLight) << 8;
        int high = Math.round(heat * 255) | Math.round(glow * 127) << 8;
        return low | high << 16;
    }

    @Override
    protected void extractRotatedQuad(QuadParticleRenderState state, Quaternionf rotation, float x, float y, float z, float partialTickTime) {
        if (shader) {
            super.extractRotatedQuad(state, rotation, x, y, z, partialTickTime);
            return;
        }
        // Fallback sprites: heat tints embers and sparks (blue, violet, orange); smoke stays a dark grey.
        float r = rCol, g = gCol, b = bCol;
        if (kind == Plasma.SMOKE) setColor(r * 0.16F, g * 0.15F, b * 0.14F);
        else setColor(r * heatRed(), g * heatGreen(), b * heatBlue());
        super.extractRotatedQuad(state, rotation, x, y, z, partialTickTime);
        setColor(r, g, b);
    }

    private float heatRed() { return heat < 0.5F ? Mth.lerp(heat * 2, 0.3F, 0.78F) : Mth.lerp(heat * 2 - 1, 0.78F, 1F); }
    private float heatGreen() { return heat < 0.5F ? Mth.lerp(heat * 2, 0.72F, 0.62F) : Mth.lerp(heat * 2 - 1, 0.62F, 0.5F); }
    private float heatBlue() { return heat < 0.5F ? 1F : Mth.lerp(heat * 2 - 1, 1F, 0.15F); }
    // endregion
}
