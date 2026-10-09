package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.common.client.particle.DEParticleLayers;
import net.solarspire.draconicnext.common.guardian.ChaosCrystalShatter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;

/**
 * Debris thrown off the chaos crystal during the Devourer hand-off, drawn
 * from the DE particle sheet in the crystal's palette. Dust is dark, lit by the world and depth tested; glints and
 * venting energy are fullbright and drawn over geometry.
 */
final class ChaosDebrisParticle extends SingleQuadParticle {
    private final int variant;
    private final float startScale;
    private final float flickerPhase;
    private float scale;
    private int cellX, cellY;

    private ChaosDebrisParticle(ClientLevel level, Vec3 pos, Vec3 motion, int variant, TextureAtlasSprite sprite) {
        super(level, pos.x, pos.y, pos.z, sprite);
        this.variant = variant;
        this.flickerPhase = random.nextFloat() * 10F;
        hasPhysics = false;
        gravity = 0;
        xd = motion.x;
        yd = motion.y;
        zd = motion.z;
        switch (variant) {
            case ChaosCrystalShatter.DEBRIS_DUST -> {
                // The crystal body: black shot through with violet, barely lit.
                cellX = 1;
                cellY = 0;
                lifetime = 45 + random.nextInt(45);
                float shade = 0.10F + random.nextFloat() * 0.18F;
                setColor(Math.min(1F, shade * 1.4F), shade * 0.35F, Math.min(1F, shade * 2.0F));
                startScale = 1.4F + random.nextFloat() * 2.6F;
            }
            case ChaosCrystalShatter.DEBRIS_GLINT -> {
                // Fracture faces catching light: small, bright, short lived.
                cellX = random.nextInt(5);
                cellY = 1;
                lifetime = 12 + random.nextInt(18);
                if (random.nextInt(3) == 0) setColor(0.95F, 0.86F, 1.0F);
                else setColor(0.78F, 0.16F, 1.0F);
                startScale = 0.9F + random.nextFloat() * 1.3F;
            }
            default -> {
                // Contained chaos energy venting: soft glow, drifts, outlives the debris.
                cellX = 0;
                cellY = 0;
                lifetime = 30 + random.nextInt(50);
                setColor(0.62F, 0.08F, 1.0F);
                startScale = 2.2F + random.nextFloat() * 3.4F;
            }
        }
        scale = startScale;
        alpha = 1F;
    }

    static void spawn(Vec3 pos, Vec3 motion, int variant) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        mc.particleEngine.add(new ChaosDebrisParticle(mc.level, pos, motion, variant, GuardianBeamParticle.sheet()));
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime) {
            remove();
            return;
        }
        float life = age / (float) lifetime;
        switch (variant) {
            case ChaosCrystalShatter.DEBRIS_DUST -> {
                // Thrown out hard, dragged down: reads as mass rather than light.
                xd *= 0.955D;
                yd = yd * 0.955D - 0.022D;
                zd *= 0.955D;
                scale = startScale * (1F - life * 0.35F);
                alpha = life < 0.7F ? 1F : (1F - life) / 0.3F;
            }
            case ChaosCrystalShatter.DEBRIS_GLINT -> {
                // Almost no drag: they streak away and wink out with a hard flicker.
                xd *= 0.99D;
                yd = yd * 0.99D - 0.005D;
                zd *= 0.99D;
                float flicker = 0.45F + 0.55F * Math.abs((float) Math.sin((age + flickerPhase) * 1.1F));
                scale = startScale * flicker;
                alpha = (1F - life) * flicker;
            }
            default -> {
                // Loses momentum fast and swells as it dissipates.
                xd *= 0.90D;
                yd = yd * 0.90D + 0.004D;
                zd *= 0.90D;
                scale = startScale * (1F + life * 1.4F);
                alpha = (1F - life) * 0.85F;
            }
        }
        setPos(x + xd, y + yd, z + zd);
    }

    @Override public float getQuadSize(float partialTick) { return 0.1F * scale; }

    @Override
    protected int getLightCoords(float partialTick) {
        return variant == ChaosCrystalShatter.DEBRIS_DUST ? super.getLightCoords(partialTick) : LightCoordsUtil.FULL_BRIGHT;
    }

    @Override
    protected Layer getLayer() {
        return variant == ChaosCrystalShatter.DEBRIS_DUST ? DEParticleLayers.DEPTH : DEParticleLayers.OVERLAY;
    }

    @Override protected float getU0() { return sprite.getU(cellX / 8F); }
    @Override protected float getU1() { return sprite.getU((cellX + 1) / 8F); }
    @Override protected float getV0() { return sprite.getV(cellY / 8F); }
    @Override protected float getV1() { return sprite.getV((cellY + 1) / 8F); }
}
