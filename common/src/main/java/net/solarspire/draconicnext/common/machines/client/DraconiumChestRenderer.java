package net.solarspire.draconicnext.common.machines.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.machines.DraconiumChestBlock;
import net.solarspire.draconicnext.common.machines.DraconiumChestBlockEntity;
import net.solarspire.draconicnext.common.machines.MachinesContent;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import java.util.function.Consumer;

/**
 * Draconium chest renderer: the chest model (its texture keeps the original layout) drawn upside down as the old
 * renderer did, tinted with the chest colour and with the eased lid angle. The same model draws the chest item.
 */
public final class DraconiumChestRenderer implements BlockEntityRenderer<DraconiumChestBlockEntity, DraconiumChestRenderer.State> {
    private static final Identifier TEXTURE = DraconicNext.id("textures/models/draconium_chest.png");

    /** Chest model: lid, knob and body with their texture rotation points; the argument is the eased lid opening. */
    static final class ChestParts extends Model<Float> {
        private final ModelPart lid, knob;
        ChestParts() {
            super(createRoot(), RenderTypes::entityCutout);
            lid = root.getChild("lid"); knob = root.getChild("knob");
        }
        private static ModelPart createRoot() {
            MeshDefinition mesh = new MeshDefinition();
            var root = mesh.getRoot();
            root.addOrReplaceChild("lid", CubeListBuilder.create().texOffs(0, 0).addBox(0, -5, -14, 14, 5, 14), PartPose.offset(1, 7, 15));
            root.addOrReplaceChild("knob", CubeListBuilder.create().texOffs(0, 0).addBox(-1, -2, -15, 2, 4, 1), PartPose.offset(8, 7, 15));
            root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 19).addBox(0, 0, 0, 14, 10, 14), PartPose.offset(1, 6, 1));
            return LayerDefinition.create(mesh, 64, 64).bakeRoot();
        }
        @Override public void setupAnim(Float open) {
            super.setupAnim(open);
            lid.xRot = -(open * (float) Math.PI / 2);
            knob.xRot = lid.xRot;
        }
        /** Shared block/item render: block space 0..1. */
        void submit(PoseStack pose, SubmitNodeCollector collector, Direction facing, int colour, float lidAngle, int light, int overlay) {
            int r = Math.min(255, 50 + (colour >> 16 & 255)), g = Math.min(255, 50 + (colour >> 8 & 255)), b = Math.min(255, 50 + (colour & 255));
            int tint = 0xFF000000 | r << 16 | g << 8 | b;
            float yaw = switch (facing) { case NORTH -> 180; case WEST -> 90; case EAST -> -90; default -> 0; };
            float open = 1 - lidAngle;
            open = 1 - open * open * open;
            pose.pushPose();
            pose.translate(0, 1, 1);
            pose.scale(1, -1, -1);
            pose.translate(.5, .5, .5);
            pose.mulPose(Axis.YP.rotationDegrees(yaw));
            pose.translate(-.5, -.5, -.5);
            collector.submitModel(this, open, pose, renderType(TEXTURE), light, overlay, tint, null, 0, null);
            pose.popPose();
        }
    }

    public static final class State extends BlockEntityRenderState {
        Direction facing = Direction.NORTH;
        int colour = DraconiumChestBlockEntity.DEFAULT_COLOUR;
        float lid;
    }
    private final ChestParts parts = new ChestParts();
    public DraconiumChestRenderer(BlockEntityRendererProvider.Context context) {}
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(DraconiumChestBlockEntity chest, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(chest, state, partialTick, camera, overlay);
        state.facing = chest.getBlockState().getValue(DraconiumChestBlock.FACING);
        state.colour = chest.colour();
        state.lid = chest.lidAngle(partialTick);
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        parts.submit(pose, collector, state.facing, state.colour, state.lid, state.lightCoords, OverlayTexture.NO_OVERLAY);
    }

    /** Item model type {@code draconicnext:draconium_chest}: closed, facing north, tinted. */
    public static final class ItemRenderer implements SpecialModelRenderer<Integer> {
        public static final Identifier TYPE = DraconicNext.id("draconium_chest");
        private final ChestParts parts = new ChestParts();
        @Override public void submit(Integer colour, PoseStack pose, SubmitNodeCollector collector, int light, int overlay, boolean foil, int outline) {
            parts.submit(pose, collector, Direction.NORTH, colour == null ? DraconiumChestBlockEntity.DEFAULT_COLOUR : colour, 0, light, overlay);
        }
        @Override public void getExtents(Consumer<Vector3fc> output) {
            output.accept(new org.joml.Vector3f(1 / 16F, 0, 1 / 16F));
            output.accept(new org.joml.Vector3f(15 / 16F, 15 / 16F, 15 / 16F));
        }
        @Override public Integer extractArgument(ItemStack stack) {
            return stack.getOrDefault(MachinesContent.get().chestColour.get(), DraconiumChestBlockEntity.DEFAULT_COLOUR);
        }
        public record Unbaked() implements SpecialModelRenderer.Unbaked<Integer> {
            public static final MapCodec<Unbaked> MAP_CODEC = MapCodec.unit(new Unbaked());
            @Override public MapCodec<Unbaked> type() { return MAP_CODEC; }
            @Override public SpecialModelRenderer<Integer> bake(SpecialModelRenderer.BakingContext context) { return new ItemRenderer(); }
        }
    }
}
