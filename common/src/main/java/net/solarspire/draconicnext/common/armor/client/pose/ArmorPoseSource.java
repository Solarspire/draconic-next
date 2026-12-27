package net.solarspire.draconicnext.common.armor.client.pose;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * An animation mod that draws wearers in its own pose. Mods that only move the parts of the vanilla model need no
 * source, the armor follows those parts already. Register sources with {@link ArmorPoses#register}.
 */
@FunctionalInterface
public interface ArmorPoseSource {
    /**
     * Called on the render thread while the armor layer submits a piece.
     *
     * @param model the vanilla model of the wearer, already posed
     * @return how to pose the piece, or null when this source does not animate the wearer
     */
    @Nullable ArmorPose capture(HumanoidRenderState wearer, HumanoidModel<?> model, ItemStack piece, EquipmentSlot slot);
}
