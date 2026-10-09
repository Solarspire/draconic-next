package net.solarspire.draconicnext.common.reactor.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.obj.ObjModels;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;
import java.util.List;
import java.util.function.Consumer;

/**
 * Item model type {@code draconicnext:reactor}: the core, stabilizer and injector blocks and the five stabilizer
 * crafting parts, drawn in block space with block display transforms
 * from the item's {@code base} model. The stabilizer spins its rotors; its argument is the client tick so GUI slots
 * redraw as it animates.
 */
public final class ReactorItemRenderer implements SpecialModelRenderer<Integer> {
    public static final Identifier TYPE = DraconicNext.id("reactor");
    private final String part;
    private final List<ObjModel.Quad> sphere;
    private ReactorItemRenderer(String part, List<ObjModel.Quad> sphere) { this.part = part; this.sphere = sphere; }

    private static float clientTime() { return (Util.getMillis() % 3_600_000L) / 50F; }
    @Override public @Nullable Integer extractArgument(ItemStack stack) { return part.equals("stabilizer") ? (int) clientTime() : null; }
    @Override public void submit(@Nullable Integer argument, PoseStack pose, SubmitNodeCollector collector, int light, int overlay, boolean foil, int outline) {
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        switch (part) {
            case "core" -> {
                // A cold, still core that slightly overfills the slot.
                pose.scale(1.2F, 1.2F, 1.2F);
                ReactorCoreRenderer.core(pose, collector, sphere, 0, 0, 0);
            }
            case "stabilizer" -> {
                float time = clientTime();
                ReactorModels.stabilizer(pose, collector, time * 2, time * 0.4F, 1, light, overlay, null);
            }
            case "injector" -> {
                pose.mulPose(Axis.XP.rotationDegrees(90));
                ReactorModels.injector(pose, collector, 1, light, overlay, null);
            }
            default -> ReactorModels.part(part, pose, collector, light, overlay);
        }
        pose.popPose();
    }
    @Override public void getExtents(Consumer<Vector3fc> output) {
        float min = part.equals("core") ? -0.15F : 0, max = 1 - min;
        for (int i = 0; i < 8; i++) output.accept(new Vector3f((i & 1) == 0 ? min : max, (i & 2) == 0 ? min : max, (i & 4) == 0 ? min : max));
    }

    public record Unbaked(String part) implements SpecialModelRenderer.Unbaked<Integer> {
        public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Codec.STRING.fieldOf("part").forGetter(Unbaked::part)).apply(instance, Unbaked::new));
        @Override public MapCodec<Unbaked> type() { return MAP_CODEC; }
        @Override public ReactorItemRenderer bake(SpecialModelRenderer.BakingContext context) {
            return new ReactorItemRenderer(part, part.equals("core") ? ObjModels.load(ReactorRendering.CORE_MESH).quads() : List.of());
        }
    }
}
