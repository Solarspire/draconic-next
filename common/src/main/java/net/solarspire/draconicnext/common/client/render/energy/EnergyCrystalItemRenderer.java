package net.solarspire.draconicnext.common.client.render.energy;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.ShaderSettings;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;
import java.util.List;
import java.util.function.Consumer;

/**
 * Item model type {@code draconicnext:energy_crystal}: the full crystal
 * for relay and wireless crystals, the base plus half crystal for direct crystals, spinning, through the
 * {@code energy_crystal} shader (non-shader tint with {@code useShaders} off). Display transforms come from the
 * item definition's {@code base} model. The argument is the effect clock, so GUI slots
 * (cached in the item atlas by model identity) redraw every frame while the crystal animates.
 */
public final class EnergyCrystalItemRenderer implements SpecialModelRenderer<Float> {
    public static final Identifier TYPE = DraconicNext.id("energy_crystal");
    private final CrystalModels models;
    private final boolean direct;
    private final int tier;
    private EnergyCrystalItemRenderer(CrystalModels models, boolean direct, int tier) { this.models = models; this.direct = direct; this.tier = tier; }

    @Override public @Nullable Float extractArgument(ItemStack stack) { return DEShaders.time(); }

    @Override public void submit(@Nullable Float argument, PoseStack pose, SubmitNodeCollector collector, int light, int overlay, boolean foil, int outline) {
        float time = argument == null ? DEShaders.time() : argument;
        float shaderTicks = DEShaders.wrap(time, 15_000);
        boolean shader = ShaderSettings.useItemShaders();
        pose.pushPose();
        if (direct) {
            pose.translate(0.5, 0, 0.5);
            CrystalModels.base(pose, collector, models.base, light);
            CrystalModels.spin(pose, time);
            CrystalModels.body(pose, collector, models.half, tier, shaderTicks, 0, shader, !shader, true);
        } else {
            pose.translate(0.5, 0.5, 0.5);
            CrystalModels.spin(pose, time);
            CrystalModels.body(pose, collector, models.full, tier, shaderTicks, 0, shader, !shader, true);
        }
        pose.popPose();
    }

    @Override public void getExtents(Consumer<Vector3fc> output) {
        float y = direct ? 0 : 0.5F;
        for (List<ObjModel.Quad> list : direct ? List.of(models.base, models.half.quads) : List.of(models.full.quads)) {
            for (ObjModel.Quad quad : list) for (ObjModel.Vertex v : new ObjModel.Vertex[]{quad.a(), quad.b(), quad.c()}) {
                output.accept(new Vector3f(v.x() + 0.5F, v.y() + y, v.z() + 0.5F));
            }
        }
    }

    /** {@code kind}: {@code relay}, {@code direct} or {@code wireless}; {@code tier}: 0 basic .. 3 chaotic. */
    public record Unbaked(String kind, int tier) implements SpecialModelRenderer.Unbaked<Float> {
        public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Codec.STRING.validate(kind -> kind.equals("relay") || kind.equals("direct") || kind.equals("wireless")
                        ? com.mojang.serialization.DataResult.success(kind)
                        : com.mojang.serialization.DataResult.error(() -> "Unknown crystal kind " + kind)).fieldOf("kind").forGetter(Unbaked::kind),
                Codec.intRange(0, 3).fieldOf("tier").forGetter(Unbaked::tier)
        ).apply(instance, Unbaked::new));
        @Override public MapCodec<Unbaked> type() { return MAP_CODEC; }
        @Override public EnergyCrystalItemRenderer bake(SpecialModelRenderer.BakingContext context) {
            return new EnergyCrystalItemRenderer(new CrystalModels(), kind.equals("direct"), tier);
        }
    }
}
