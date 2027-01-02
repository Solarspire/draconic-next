package net.solarspire.draconicnext.common.transport.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.render.DERenderTypes;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.ShaderSettings;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.model.object.skull.SkullModelBase;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.SkullBlockRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SkullBlock;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;
import java.util.function.Consumer;

/**
 * Item model type {@code draconicnext:ender_energy_manipulator}: the wither skeleton skull as vanilla's
 * {@code minecraft:head} item model draws it, followed by two {@code reactor_shield} shimmer passes over the same skull
 * geometry ({@link #shimmer}). The argument is the effect clock so GUI slots keep animating.
 */
public final class EnderEnergyManipulatorItemRenderer implements SpecialModelRenderer<Float> {
    public static final Identifier TYPE = DraconicNext.id("ender_energy_manipulator");
    /** {@code reactor_shield} repeats after 1500 time units. */
    private static final double SHIMMER_PERIOD = 1500;
    private static final RenderType PLAIN_SHIMMER = DERenderTypes.additive(DraconicNext.id("textures/models/white.png"));
    private final SkullModelBase model;
    private final RenderType skull;

    private EnderEnergyManipulatorItemRenderer(SkullModelBase model) {
        this.model = model;
        this.skull = SkullBlockRenderer.getSkullRenderType(SkullBlock.Types.WITHER_SKELETON, null);
    }

    @Override public @Nullable Float extractArgument(ItemStack stack) { return DEShaders.time(); }

    @Override public void submit(@Nullable Float argument, PoseStack pose, SubmitNodeCollector collector, int light, int overlay, boolean foil, int outline) {
        SkullBlockRenderer.submitSkull(0, pose, collector, light, model, skull, outline, null);
        shimmer(pose, collector, model, argument == null ? DEShaders.time() : argument);
    }

    /**
     * The skull re-drawn twice through {@code reactor_shield}: a stronger layer drifting backwards ({@code ticks / -80},
     * field power 0.07) under a faint one drifting forwards ({@code ticks / 120}, 0.03). {@code pose} is the skull's pose.
     */
    static void shimmer(PoseStack pose, SubmitNodeCollector collector, SkullModelBase model, float ticks) {
        SkullModelBase.State state = new SkullModelBase.State();
        if (!ShaderSettings.useItemShaders()) {
            // A faint violet-blue glow on the skull, breathing slowly.
            int strength = (int) (34 + 14 * Math.sin(ticks / 20D));
            collector.submitModel(model, state, pose, PLAIN_SHIMMER, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    0xFF000000 | strength << 16 | strength / 2 << 8 | strength * 2, null, 0, null);
            return;
        }
        collector.submitModel(model, state, pose, DEShaders.REACTOR_SHIELD_TYPE, DEShaders.bits(0.07F),
                DEShaders.bits(DEShaders.wrap(ticks / -80D, SHIMMER_PERIOD)), -1, null, 0, null);
        collector.submitModel(model, state, pose, DEShaders.REACTOR_SHIELD_TYPE, DEShaders.bits(0.03F),
                DEShaders.bits(DEShaders.wrap(ticks / 120D, SHIMMER_PERIOD)), -1, null, 0, null);
    }

    @Override public void getExtents(Consumer<Vector3fc> output) {
        PoseStack pose = new PoseStack();
        model.setupAnim(new SkullModelBase.State());
        model.root().getExtentsForGui(pose, output);
    }

    public record Unbaked() implements SpecialModelRenderer.Unbaked<Float> {
        public static final MapCodec<Unbaked> MAP_CODEC = MapCodec.unit(Unbaked::new);
        @Override public MapCodec<Unbaked> type() { return MAP_CODEC; }
        @Override public @Nullable EnderEnergyManipulatorItemRenderer bake(SpecialModelRenderer.BakingContext context) {
            SkullModelBase model = SkullBlockRenderer.createModel(context.entityModelSet(), SkullBlock.Types.WITHER_SKELETON);
            return model == null ? null : new EnderEnergyManipulatorItemRenderer(model);
        }
    }
}
