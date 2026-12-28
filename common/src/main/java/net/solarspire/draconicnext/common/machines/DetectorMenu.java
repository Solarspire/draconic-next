package net.solarspire.draconicnext.common.machines;

import net.solarspire.draconicnext.api.machines.MachineRules;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import java.util.List;

/**
 * Entity detector menu: the player inventory at (10, 124) plus the detector settings; every change is a validated menu
 * button or the filter-name payload.
 */
public final class DetectorMenu extends AbstractContainerMenu {
    /** Buttons 0-15: adjustment {@code id / 2}, large step when odd. */
    public static final int TOGGLE_PULSE_MODE = 16, TOGGLE_FILTER = 17, CLEAR_NAMES = 22;
    private static final int DATA_COUNT = 24;
    private final ContainerData data;
    private final EntityDetectorBlockEntity machine;

    /** Client only: the entity filter page covers the inventory, so its slots are inactive while it is open. */
    public boolean slotsHidden;

    public DetectorMenu(int id, Inventory inventory) { this(id, inventory, null, new SimpleContainerData(DATA_COUNT)); }
    private DetectorMenu(int id, Inventory inventory, EntityDetectorBlockEntity machine, ContainerData data) {
        super(MachinesContent.get().detectorMenu.get(), id);
        this.machine = machine; this.data = data;
        checkContainerDataCount(data, DATA_COUNT);
        for (int column = 0; column < 9; column++) addSlot(new PlayerSlot(inventory, column, 10 + column * 18, 182, Slot.Section.HOTBAR));
        for (int row = 0; row < 3; row++) for (int column = 0; column < 9; column++) addSlot(new PlayerSlot(inventory, column + row * 9 + 9, 10 + column * 18, 124 + row * 18, Slot.Section.INVENTORY));
        addDataSlots(data);
    }
    private final class PlayerSlot extends Slot {
        PlayerSlot(Inventory inventory, int slot, int x, int y, Section section) { super(inventory, slot, x, y, section); }
        @Override public boolean isActive() { return !slotsHidden; }
    }
    public long energy() { return longData(0); }
    public long capacity() { return longData(4); }
    public int scanInterval() { return data.get(8); }
    public int range() { return data.get(9); }
    public int threshold() { return data.get(10); }
    public int fullAt() { return data.get(11); }
    public boolean flag(int bit) { return (data.get(12) >> bit & 1) != 0; }
    public boolean pulseMode() { return flag(0); }
    public boolean advanced() { return flag(6); }
    public int output() { return data.get(13); }
    public long scanCost() { return longData(14); }
    public BlockPos position() { return new BlockPos(intData(18), intData(20), intData(22)); }
    private long longData(int offset) {
        long value = 0;
        for (int part = 0; part < 4; part++) value |= ((long) data.get(offset + part) & 0xffff) << (part * 16);
        return value;
    }
    private int intData(int offset) { return (data.get(offset) & 0xffff) | (data.get(offset + 1) << 16); }

    private boolean allowed(Player player) {
        return machine != null && player instanceof ServerPlayer && player.containerMenu == this && stillValid(player) && player.mayBuild()
                && machine.getLevel() == player.level() && player.level().mayInteract(player, machine.getBlockPos());
    }
    @Override public boolean stillValid(Player player) {
        return machine == null || !machine.isRemoved() && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(machine.getBlockPos())) <= 64;
    }
    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
    @Override public boolean clickMenuButton(Player player, int button) {
        if (!allowed(player)) return false;
        if (button >= 0 && button < 16) {
            machine.adjust(MachineRules.DetectorAdjustment.values()[button / 2], button % 2 == 1);
            return true;
        }
        if (button == TOGGLE_PULSE_MODE) { machine.adjust(MachineRules.DetectorAdjustment.TOGGLE_PULSE_MODE, false); return true; }
        if (button >= TOGGLE_FILTER && button < TOGGLE_FILTER + 5) {
            int flag = button - TOGGLE_FILTER;
            if (flag >= 3 && !machine.advanced()) return false;
            machine.configure(machine.settings().toggle(flag));
            return true;
        }
        if (button == CLEAR_NAMES && machine.advanced()) { machine.configure(machine.settings().withNames(List.of())); return true; }
        return false;
    }
    /** Server side, from {@link DetectorFilterPayload}. */
    public void setNames(ServerPlayer player, List<String> names) {
        if (!allowed(player) || !machine.advanced()) return;
        var cleaned = names.stream().map(String::trim).filter(name -> !name.isEmpty() && name.length() <= DetectorSettings.MAX_NAME_LENGTH)
                .distinct().limit(DetectorSettings.MAX_NAMES).toList();
        machine.configure(machine.settings().withNames(cleaned));
    }

    public static void open(ServerPlayer player, EntityDetectorBlockEntity detector) {
        player.openMenu(new MenuProvider() {
            @Override public Component getDisplayName() {
                return Component.translatable(detector.getBlockState().getBlock().getDescriptionId());
            }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
                return new DetectorMenu(id, inventory, detector, detectorData(detector));
            }
        });
    }
    private static ContainerData detectorData(EntityDetectorBlockEntity detector) {
        return new ContainerData() {
            @Override public int get(int index) {
                var settings = detector.settings();
                if (index < 8) {
                    long value = index < 4 ? detector.energy().amount() : detector.energy().limits().capacity();
                    return (int) (value >>> ((index % 4) * 16)) & 0xffff;
                }
                if (index >= 14 && index < 18) return (int) (detector.scanCost() >>> ((index - 14) * 16)) & 0xffff;
                if (index >= 18) {
                    var pos = detector.getBlockPos();
                    int value = index < 20 ? pos.getX() : index < 22 ? pos.getY() : pos.getZ();
                    return (value >>> ((index % 2) * 16)) & 0xffff;
                }
                return switch (index) {
                    case 8 -> settings.config().scanInterval();
                    case 9 -> settings.config().range();
                    case 10 -> settings.config().threshold();
                    case 11 -> settings.config().fullAt();
                    case 12 -> (settings.config().pulseMode() ? 1 : 0) | (settings.hostile() ? 2 : 0) | (settings.passive() ? 4 : 0)
                            | (settings.players() ? 8 : 0) | (settings.other() ? 16 : 0) | (settings.whitelist() ? 32 : 0) | (detector.advanced() ? 64 : 0);
                    case 13 -> detector.output();
                    default -> 0;
                };
            }
            @Override public void set(int index, int value) { /* Server values come only from the detector. */ }
            @Override public int getCount() { return DATA_COUNT; }
        };
    }
}
