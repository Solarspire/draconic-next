package net.solarspire.draconicnext.common.armor.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.armor.ArmorSettings;
import net.solarspire.draconicnext.common.armor.DraconicArmorItem;
import net.solarspire.draconicnext.common.armor.client.pose.*;
import net.solarspire.draconicnext.common.client.obj.ObjModel;
import net.solarspire.draconicnext.common.client.obj.ObjModels;
import net.solarspire.draconicnext.common.tools.ConfigurableItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Worn Wyvern/Draconic armor drawn with the armor OBJ meshes, plus the shield hit flash.
 * <p>
 * Each mesh is attached to the wearer's posed humanoid model part, so sneaking, swimming, fall flying, riding, babies,
 * zombie arms and armor stand poses follow the wearer. Animation mods that draw the wearer in a pose of their own, with
 * bent elbows and knees, take over through {@link ArmorPoses}. The meshes are authored in their own axes: inside the part frame
 * each is offset (blocks), scaled, and turned half a revolution about (-1, 0, 1), mapping OBJ (x, y, z) to (-z, -y, -x).
 * Their texture V points down, so the V flip of the shared {@link ObjModel} parser is undone here.
 */
public final class ArmorRenderer {
    private ArmorRenderer() {}
    private static final String[] TIERS = {"wyvern", "draconic"};

    /** Armor meshes: file name suffix and the humanoid part they hang from. */
    enum Part {
        HELMET("helmet", Limb.HEAD), BODY("body", Limb.BODY), BELT("belt", Limb.BODY), RIGHT_ARM("right_arm", Limb.RIGHT_ARM),
        LEFT_ARM("left_arm", Limb.LEFT_ARM), RIGHT_LEG("right_leg", Limb.RIGHT_LEG), LEFT_LEG("left_leg", Limb.LEFT_LEG),
        RIGHT_BOOT("right_boot", Limb.RIGHT_LEG), LEFT_BOOT("left_boot", Limb.LEFT_LEG);
        final String mesh;
        final Limb limb;
        Part(String mesh, Limb limb) { this.mesh = mesh; this.limb = limb; }
        ModelPart of(HumanoidModel<?> model) {
            return switch (limb) {
                case HEAD -> model.head;
                case BODY -> model.body;
                case RIGHT_ARM -> model.rightArm;
                case LEFT_ARM -> model.leftArm;
                case RIGHT_LEG -> model.rightLeg;
                case LEFT_LEG -> model.leftLeg;
            };
        }
    }
    /** Fitting of a mesh onto its part: offset in blocks and uniform scale (most meshes are modelled in pixels, 1/16). */
    private record Placement(float scale, float x, float y, float z) {}
    private static final float DEFAULT_SCALE = 1F / 16F;
    /** Indexed by tier then {@link Part} ordinal; fitting data for the mesh assets, which were authored for these offsets. */
    private static final Placement[][] PLACEMENTS = {
            { // wyvern
                    new Placement(DEFAULT_SCALE, 0F, -0.07F, 0F),
                    new Placement(DEFAULT_SCALE, 0F, 0.755F, -0.03F),
                    new Placement(DEFAULT_SCALE, 0F, 0.756F, -0.04F),
                    new Placement(1F / 13.7F, -0.21F, 0.72F, 0F),
                    new Placement(1F / 13.7F, 0.21F, 0.72F, 0F),
                    new Placement(1F / 14F, -0.085F, 0.6F, 0F),
                    new Placement(1F / 14F, 0.085F, 0.6F, 0F),
                    new Placement(1F / 14F, -0.03F, 0.76F, 0F),
                    new Placement(1F / 14F, 0.03F, 0.76F, 0F)},
            { // draconic
                    new Placement(1F / 13F, -0.033F, -0.1F, 0.1F),
                    new Placement(DEFAULT_SCALE, 0F, 0.755F, -0.03F),
                    new Placement(DEFAULT_SCALE, 0F, 0.756F, -0.04F),
                    new Placement(1F / 13.9F, -0.205F, 0.72F, -0.05F),
                    new Placement(1F / 13.9F, 0.21F, 0.72F, -0.06F),
                    new Placement(1F / 14F, -0.085F, 0.6F, 0F),
                    new Placement(1F / 14F, 0.085F, 0.6F, 0F),
                    new Placement(1F / 14F, -0.03F, 0.76F, 0F),
                    new Placement(1F / 14F, 0.03F, 0.76F, 0F)}};
    /** Glint UV per block of part-space geometry, roughly the texel density of vanilla armor. */
    private static final float GLINT_UV_SCALE = 0.75F;

    /** A mesh converted to the part frame, rebuilt whenever {@link ObjModels} reloads the source. */
    private record Baked(ObjModel source, Identifier texture, BendingMesh mesh, BendingMesh glint) {}
    private static final Baked[][] BAKED = new Baked[TIERS.length][Part.values().length];
    private static Baked shield;

    private static Baked baked(int tier, Part part) {
        String name = TIERS[tier] + "_" + part.mesh;
        ObjModel source = ObjModels.get(DraconicNext.id("models/obj/armor/" + name + ".obj"));
        Baked baked = BAKED[tier][part.ordinal()];
        if (baked == null || baked.source != source) {
            Placement p = PLACEMENTS[tier][part.ordinal()];
            List<ObjModel.Quad> quads = new ArrayList<>(source.quads().size()), glint = new ArrayList<>(source.quads().size());
            for (ObjModel.Quad quad : source.quads()) {
                ObjModel.Vertex a = place(quad.a(), p), b = place(quad.b(), p), c = place(quad.c(), p), d = place(quad.d(), p);
                quads.add(new ObjModel.Quad(a, b, c, d));
                glint.add(new ObjModel.Quad(glint(a), glint(b), glint(c), glint(d)));
            }
            baked = new Baked(source, DraconicNext.id("textures/models/armor/" + name + ".png"), new BendingMesh(quads), new BendingMesh(glint));
            BAKED[tier][part.ordinal()] = baked;
        }
        return baked;
    }
    private static ObjModel.Vertex place(ObjModel.Vertex v, Placement p) {
        float s = p.scale;
        return new ObjModel.Vertex(p.x - s * v.z(), p.y - s * v.y(), p.z - s * v.x(), v.u(), 1 - v.v(), -v.nz(), -v.ny(), -v.nx());
    }
    private static ObjModel.Vertex glint(ObjModel.Vertex v) {
        return new ObjModel.Vertex(v.x(), v.y(), v.z(), (v.x() + v.z()) * GLINT_UV_SCALE, v.y() * GLINT_UV_SCALE, v.nx(), v.ny(), v.nz());
    }

    /** The {@code hideArmor} toggle (Draconic only; Wyvern pieces have no such field and read as false). */
    public static boolean hidden(ItemStack stack) { return ConfigurableItem.flag(stack, "hideArmor"); }

    /**
     * Replaces the vanilla equipment layer for one DE armor piece. Returns true when vanilla must not draw it: always,
     * unless the {@code disable3DModels} client option asks for the flat armor texture.
     */
    public static boolean renderPiece(HumanoidModel<?> model, HumanoidRenderState wearer, PoseStack pose, SubmitNodeCollector collector, ItemStack stack, EquipmentSlot slot, int light) {
        if (!(stack.getItem() instanceof DraconicArmorItem armor) || armor.slot() != slot) return false;
        if (hidden(stack)) return true;
        if (ArmorSettings.get().disable3DModels()) return false;
        boolean foil = stack.hasFoil();
        int tier = armor.tier();
        ArmorPose bent = ArmorPoses.capture(wearer, model, stack, slot);
        switch (slot) {
            case HEAD -> submit(model, Part.HELMET, tier, bent, pose, collector, light, foil);
            case CHEST -> {
                submit(model, Part.BODY, tier, bent, pose, collector, light, foil);
                submit(model, Part.RIGHT_ARM, tier, bent, pose, collector, light, foil);
                submit(model, Part.LEFT_ARM, tier, bent, pose, collector, light, foil);
            }
            case LEGS -> {
                submit(model, Part.BELT, tier, bent, pose, collector, light, foil);
                submit(model, Part.RIGHT_LEG, tier, bent, pose, collector, light, foil);
                submit(model, Part.LEFT_LEG, tier, bent, pose, collector, light, foil);
            }
            case FEET -> {
                submit(model, Part.RIGHT_BOOT, tier, bent, pose, collector, light, foil);
                submit(model, Part.LEFT_BOOT, tier, bent, pose, collector, light, foil);
            }
            default -> {}
        }
        return true;
    }
    private static void submit(HumanoidModel<?> model, Part part, int tier, @Nullable ArmorPose bent, PoseStack pose, SubmitNodeCollector collector, int light, boolean foil) {
        Baked baked = baked(tier, part);
        pose.pushPose();
        model.root().translateAndRotate(pose);
        part.of(model).translateAndRotate(pose);
        submit(baked.mesh, part.limb, bent, pose, collector, RenderTypes.armorCutoutNoCull(baked.texture), light);
        // 26.3 folds glint into the base render type; trimmedArmorGlint is the remaining standalone armor glint pass.
        // Order 1: after every armor base, whose depth it has to match.
        if (foil) submit(baked.glint, part.limb, bent, pose, collector.order(1), RenderTypes.trimmedArmorGlint(), light);
        pose.popPose();
    }
    /** The bent pose is only read once the mesh is drawn, like the body it has to match; without one the mesh stays on the vanilla part. */
    private static void submit(BendingMesh mesh, Limb limb, @Nullable ArmorPose bent, PoseStack pose, OrderedSubmitNodeCollector collector, RenderType type, int light) {
        if (mesh.quads().isEmpty()) return;
        collector.submitCustomGeometry(pose, type, (matrix, buffer) -> {
            PartPose part = bent == null ? null : bent.part(limb);
            if (part == null) ObjModels.emit(matrix, buffer, mesh.quads(), light, OverlayTexture.NO_OVERLAY, -1);
            else mesh.emit(part, buffer, light, OverlayTexture.NO_OVERLAY, -1);
        });
    }

    /**
     * Shield hit flash: an egg-shaped bubble around the wearer that swells outwards as it fades. Its tint follows the
     * remaining shield like the HUD bar: green when full, yellow at half, red when nearly broken. Two layers, both
     * two-sided and unlit: a translucent shell in the tint (the solid body) and an additive glow just outside it.
     */
    public static void renderShieldHit(int entityId, PoseStack pose, SubmitNodeCollector collector) {
        if (ArmorSettings.get().disableShieldHitEffect()) return;
        ArmorClient.ShieldFlash flash = ArmorClient.shieldFlash(entityId);
        if (flash == null || flash.alpha() <= 0) return;
        Baked sphere = shieldSphere();
        var player = Minecraft.getInstance().player;
        pose.pushPose();
        float swell = 1.05F + 0.15F * (1F - flash.alpha()), power = Math.clamp(flash.power(), 0F, 1F);
        pose.translate(0F, player != null && player.getId() == entityId ? 1.05F : 0.95F, 0F);
        pose.scale(swell * SHIELD_WIDTH, swell * SHIELD_HEIGHT, swell * SHIELD_WIDTH);
        // Red -> yellow over the lower half, yellow -> green over the upper half.
        float red = power < 0.5F ? 1F : 1F - 1.6F * (power - 0.5F), green = power < 0.5F ? 0.15F + 1.5F * power : 0.9F + 0.1F * (power - 0.5F) * 2F,
                blue = power < 0.5F ? 0.1F : 0.1F + 0.3F * (power - 0.5F);
        float fade = flash.alpha();
        ObjModels.submit(pose, collector, sphere.mesh.quads(), RenderTypes.entityTranslucentEmissive(sphere.texture), LightCoordsUtil.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY, ARGB.colorFromFloat(fade, red, green, blue));
        pose.scale(1.01F, 1.01F, 1.01F);
        ObjModels.submit(pose, collector, sphere.mesh.quads(), RenderTypes.eyes(sphere.texture), LightCoordsUtil.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY, ARGB.colorFromFloat(fade, red * GLOW * fade, green * GLOW * fade, blue * GLOW * fade));
        pose.popPose();
    }
    /** Shield bubble radii (blocks; the mesh is a unit sphere) before the swell, and the glow layer's strength. */
    private static final float SHIELD_WIDTH = 1.1F, SHIELD_HEIGHT = 1.35F, GLOW = 0.85F;
    private static Baked shieldSphere() {
        ObjModel source = ObjModels.get(DraconicNext.id("models/obj/armor/shield_sphere.obj"));
        if (shield == null || shield.source != source) {
            List<ObjModel.Quad> quads = new ArrayList<>(source.quads().size() * 2);
            for (ObjModel.Quad quad : source.quads()) {
                ObjModel.Vertex a = unflip(quad.a()), b = unflip(quad.b()), c = unflip(quad.c()), d = unflip(quad.d());
                quads.add(new ObjModel.Quad(a, b, c, d));
                quads.add(new ObjModel.Quad(d, c, b, a));
            }
            shield = new Baked(source, DraconicNext.id("textures/models/armor/shield_sphere.png"), new BendingMesh(quads), new BendingMesh(List.of()));
        }
        return shield;
    }
    private static ObjModel.Vertex unflip(ObjModel.Vertex v) {
        return new ObjModel.Vertex(v.x(), v.y(), v.z(), v.u(), 1 - v.v(), v.nx(), v.ny(), v.nz());
    }
}
