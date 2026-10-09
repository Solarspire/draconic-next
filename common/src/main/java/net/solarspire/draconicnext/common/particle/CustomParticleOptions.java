package net.solarspire.draconicnext.common.particle;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.serialization.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.particles.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * The one client particle type of the mod. Kind 0 is the particle generator's custom particle; the other kinds are the
 * DE effects drawn from the shared particle sheet ({@link Kind}), carrying their target position and a kind specific
 * integer. Keeping every effect behind one
 * registered type lets servers send them with {@code ServerLevel#sendParticles} and needs no extra loader registration.
 */
public record CustomParticleOptions(int argb, float scale, int life, float gravity, int fade, int texture, boolean collision,
        int kind, double targetX, double targetY, double targetZ, int data) implements ParticleOptions {
    /** Effect kinds; the value is {@link #kind()} (behaviours in {@code docs/next/visuals.md}). */
    public static final class Kind {
        public static final int CUSTOM = 0, ENERGY = 1, ENERGY_CORE = 2, LINE_INDICATOR = 3, PORTAL = 4, DRAGON_HEART = 5, SOUL_EXTRACTION = 6,
                STAR_SPARK = 7, AXE_SELECTION = 8, INFUSER = 9, PLASMA = 10;
        public static final int COUNT = 11;
        private Kind() {}
    }
    /** Shader particle types of {@link Kind#PLASMA} ({@link #plasma}). */
    public static final class Plasma {
        public static final int EMBER = 0, SPARK = 1, SMOKE = 2;
        public static final int COUNT = 3;
        private Plasma() {}
    }
    public CustomParticleOptions {
        if (kind < 0 || kind >= Kind.COUNT || !Float.isFinite(scale) || scale < 0 || scale > 50 || life < 0 || life > 6000 || !Float.isFinite(gravity)
                || fade < 0 || fade > 200 || !Double.isFinite(targetX) || !Double.isFinite(targetY) || !Double.isFinite(targetZ)
                || kind == Kind.CUSTOM && (life > 200 || gravity < -.200001 || gravity > .200001 || texture < 0 || texture > 4))
            throw new IllegalArgumentException("Invalid custom particle");
    }
    /** A particle generator particle. */
    public CustomParticleOptions(int argb, float scale, int life, float gravity, int fade, int texture, boolean collision) {
        this(argb, scale, life, gravity, fade, texture, collision, Kind.CUSTOM, 0, 0, 0, 0);
    }
    /** One of the sheet effects: {@code argb} tints it, {@code scale} multiplies its base size, {@code data} is kind specific. */
    public static CustomParticleOptions effect(int kind, int argb, float scale, double targetX, double targetY, double targetZ, int data) {
        return new CustomParticleOptions(argb, scale, 0, 0, 0, 0, false, kind, targetX, targetY, targetZ, data);
    }
    /** As above with a lifetime in ticks (line indicators) and the gravity used by star sparks. */
    public static CustomParticleOptions effect(int kind, int argb, float scale, int life, float gravity, double targetX, double targetY, double targetZ, int data) {
        return new CustomParticleOptions(argb, scale, life, gravity, 0, 0, false, kind, targetX, targetY, targetZ, data);
    }
    public static CustomParticleOptions effect(int kind, int argb, float scale, net.minecraft.world.phys.Vec3 target, int data) {
        return effect(kind, argb, scale, target.x, target.y, target.z, data);
    }
    /**
     * A shader particle ({@code docs/next/visuals.md} section 10): {@code type} one of {@link Plasma}, {@code heat} 0..1
     * (the reactor palette: blue, violet, orange-red), {@code glow} 0..1 (smoke lit from inside), {@code scale} multiplies
     * the base size. Its velocity is the particle velocity given when it is spawned.
     */
    public static CustomParticleOptions plasma(int type, float heat, float glow, float scale) {
        return plasma(type, heat, glow, scale, 0xFFFFFFFF);
    }
    /** {@link #plasma(int, float, float, float)} tinted by {@code argb} (multiplies the emission; alpha scales it). */
    public static CustomParticleOptions plasma(int type, float heat, float glow, float scale, int argb) {
        int data = Math.clamp(type, 0, Plasma.COUNT - 1) | Math.round(Math.clamp(heat, 0F, 1F) * 255) << 4 | Math.round(Math.clamp(glow, 0F, 1F) * 127) << 12;
        return effect(Kind.PLASMA, argb, Math.clamp(scale, 0.05F, 20F), 0, 0, 0, 0, 0, data);
    }
    /** Data bit of a {@link #plasmaInfall} particle. */
    public static final int PLASMA_INFALL = 1 << 19;
    /**
     * A shader particle that falls into {@code target} instead of drifting: it keeps its spawn velocity as swirl, is pulled
     * ever harder toward the target and burns out when it arrives (the collapsing reactor's inward streams).
     */
    public static CustomParticleOptions plasmaInfall(int type, float heat, float glow, float scale, int life, net.minecraft.world.phys.Vec3 target) {
        return plasmaInfall(type, heat, glow, scale, 0xFFFFFFFF, life, target);
    }
    /** {@link #plasmaInfall(int, float, float, float, int, net.minecraft.world.phys.Vec3)} tinted by {@code argb}. */
    public static CustomParticleOptions plasmaInfall(int type, float heat, float glow, float scale, int argb, int life, net.minecraft.world.phys.Vec3 target) {
        CustomParticleOptions base = plasma(type, heat, glow, scale, argb);
        return new CustomParticleOptions(base.argb(), base.scale(), Math.clamp(life, 1, 400), 0, 0, 0, false, Kind.PLASMA, target.x, target.y, target.z,
                base.data() | PLASMA_INFALL);
    }
    public static final MapCodec<CustomParticleOptions> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.INT.fieldOf("argb").forGetter(CustomParticleOptions::argb), Codec.floatRange(0,50).fieldOf("scale").forGetter(CustomParticleOptions::scale),
            Codec.intRange(0,6000).fieldOf("life").forGetter(CustomParticleOptions::life), Codec.FLOAT.fieldOf("gravity").forGetter(CustomParticleOptions::gravity),
            Codec.intRange(0,200).fieldOf("fade").forGetter(CustomParticleOptions::fade), Codec.intRange(0,4).fieldOf("texture").forGetter(CustomParticleOptions::texture),
            Codec.BOOL.fieldOf("collision").forGetter(CustomParticleOptions::collision),
            Codec.intRange(0, Kind.COUNT - 1).optionalFieldOf("kind", Kind.CUSTOM).forGetter(CustomParticleOptions::kind),
            Codec.DOUBLE.optionalFieldOf("target_x", 0D).forGetter(CustomParticleOptions::targetX),
            Codec.DOUBLE.optionalFieldOf("target_y", 0D).forGetter(CustomParticleOptions::targetY),
            Codec.DOUBLE.optionalFieldOf("target_z", 0D).forGetter(CustomParticleOptions::targetZ),
            Codec.INT.optionalFieldOf("data", 0).forGetter(CustomParticleOptions::data)).apply(instance, CustomParticleOptions::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, CustomParticleOptions> STREAM_CODEC = new StreamCodec<>() {
        @Override public CustomParticleOptions decode(RegistryFriendlyByteBuf buffer) {
            int argb = buffer.readInt(), kind;
            float scale = buffer.readFloat();
            int life = buffer.readVarInt();
            float gravity = buffer.readFloat();
            int fade = buffer.readVarInt(), texture = buffer.readVarInt();
            boolean collision = buffer.readBoolean();
            kind = buffer.readVarInt();
            if (kind == Kind.CUSTOM) return new CustomParticleOptions(argb, scale, life, gravity, fade, texture, collision);
            return new CustomParticleOptions(argb, scale, life, gravity, fade, texture, collision, kind, buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readVarInt());
        }
        @Override public void encode(RegistryFriendlyByteBuf buffer, CustomParticleOptions options) {
            buffer.writeInt(options.argb); buffer.writeFloat(options.scale); buffer.writeVarInt(options.life); buffer.writeFloat(options.gravity);
            buffer.writeVarInt(options.fade); buffer.writeVarInt(options.texture); buffer.writeBoolean(options.collision); buffer.writeVarInt(options.kind);
            if (options.kind == Kind.CUSTOM) return;
            buffer.writeDouble(options.targetX); buffer.writeDouble(options.targetY); buffer.writeDouble(options.targetZ); buffer.writeVarInt(options.data);
        }
    };
    @Override public ParticleType<?> getType() { return DraconicNext.content().customParticle.get(); }
    public static final class Type extends ParticleType<CustomParticleOptions> {
        public Type() { super(false); }
        @Override public MapCodec<CustomParticleOptions> codec() { return CODEC; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, CustomParticleOptions> streamCodec() { return STREAM_CODEC; }
    }
}
