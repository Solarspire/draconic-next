package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * One glow of the siphon laser: a short lived, stationary, additive billboard. The laser lays a line of these between
 * the guardian's head and the beam's end every tick. Power 0.5..1 is the beam's heat (deep crimson swelling and paling
 * toward hot pink); above 1 is the lance flash (wide and white-violet). Uses the soft glow cell of the DE particle sheet.
 */
final class GuardianBeamParticle extends SingleQuadParticle {
    static final Identifier SHEET = DraconicNext.id("particles");
    private static final double SPACING = 1.5D;
    private final float size;

    private GuardianBeamParticle(ClientLevel level, double x, double y, double z, float power, TextureAtlasSprite sprite) {
        super(level, x, y, z, sprite);
        xd = yd = zd = 0;
        gravity = 0;
        hasPhysics = false;
        lifetime = 2 + random.nextInt(2);
        if (power > 1F) {
            setColor(0.95F, 0.8F, 1F);
            size = 1.2F;
        } else {
            float heat = Mth.clamp((power - 0.5F) * 2F, 0F, 1F);
            setColor(0.8F + 0.2F * heat, 0.05F + 0.45F * heat, 0.15F + 0.4F * heat);
            size = 0.35F + 0.45F * heat;
        }
        alpha = 1F;
        quadSize = size * 0.5F;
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
        quadSize = size * (0.5F + 0.5F * Math.min(1F, life * 4F));
        alpha = 1F - life * 0.8F;
    }

    @Override protected Layer getLayer() { return GuardianRenderTypes.ADDITIVE_PARTICLES; }
    @Override protected int getLightCoords(float partialTick) { return LightCoordsUtil.FULL_BRIGHT; }
    @Override protected float getU0() { return sprite.getU0(); }
    @Override protected float getU1() { return sprite.getU0() + (sprite.getU1() - sprite.getU0()) / 8F; }
    @Override protected float getV0() { return sprite.getV0(); }
    @Override protected float getV1() { return sprite.getV0() + (sprite.getV1() - sprite.getV0()) / 8F; }

    static TextureAtlasSprite sheet() {
        return Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES).getSprite(SHEET);
    }

    /** Glows every {@link #SPACING} blocks along the beam, each nudged randomly along it so the line shimmers. */
    static void spawnLine(Vec3 start, Vec3 end, float power) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || power <= 0) return;
        Vec3 delta = end.subtract(start);
        double dist = delta.length();
        if (dist <= 0) return;
        TextureAtlasSprite sprite = sheet();
        for (double d = 0; d < dist; d += SPACING) {
            double p = Math.min(1D, (d + mc.level.getRandom().nextDouble() * SPACING) / dist);
            Vec3 pos = start.add(delta.scale(p));
            mc.particleEngine.add(new GuardianBeamParticle(mc.level, pos.x, pos.y, pos.z, power, sprite));
        }
    }
}
