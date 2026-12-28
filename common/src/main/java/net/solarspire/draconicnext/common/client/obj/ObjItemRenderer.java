package net.solarspire.draconicnext.common.client.obj;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.NoDataSpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ExtraCodecs;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import java.util.function.Consumer;

/**
 * Item model type {@code draconicnext:obj}: draws an OBJ mesh asset with its texture. Display transforms
 * come from the item definition's {@code base} model; {@code translation}, {@code rotation} (degrees, XYZ) and
 * {@code scale} place the mesh in item model space first.
 */
public final class ObjItemRenderer implements NoDataSpecialModelRenderer {
    public static final Identifier TYPE = DraconicNext.id("obj");
    private final ObjModel model;
    private final RenderType renderType;
    private final Unbaked settings;
    private ObjItemRenderer(ObjModel model, Unbaked settings) {
        this.model = model; this.settings = settings;
        renderType = switch (settings.layer) {
            case "solid" -> RenderTypes.entitySolid(settings.texture);
            case "translucent" -> RenderTypes.entityTranslucent(settings.texture);
            case "emissive" -> RenderTypes.entityTranslucentEmissive(settings.texture);
            default -> RenderTypes.entityCutout(settings.texture);
        };
    }
    private void transform(PoseStack pose) {
        pose.translate(settings.translation.x(), settings.translation.y(), settings.translation.z());
        pose.rotate(Axis.XP.rotationDegrees(settings.rotation.x()));
        pose.rotate(Axis.YP.rotationDegrees(settings.rotation.y()));
        pose.rotate(Axis.ZP.rotationDegrees(settings.rotation.z()));
        pose.scale(settings.scale, settings.scale, settings.scale);
    }
    @Override public void submit(PoseStack pose, SubmitNodeCollector collector, int light, int overlay, boolean foil, int outline) {
        pose.pushPose();
        transform(pose);
        ObjModels.submit(pose, collector, model, renderType, light, overlay, settings.colour);
        // The standalone entity glint pass (26.2 entityGlint); it draws in the solid phase, after every base (order 1).
        if (foil) ObjModels.submit(pose, collector.order(1), model, RenderTypes.patternedShieldGlint(), light, overlay, -1);
        pose.popPose();
    }
    @Override public void getExtents(Consumer<Vector3fc> output) {
        PoseStack pose = new PoseStack();
        transform(pose);
        var matrix = pose.last().pose();
        for (ObjModel.Quad quad : model.quads()) for (ObjModel.Vertex v : new ObjModel.Vertex[]{quad.a(), quad.b(), quad.c()}) {
            output.accept(matrix.transformPosition(new Vector3f(v.x(), v.y(), v.z())));
        }
    }

    public record Unbaked(Identifier model, Identifier texture, String layer, Vector3fc translation, Vector3fc rotation, float scale, boolean flipV, int colour)
            implements NoDataSpecialModelRenderer.Unbaked {
        public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Identifier.CODEC.fieldOf("model").forGetter(Unbaked::model),
                Identifier.CODEC.fieldOf("texture").forGetter(Unbaked::texture),
                Codec.STRING.optionalFieldOf("layer", "cutout").forGetter(Unbaked::layer),
                ExtraCodecs.VECTOR3F.optionalFieldOf("translation", new Vector3f()).forGetter(Unbaked::translation),
                ExtraCodecs.VECTOR3F.optionalFieldOf("rotation", new Vector3f()).forGetter(Unbaked::rotation),
                Codec.FLOAT.optionalFieldOf("scale", 1F).forGetter(Unbaked::scale),
                // Item meshes are authored with V pointing down, so V is kept as stored unless asked otherwise.
                Codec.BOOL.optionalFieldOf("flip_v", false).forGetter(Unbaked::flipV),
                // Vertex colour multiplier, e.g. the material's diffuse colour from the .mtl file.
                ExtraCodecs.RGB_COLOR_CODEC.optionalFieldOf("color", -1).forGetter(Unbaked::colour)
        ).apply(instance, Unbaked::new));
        @Override public MapCodec<Unbaked> type() { return MAP_CODEC; }
        @Override public ObjItemRenderer bake(SpecialModelRenderer.BakingContext context) { return new ObjItemRenderer(ObjModels.load(model, flipV), this); }
    }
}
