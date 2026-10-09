package net.solarspire.draconicnext.common.armor;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.tools.ConfigurableItem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;

/**
 * The configured shot of a Wyvern/Draconic bow: base damage, velocity bonus in percent, explosion and shock power,
 * magnification in percent, full draw time, auto fire and energy arrows.
 */
public record BowShot(float damage, int speedPercent, float explosion, float shock, int zoom, int drawTicks, boolean autoFire, boolean energyArrow) {
    public static BowShot of(ItemStack bow) {
        return new BowShot((float) ConfigurableItem.value(bow, "bowArrowDamage"), ConfigurableItem.integer(bow, "bowArrowSpeedModifier"),
                (float) ConfigurableItem.value(bow, "bowExplosionPower"), (float) ConfigurableItem.value(bow, "bowShockPower"),
                ConfigurableItem.integer(bow, "bowZoomModifier"),
                DraconicBowItem.drawTicks(bow),
                ConfigurableItem.flag(bow, "bowAutoFire"), ConfigurableItem.flag(bow, "bowFireArrow"));
    }
    public long energyCost() { return DraconicNext.core().armorRules().bowEnergyCost(damage, speedPercent, explosion, shock, energyArrow); }

    /** Translation key explaining why the bow cannot fire, or null. */
    public String cantFire(ItemStack bow, Player player) {
        if (!energyArrow && shock > 0) return "msg.de.shockWaveForEnergyBoltsOnly.txt";
        if (energyArrow && explosion > 0) return "msg.de.explosiveNotForEnergyBolts.txt";
        boolean creative = player.hasInfiniteMaterials();
        if (!creative && bow.getItem() instanceof DraconicBowItem item && energyCost() > item.stored(bow)) return "msg.de.insufficientPowerToFire.txt";
        if (!energyArrow && !creative && !infinite(bow) && !player.getInventory().contains(stack -> stack.is(Items.ARROW))) return "msg.de.outOfArrows.txt";
        return null;
    }
    /** Pays for the shot; returns true when a real arrow was consumed (the arrow may then be picked up). */
    public boolean consume(ItemStack bow, Player player) {
        if (player.hasInfiniteMaterials()) return false;
        if (bow.getItem() instanceof DraconicBowItem item) EquipmentEnergy.drain(bow, item.capacity(bow), energyCost());
        if (energyArrow || infinite(bow)) return false;
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(Items.ARROW)) { stack.shrink(1); return true; }
        }
        return false;
    }
    public static boolean infinite(ItemStack bow) {
        for (var enchantment : bow.getEnchantments().keySet()) if (enchantment.is(Enchantments.INFINITY)) return true;
        return false;
    }
}
