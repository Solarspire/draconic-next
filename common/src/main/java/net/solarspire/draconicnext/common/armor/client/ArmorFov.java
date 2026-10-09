package net.solarspire.draconicnext.common.armor.client;

import net.solarspire.draconicnext.common.armor.ArmorHandler;
import net.solarspire.draconicnext.common.armor.ArmorSettings;
import net.solarspire.draconicnext.common.armor.DraconicBowItem;
import net.solarspire.draconicnext.common.tools.ConfigurableItem;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;

/** Leggings remove most of their speed FOV warp; drawn DE bows zoom by their magnification. */
public final class ArmorFov {
    private ArmorFov() {}

    public static float modify(AbstractClientPlayer player, float effectScale, float value) {
        if (effectScale > 0 && !ArmorSettings.get().disableArmorFOVCorrection()) value = correctSpeed(player, effectScale, value);
        ItemStack using = player.getUseItem();
        // While the bow is in use; the camera eases in and out on its own.
        if (player.isUsingItem() && using.getItem() instanceof DraconicBowItem) {
            int zoom = ConfigurableItem.integer(using, "bowZoomModifier");
            value = net.solarspire.draconicnext.common.DraconicNext.core().armorRules().zoomFov(value, zoom);
        }
        return value;
    }

    private static float correctSpeed(AbstractClientPlayer player, float effectScale, float value) {
        var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        var modifier = speed == null ? null : speed.getModifier(ArmorHandler.SPEED_ID);
        float walking = player.getAbilities().getWalkingSpeed();
        if (modifier == null || walking == 0) return value;
        float with = (float) speed.getValue() / walking, without = with / (float) (1 + modifier.amount());
        float warpWith = (with + 1) / 2F, warpWithout = (without + 1) / 2F;
        boolean removeAll = ConfigurableItem.flag(player.getItemBySlot(EquipmentSlot.LEGS), "armorSpeedFOVWarp");
        float target = warpWithout + (warpWith - warpWithout) * (removeAll ? 0F : 0.25F);
        float raw = 1 + (value - 1) / effectScale;
        raw *= target / warpWith;
        return 1 + (raw - 1) * effectScale;
    }
}
