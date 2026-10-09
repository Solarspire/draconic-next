package net.solarspire.draconicnext.common.item;

import net.solarspire.draconicnext.api.energy.*;
import net.solarspire.draconicnext.api.tools.ToolUpgrade;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.tools.ToolTooltips;
import net.solarspire.draconicnext.common.tools.ToolsContent;
import net.solarspire.draconicnext.common.tools.UpgradableItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Wyvern (tier 0), Draconic (tier 1) and Creative (tier 2) capacitors (docs/next/gear.md section 6). The capacity level
 * comes from the capacity upgrade key; stacks without an upgrade component fall back to the older
 * {@code capacity_upgrade} field of {@link PortableEnergyData}.
 */
public final class CapacitorItem extends Item implements EnergyItem, UpgradableItem {
    private final int tier;
    public CapacitorItem(Properties properties, int tier) { super(properties); this.tier = tier; }
    private static CapacitorRules rules() { return DraconicNext.core().capacitorRules(); }

    public static PortableEnergyData data(ItemStack stack) {
        return stack.getOrDefault(DraconicNext.content().portableEnergy.get(), PortableEnergyData.EMPTY);
    }
    public int capacityLevel(ItemStack stack) {
        var upgrades = stack.get(ToolsContent.get().upgrades.get());
        int level = upgrades != null ? upgrades.level(ToolUpgrade.RF_CAPACITY) : data(stack).capacityUpgrade();
        return Math.clamp(level, 0, rules().maxCapacityLevel(tier));
    }
    /** Charging mode, with out-of-range stored modes read as the last mode. */
    public int mode(ItemStack stack) { return Math.clamp(data(stack).mode(), 0, rules().modes() - 1); }
    public EnergyStore detachedEnergy(ItemStack stack) {
        EnergyStore store = rules().create(tier, capacityLevel(stack));
        if (tier != 2) store.restore(new EnergyState(Math.min(data(stack).energy(), store.limits().capacity()), store.limits()));
        return store;
    }
    public EnergyStore energy(ItemStack stack) {
        return new EnergyStore() {
            @Override public long amount() { return detachedEnergy(stack).amount(); }
            @Override public EnergyLimits limits() { return detachedEnergy(stack).limits(); }
            @Override public long insert(long amount, boolean simulate) { return transfer(amount, simulate, true); }
            @Override public long extract(long amount, boolean simulate) { return transfer(amount, simulate, false); }
            private long transfer(long amount, boolean simulate, boolean insert) {
                EnergyStore store = detachedEnergy(stack);
                long changed = insert ? store.insert(amount, simulate) : store.extract(amount, simulate);
                if (!simulate && changed > 0 && tier != 2) stack.set(DraconicNext.content().portableEnergy.get(), data(stack).withEnergy(store.amount()));
                return changed;
            }
            @Override public EnergyState snapshot() { return detachedEnergy(stack).snapshot(); }
            @Override public void restore(EnergyState state) {
                if (!state.limits().equals(limits())) throw new IllegalArgumentException("Item energy limits changed during transaction");
                if (tier == 2) detachedEnergy(stack).restore(state);
                else stack.set(DraconicNext.content().portableEnergy.get(), data(stack).withEnergy(state.amount()));
            }
            @Override public void configure(EnergyLimits limits) {
                if (!limits.equals(limits())) throw new IllegalArgumentException("Item limits are determined by tier and upgrades");
            }
        };
    }

    @Override public Set<ToolUpgrade> validUpgrades(ItemStack stack) { return tier == 2 ? Set.of() : Set.of(ToolUpgrade.RF_CAPACITY); }
    @Override public int maxUpgradeLevel(ItemStack stack, ToolUpgrade upgrade) {
        return validUpgrades(stack).contains(upgrade) ? Math.min(upgrade.maxLevel(), rules().maxCapacityLevel(tier)) : 0;
    }
    @Override public int upgradeBudget(ItemStack stack) { return -1; }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!player.isShiftKeyDown()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server) {
            ItemStack stack = player.getItemInHand(hand);
            int mode = rules().cycleMode(mode(stack));
            stack.set(DraconicNext.content().portableEnergy.get(), data(stack).withMode(mode));
            server.sendSystemMessage(Component.translatable("info.de.capacitorMode.txt").append(": ")
                    .append(Component.translatable("info.draconicnext.capacitor_mode." + mode)), true);
        }
        return InteractionResult.SUCCESS;
    }
    /**
     * Charges eligible items with at most the capacitor's transfer rate per tick in total, emptiest Draconic energy item
     * first, then any other item that accepts energy.
     */
    @Override public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, EquipmentSlot equipmentSlot) {
        if (!(entity instanceof Player player)) return;
        int mode = mode(stack);
        if (mode == 0) return;
        var inventory = player.getInventory();
        List<Integer> slots = new ArrayList<>();
        List<Double> fills = new ArrayList<>();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack target = inventory.getItem(slot);
            if (target.isEmpty() || target == stack || target.getItem() instanceof CapacitorItem) continue;
            if (!rules().shouldCharge(mode, slotKind(inventory, slot))) continue;
            slots.add(slot);
            if (target.getItem() instanceof EnergyItem energyItem) {
                EnergyStore store = energyItem.detachedEnergy(target);
                long capacity = store.limits().capacity();
                fills.add(capacity <= 0 ? 1 : (double) store.amount() / capacity);
            } else fills.add(-1D);
        }
        if (slots.isEmpty()) return;
        double[] fill = fills.stream().mapToDouble(Double::doubleValue).toArray();
        EnergyStore source = energy(stack);
        long budget = Math.min(detachedEnergy(stack).limits().extract(), source.amount());
        for (int index : rules().chargeOrder(fill)) {
            if (budget <= 0) break;
            budget -= Math.max(0, DraconicNext.platform().pushItemEnergy(inventory, slots.get(index), source, budget));
        }
    }
    private static CapacitorRules.Slot slotKind(Inventory inventory, int slot) {
        var equipment = Inventory.EQUIPMENT_SLOT_MAPPING.get(slot);
        if (equipment != null && equipment.isArmor()) return CapacitorRules.Slot.WORN;
        if (slot == inventory.getSelectedSlot() || equipment == EquipmentSlot.OFFHAND) return CapacitorRules.Slot.HELD;
        if (Inventory.isHotbarSlot(slot)) return CapacitorRules.Slot.HOTBAR;
        return CapacitorRules.Slot.INVENTORY;
    }
    @Override public boolean isFoil(ItemStack stack) { return mode(stack) != 0; }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        EnergyStore energy = detachedEnergy(stack);
        tooltip.accept(Component.translatable("info.draconicnext.gear_energy", ToolTooltips.formatNumber(energy.amount()), ToolTooltips.formatNumber(energy.limits().capacity()))
                .withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("info.de.capacitorMode.txt").append(": ")
                .append(Component.translatable("info.draconicnext.capacitor_mode." + mode(stack))).withStyle(ChatFormatting.AQUA));
        tooltip.accept(Component.translatable("info.de.changwMode.txt").withStyle(ChatFormatting.DARK_GRAY));
        if (tier != 2) ToolTooltips.upgrades(stack, List.copyOf(validUpgrades(stack)), -1, tooltip);
    }
}
