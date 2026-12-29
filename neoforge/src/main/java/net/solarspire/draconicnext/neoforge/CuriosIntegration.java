package net.solarspire.draconicnext.neoforge;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.item.CapacitorItem;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;
import java.util.ArrayList;
import java.util.List;

/** Capacitors work from a Curios slot and charge other worn curios. Only touched while Curios is installed. */
final class CuriosIntegration {
    private CuriosIntegration() {}
    static void register() {
        CapacitorItem.wornElsewhere = CuriosIntegration::worn;
        ICurioItem curio = new ICurioItem() {
            @Override public void curioTick(SlotContext context, ItemStack stack) {
                if (!context.cosmetic() && context.entity() instanceof Player player && player.level() instanceof ServerLevel
                        && stack.getItem() instanceof CapacitorItem capacitor) capacitor.charge(stack, player);
            }
            @Override public boolean canEquipFromUse(SlotContext context, ItemStack stack) { return false; } // use changes the mode
        };
        for (var item : DraconicNext.content().items.values()) if (item.get() instanceof CapacitorItem) CuriosApi.registerCurio(item.get(), curio);
    }
    private static List<CapacitorItem.WornSlot> worn(Player player) {
        var inventory = CuriosApi.getCuriosInventoryOrNull(player);
        if (inventory == null) return List.of();
        List<CapacitorItem.WornSlot> slots = new ArrayList<>();
        for (var worn : inventory.findCurios(stack -> !stack.isEmpty())) {
            SlotContext slot = worn.slotContext();
            if (!slot.cosmetic()) slots.add(new CapacitorItem.WornSlot(worn.stack(), stack -> inventory.setEquippedCurio(slot.identifier(), slot.index(), stack)));
        }
        return slots;
    }
}
