package net.solarspire.draconicnext.common.reactor.client;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;

/**
 * Reactor stabilizer, focus ring and energy injector box models as vanilla layer definitions (the box geometry is model
 * data laid out to match the CC-licensed textures), plus our animation: hubs and rotors turn independently at their own
 * rates and the emitters lean in as the containment field strengthens. Parts are never
 * mutated after baking: rotor and emitter animation is applied through the pose stack, because model submissions are
 * drawn after all block entities have been submitted.
 */
public final class ReactorModels {
    public static final Identifier STABILIZER_TEXTURE = DraconicNext.id("textures/models/reactor_stabilizer_core.png");
    public static final Identifier RING_TEXTURE = DraconicNext.id("textures/models/reactor_stabilizer_ring.png");
    public static final Identifier INJECTOR_TEXTURE = DraconicNext.id("textures/models/model_reactor_power_injector.png");
    private static final RenderType STABILIZER = RenderTypes.entityCutout(STABILIZER_TEXTURE);
    private static final RenderType RING = RenderTypes.entityCutout(RING_TEXTURE);
    private static final RenderType INJECTOR = RenderTypes.entityCutout(INJECTOR_TEXTURE);
    private static final float PI = (float) Math.PI;
    /** Hinge axis of each focus ring emitter. */
    private static final Axis[] EMITTER_AXES = {Axis.ZP, Axis.ZN, Axis.XP, Axis.XN};
    // Rotor blade angles; declared before the baked parts that use them during class initialisation.
    private static final float[] INNER_LEFT = {-PI, -2.8937558998065986F, 2.8937558998065986F, 3.637266161156183F, 2.6459191460234033F};
    private static final float[] OUTER_LEFT = {-PI, -3.3213615665452094F, -2.961823740634377F, -3.501130479500625F, -2.7820548276789614F, 2.602285914723545F, 3.6808993924560407F};
    private static final float[] OUTER_RIGHT = {-0.17976891295541594F, 0.17976891295541594F, 0.3595378259108319F, -0.3595378259108319F, -0.5393067388662478F, 0.5393067388662478F};
    private static final float[][] EMITTER_PIVOTS = {{7.1F, -0.3F, -2.25F}, {-7.1F, -0.3F, 2.25F}, {-2.25F, -0.3F, -7.1F}, {2.25F, -0.3F, 7.1F}};

    private static final ModelPart STABILIZER_ROOT = stabilizerCore(true).bakeRoot();
    private static final ModelPart BASE_PLATE = STABILIZER_ROOT.getChild("base_plate");
    private static final ModelPart HUB_1 = STABILIZER_ROOT.getChild("hub1");
    private static final ModelPart HUB_2 = STABILIZER_ROOT.getChild("hub2");
    private static final ModelPart INNER_ROTOR = STABILIZER_ROOT.getChild("rotor1R");
    private static final ModelPart OUTER_ROTOR = STABILIZER_ROOT.getChild("rotor2R");
    /** Item view of a single rotor: its five right-hand blades without the hub children. */
    private static final ModelPart INNER_ROTOR_ITEM = rotorItem(true).bakeRoot();
    private static final ModelPart OUTER_ROTOR_ITEM = rotorItem(false).bakeRoot();
    private static final ModelPart RING_ROOT = stabilizerRing().bakeRoot();
    private static final ModelPart RING_STATIC = RING_ROOT.getChild("ring");
    private static final ModelPart[] EMITTERS = {RING_ROOT.getChild("emitter1"), RING_ROOT.getChild("emitter2"), RING_ROOT.getChild("emitter3"), RING_ROOT.getChild("emitter4")};
    private static final ModelPart INJECTOR_ROOT = injector().bakeRoot();
    private static final ModelPart INJECTOR_FRAME = INJECTOR_ROOT.getChild("frame");
    private static final ModelPart INJECTOR_ELEMENTS = INJECTOR_ROOT.getChild("element1");

    private ReactorModels() {}

    // region Layer definitions (box model data matching the texture layouts)

    private static void box(PartDefinition parent, String name, int u, int v, float x, float y, float z, float w, float h, float d, PartPose pose) {
        parent.addOrReplaceChild(name, CubeListBuilder.create().texOffs(u, v).addBox(x, y, z, w, h, d), pose);
    }
    private static PartPose rotZ(float angle) { return PartPose.rotation(0, 0, angle); }
    private static PartPose at(float x, float y, float z, float yRot) { return PartPose.offsetAndRotation(x, y, z, 0, yRot, 0); }

    /** Stabilizer frame, hubs and rotors, 64x32 texture units. */
    static LayerDefinition stabilizerCore(boolean withChildren) {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition base = root.addOrReplaceChild("base_plate", CubeListBuilder.create().texOffs(0, 18).addBox(-4, -4, 6, 8, 8, 2), PartPose.ZERO);
        box(base, "core_element2", 32, 20, -0.5F, -0.5F, -2, 1, 1, 4, PartPose.ZERO);
        box(base, "core_element1", 32, 14, -1, -1, 2, 2, 2, 4, PartPose.ZERO);
        box(base, "frame1", 12, 14, 6, 6, -8, 2, 2, 16, PartPose.ZERO);
        box(base, "frame2", 12, 14, -8, 6, -8, 2, 2, 16, PartPose.ZERO);
        box(base, "frame3", 12, 14, 6, -8, -8, 2, 2, 16, PartPose.ZERO);
        box(base, "frame4", 12, 14, -8, -8, -8, 2, 2, 16, PartPose.ZERO);
        box(base, "frame5", 14, 0, -6, -8, -8, 12, 1, 1, PartPose.ZERO);
        box(base, "frame6", 14, 0, -6, 7, -8, 12, 1, 1, PartPose.ZERO);
        box(base, "frame7", 14, 0, -6, -8, 7, 12, 1, 1, PartPose.ZERO);
        box(base, "frame8", 14, 0, -6, 7, 7, 12, 1, 1, PartPose.ZERO);
        box(base, "frame9", 0, 4, -8, -6, 7, 1, 12, 1, PartPose.ZERO);
        box(base, "frame10", 0, 4, -8, -6, -8, 1, 12, 1, PartPose.ZERO);
        box(base, "frame11", 0, 4, 7, -6, -8, 1, 12, 1, PartPose.ZERO);
        box(base, "frame12", 0, 4, 7, -6, 7, 1, 12, 1, PartPose.ZERO);
        box(base, "back_spoke1", 52, 0, -0.5F, -9.5F, 6.95F, 1, 19, 1, rotZ(-0.7853981633974483F));
        box(base, "back_spoke2", 52, 0, -0.5F, -9.5F, 6.95F, 1, 19, 1, rotZ(0.7853981633974483F));
        box(root, "hub1", 0, 0, -3, -0.5F, 4, 6, 1, 1, PartPose.offset(0, 0, -0.02F));
        box(root, "hub2", 0, 2, -4.5F, -0.5F, 5, 9, 1, 1, PartPose.offset(0, 0, -0.01F));
        PartDefinition inner = root.addOrReplaceChild("rotor1R", CubeListBuilder.create().texOffs(28, 2).addBox(3, -0.5F, -6, 1, 1, 11), PartPose.ZERO);
        PartDefinition outer = root.addOrReplaceChild("rotor2R", CubeListBuilder.create().texOffs(0, 4).addBox(4.5F, -0.5F, -7, 1, 1, 13), PartPose.ZERO);
        if (withChildren) {
            for (int i = 0; i < INNER_LEFT.length; i++) box(inner, "rotor1L_" + i, 28, 2, 3, -0.5F, -6, 1, 1, 11, rotZ(INNER_LEFT[i]));
            innerRightBlades(inner);
            for (int i = 0; i < OUTER_LEFT.length; i++) box(outer, "rotor2L_" + i, 0, 4, 4.5F, -0.5F, -7, 1, 1, 13, rotZ(OUTER_LEFT[i]));
            for (int i = 0; i < OUTER_RIGHT.length; i++) box(outer, "rotor2R_" + (i + 1), 0, 4, 4.5F, -0.5F, -7, 1, 1, 13, rotZ(OUTER_RIGHT[i]));
        }
        return LayerDefinition.create(mesh, 64, 32);
    }
    private static void innerRightBlades(PartDefinition parent) {
        box(parent, "rotor1R_1", 28, 2, 3, -0.5F, -6, 1, 1, 11, rotZ(-0.24783675378319478F));
        box(parent, "rotor1R_2", 28, 2, 3, -0.5F, -6, 1, 1, 11, rotZ(0.24783675378319478F));
        box(parent, "rotor1R_3", 28, 2, 3, -0.5F, -7, 1, 1, 11, PartPose.offsetAndRotation(0, 0, 1, 0, 0, -0.49567350756638956F));
        box(parent, "rotor1R_4", 28, 2, 3, -0.5F, -7, 1, 1, 11, PartPose.offsetAndRotation(0, 0, 1, 0, 0, 0.49567350756638956F));
    }
    /** Inner rotor item: rotor1R and rotor1R_1..4; outer rotor item: rotor2R and rotor2R_1..4. */
    private static LayerDefinition rotorItem(boolean inner) {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        if (inner) {
            box(root, "rotor1R", 28, 2, 3, -0.5F, -6, 1, 1, 11, PartPose.ZERO);
            innerRightBlades(root);
        } else {
            box(root, "rotor2R", 0, 4, 4.5F, -0.5F, -7, 1, 1, 13, PartPose.ZERO);
            for (int i = 0; i < 4; i++) box(root, "rotor2R_" + (i + 1), 0, 4, 4.5F, -0.5F, -7, 1, 1, 13, rotZ(OUTER_RIGHT[i]));
        }
        return LayerDefinition.create(mesh, 64, 32);
    }

    /** Focus ring with four hinged emitters, 32x16 texture units. Hinges are drawn at half size about their pivots. */
    static LayerDefinition stabilizerRing() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition ring = root.addOrReplaceChild("ring", CubeListBuilder.create(), PartPose.ZERO);
        box(ring, "element1", 0, 0, 0, 0, 0, 4, 1, 1, at(-2, 0.01F, 6.6F, 0));
        box(ring, "element2", 0, 0, 0, 0, 0, 4, 1, 1, at(2, 0.01F, -6.6F, PI));
        box(ring, "element3", 0, 0, 0, 0, 0, 4, 1, 1, at(6.6F, 0, 2, PI / 2));
        box(ring, "element4", 0, 0, 0, 0, 0, 4, 1, 1, at(-6.6F, 0, -2, -PI / 2));
        box(ring, "element5", 0, 0, 0, 0, 0, 4, 1, 1, at(-6.7F, 0.01F, 1.55F, -1.0471975511965976F));
        box(ring, "element6", 0, 0, -4, 0, 0, 4, 1, 1, at(-1.55F, 0.02F, 6.7F, -0.5235987755982988F));
        box(ring, "element7", 0, 0, 0, 0, 0, 4, 1, 1, at(-1.55F, 0.02F, -6.7F, -2.6179938779914944F));
        box(ring, "element8", 0, 0, -4, 0, 0, 4, 1, 1, at(-6.7F, 0.01F, -1.55F, -2.0943951023931953F));
        box(ring, "element9", 0, 0, 0, 0, 0, 4, 1, 1, at(6.7F, 0.01F, -1.55F, 2.0943951023931953F));
        box(ring, "element10", 0, 0, -4, 0, 0, 4, 1, 1, at(1.55F, 0.02F, -6.7F, 2.6179938779914944F));
        box(ring, "element11", 0, 0, -4, 0, 0, 4, 1, 1, at(6.7F, 0.01F, 1.55F, 1.0471975511965976F));
        box(ring, "element12", 0, 0, 0, 0, 0, 4, 1, 1, at(1.55F, 0.02F, 6.7F, 0.5235987755982988F));
        box(ring, "hinge1", 15, 0, 0, 0, 0, 1, 1, 7, at(-7.45F, -0.5F, -1.75F, 0).withScale(0.5F));
        box(ring, "hinge2", 15, 0, 0, 0, 0, 1, 1, 7, at(6.95F, -0.5F, -1.75F, 0).withScale(0.5F));
        box(ring, "hinge3", 15, 0, 0, 0, 0, 1, 1, 7, at(1.75F, -0.5F, -7.45F, -1.5716689914208934F).withScale(0.5F));
        box(ring, "hinge4", 15, 0, 0, 0, 0, 1, 1, 7, at(1.75F, -0.5F, 6.95F, -1.5716689914208934F).withScale(0.5F));
        // Emitters are placed by the renderer: pivot, emitter tilt, half scale, then the part's own yaw.
        float[] yaw = {0, PI, PI / 2, -PI / 2};
        for (int i = 0; i < 4; i++) box(root, "emitter" + (i + 1), 0, 2, -0.5F, -0.8F, 0, 3, 1, 9, PartPose.rotation(0, yaw[i], 0));
        return LayerDefinition.create(mesh, 32, 16);
    }

    /** Energy injector frame and emitter elements, 64x32 texture units. */
    static LayerDefinition injector() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition frame = root.addOrReplaceChild("frame", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition support = frame.addOrReplaceChild("support1", CubeListBuilder.create().texOffs(42, 23).addBox(-1.5F, 0, 3.5F, 3, 7, 1), PartPose.offset(0, -1, 0));
        box(support, "connector5", 4, 19, -3.5F, 3.5F, -0.5F, 1, 1, 1, PartPose.ZERO);
        box(support, "support4", 6, 21, 3.5F, 0, -1.5F, 1, 7, 3, PartPose.ZERO);
        box(support, "support6", 2, 26, 4.5F, 3, -0.5F, 1, 4, 1, PartPose.ZERO);
        box(support, "connector2", 8, 19, -4.5F, -1, -0.5F, 2, 1, 1, PartPose.ZERO);
        box(support, "support7", 2, 26, -0.5F, 3, -5.5F, 1, 4, 1, PartPose.ZERO);
        box(support, "connector8", 4, 19, -0.5F, 3.5F, 2.5F, 1, 1, 1, PartPose.ZERO);
        box(support, "connector7", 4, 19, -0.5F, 3.5F, -3.5F, 1, 1, 1, PartPose.ZERO);
        box(support, "support5", 2, 26, -5.5F, 3, -0.5F, 1, 4, 1, PartPose.ZERO);
        box(support, "support8", 2, 26, -0.5F, 3, 4.5F, 1, 4, 1, PartPose.ZERO);
        box(support, "connector4", 3, 21, -0.5F, -1, -4.5F, 1, 1, 2, PartPose.ZERO);
        box(support, "connector6", 4, 19, 2.5F, 3.5F, -0.5F, 1, 1, 1, PartPose.ZERO);
        box(support, "support2", 42, 23, -1.5F, 0, -4.5F, 3, 7, 1, PartPose.ZERO);
        box(support, "support3", 6, 21, -4.5F, 0, -1.5F, 1, 7, 3, PartPose.ZERO);
        box(support, "connector3", 3, 21, -0.5F, -1, 2.5F, 1, 1, 2, PartPose.ZERO);
        box(support, "connector1", 8, 19, 2.5F, -1, -0.5F, 2, 1, 1, PartPose.ZERO);
        PartDefinition plate = frame.addOrReplaceChild("base_plate", CubeListBuilder.create().texOffs(0, 0).addBox(-8, 7, -8, 16, 1, 16), PartPose.ZERO);
        box(plate, "shape14", 0, 17, -7, 6, -7, 14, 1, 14, PartPose.ZERO);
        PartDefinition element = root.addOrReplaceChild("element1", CubeListBuilder.create().texOffs(0, 12).addBox(-1, 2.5F, 2, 2, 3, 1), PartPose.offset(0, -1, 0));
        box(element, "element2", 0, 12, -1, 2.5F, 2, 2, 3, 1, PartPose.rotation(0, PI / 2, 0));
        box(element, "element3", 0, 12, -1, 2.5F, 2, 2, 3, 1, PartPose.rotation(0, -PI / 2, 0));
        box(element, "element4", 0, 12, -1, 2.5F, 2, 2, 3, 1, PartPose.rotation(0, PI, 0));
        box(element, "element5", 0, 1, -1, -3, 1.9F, 2, 5, 1, PartPose.rotation(0, PI / 2, 0));
        box(element, "element6", 0, 1, -1, -3, 1.9F, 2, 5, 1, PartPose.rotation(0, -PI / 2, 0));
        box(element, "element7", 0, 1, -1, -3, 1.9F, 2, 5, 1, PartPose.ZERO);
        box(element, "element8", 0, 1, -1, -3, 1.9F, 2, 5, 1, PartPose.rotation(0, PI, 0));
        return LayerDefinition.create(mesh, 64, 32);
    }
    // endregion

    // region Animation

    /** Hub and rotor turn rates relative to the stabilizer's rotation angle. */
    static final float HUB_RATE = 0.5F, OUTER_ROTOR_RATE = -1.25F, INNER_ROTOR_RATE = 1.75F;

    /** Glowing parts: both lightmap channels are pulled towards full bright by the eased {@code brightness} (0-1). */
    static int glowLight(int light, float brightness) {
        float eased = ease(brightness);
        int block = light & 0xFFFF, sky = light >>> 16 & 0xFFFF;
        block = Math.round(block + (240 - block) * eased);
        sky = Math.round(sky + (240 - sky) * eased);
        return block | sky << 16;
    }
    /** Glowing parts brighten from {@code base} grey to white with the eased {@code brightness}. */
    static int glowTint(float brightness, float base) {
        int grey = (int) ((base + (1 - base) * ease(brightness)) * 255);
        return ARGB.color(255, grey, grey, grey);
    }
    private static float ease(float value) {
        float t = Math.clamp(value, 0F, 1F);
        return t * t * (3 - 2 * t);
    }
    private static void part(SubmitNodeCollector collector, ModelPart part, PoseStack pose, RenderType type, int light, int overlay, int tint,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumbling) {
        collector.submitModelPart(part, pose, type, light, overlay, null, tint, 0);
        if (crumbling != null) collector.order(1).submitCrumblingOverlay(part, pose, type, light, overlay, tint, crumbling);
    }

    /** Frame, then each hub and rotor about the spin axis at its own rate, then the focus ring. */
    public static void stabilizer(PoseStack pose, SubmitNodeCollector collector, float rotation, float ringRotation, float brightness,
            int light, int overlay, ModelFeatureRenderer.@Nullable CrumblingOverlay crumbling) {
        int glow = glowLight(light, brightness), tint = glowTint(brightness, 0.15F);
        part(collector, BASE_PLATE, pose, STABILIZER, light, overlay, -1, crumbling);
        spun(collector, HUB_1, pose, rotation * HUB_RATE, light, -1, overlay, crumbling);
        spun(collector, HUB_2, pose, -rotation * HUB_RATE, light, -1, overlay, crumbling);
        spun(collector, OUTER_ROTOR, pose, rotation * OUTER_ROTOR_RATE, glow, tint, overlay, crumbling);
        spun(collector, INNER_ROTOR, pose, rotation * INNER_ROTOR_RATE, glow, tint, overlay, crumbling);
        pose.pushPose();
        pose.rotate(Axis.XP.rotationDegrees(90));
        // Seats the ring on the frame's front face.
        pose.translate(0, -0.58F, 0);
        pose.scale(0.95F, 0.95F, 0.95F);
        pose.rotate(Axis.YP.rotationDegrees(ringRotation));
        ring(pose, collector, -45 - 20 * ease(brightness), brightness, light, overlay);
        pose.popPose();
    }
    private static void spun(SubmitNodeCollector collector, ModelPart part, PoseStack pose, float degrees, int light, int tint, int overlay,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumbling) {
        pose.pushPose();
        pose.rotate(Axis.ZP.rotationDegrees(degrees));
        part(collector, part, pose, STABILIZER, light, overlay, tint, crumbling);
        pose.popPose();
    }

    /** Static ring and hinges, then the glowing emitters leaning by {@code emitterRotation} degrees on their hinges. */
    public static void ring(PoseStack pose, SubmitNodeCollector collector, float emitterRotation, float brightness, int light, int overlay) {
        part(collector, RING_STATIC, pose, RING, light, overlay, -1, null);
        int glow = glowLight(light, brightness), tint = glowTint(brightness, 0.1F);
        for (int i = 0; i < 4; i++) {
            pose.pushPose();
            pose.translate(EMITTER_PIVOTS[i][0] / 16F, EMITTER_PIVOTS[i][1] / 16F, EMITTER_PIVOTS[i][2] / 16F);
            pose.rotate(EMITTER_AXES[i].rotationDegrees(emitterRotation));
            pose.scale(0.5F, 0.5F, 0.5F);
            part(collector, EMITTERS[i], pose, RING, glow, overlay, tint, null);
            pose.popPose();
        }
    }

    /** Injector frame and its glowing emitter elements. */
    public static void injector(PoseStack pose, SubmitNodeCollector collector, float brightness, int light, int overlay,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumbling) {
        pose.pushPose();
        pose.rotate(Axis.XP.rotationDegrees(90));
        part(collector, INJECTOR_FRAME, pose, INJECTOR, light, overlay, -1, crumbling);
        part(collector, INJECTOR_ELEMENTS, pose, INJECTOR, glowLight(light, brightness), overlay, glowTint(brightness, 0.4F), crumbling);
        pose.popPose();
    }

    /** Stabilizer crafting parts as items, centred in a block. */
    public static void part(String name, PoseStack pose, SubmitNodeCollector collector, int light, int overlay) {
        switch (name) {
            case "stabilizer_frame" -> part(collector, BASE_PLATE, pose, STABILIZER, light, overlay, -1, null);
            case "inner_rotor" -> part(collector, INNER_ROTOR_ITEM, pose, STABILIZER, light, overlay, -1, null);
            case "outer_rotor" -> part(collector, OUTER_ROTOR_ITEM, pose, STABILIZER, light, overlay, -1, null);
            case "rotor_assembly" -> {
                pose.pushPose();
                spun(collector, INNER_ROTOR, pose, 20, light, -1, overlay, null);
                spun(collector, HUB_1, pose, 20, light, -1, overlay, null);
                spun(collector, HUB_2, pose, -25, light, -1, overlay, null);
                spun(collector, OUTER_ROTOR, pose, -25, light, -1, overlay, null);
                pose.popPose();
            }
            case "focus_ring" -> {
                pose.pushPose();
                pose.rotate(Axis.ZP.rotationDegrees(90));
                ring(pose, collector, -40, 1, light, overlay);
                pose.popPose();
            }
            default -> { }
        }
    }
    // endregion
}
