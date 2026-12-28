package net.solarspire.draconicnext.common.machines;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.solarspire.draconicnext.api.machines.MachineRules.CelestialAction;
import net.minecraft.world.item.ItemStack;

/**
 * Celestial manipulator menu: the player inventory at (10, 120) and the
 * controls. Buttons 0-9 run an action, 10 stops a time warp, 11/12 cycle and 13-22 select the redstone action.
 */
public final class CelestialMenu extends AbstractContainerMenu {
    private static final int DATA_COUNT = 10;
    private final ContainerData data;
    private final CelestialManipulatorBlockEntity machine;

    public CelestialMenu(int id, Inventory inventory) { this(id, inventory, null, new SimpleContainerData(DATA_COUNT)); }
    private CelestialMenu(int id, Inventory inventory, CelestialManipulatorBlockEntity machine, ContainerData data) {
        super(MachinesContent.get().celestialMenu.get(), id);
        this.machine = machine; this.data = data;
        checkContainerDataCount(data, DATA_COUNT);
        for (int column = 0; column < 9; column++) addSlot(new Slot(inventory, column, 10 + column * 18, 178, Slot.Section.HOTBAR));
        for (int row = 0; row < 3; row++) for (int column = 0; column < 9; column++) addSlot(new Slot(inventory, column + row * 9 + 9, 10 + column * 18, 120 + row * 18, Slot.Section.INVENTORY));
        addDataSlots(data);
    }
    public long energy() { return longData(0); }
    public long capacity() { return longData(4); }
    public int rsMode() { return data.get(8); }
    public boolean weatherRunning() { return (data.get(9) & 1) != 0; }
    public boolean timeWarpRunning() { return (data.get(9) & 2) != 0; }
    private long longData(int offset) {
        long value = 0;
        for (int part = 0; part < 4; part++) value |= ((long) data.get(offset + part) & 0xffff) << (part * 16);
        return value;
    }
    @Override public boolean stillValid(Player player) {
        return machine == null || !machine.isRemoved() && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(machine.getBlockPos())) <= 64;
    }
    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
    @Override public boolean clickMenuButton(Player player, int button) {
        if (machine == null || !(player instanceof ServerPlayer server) || !stillValid(player) || !player.mayBuild()
                || machine.getLevel() != player.level() || !player.level().mayInteract(player, machine.getBlockPos())) return false;
        if (button < 0 || button >= CelestialManipulatorBlockEntity.SET_MODE + CelestialAction.values().length) return false;
        machine.handle(button, server);
        return true;
    }
    public static void open(ServerPlayer player, CelestialManipulatorBlockEntity manipulator) {
        player.openMenu(new MenuProvider() {
            @Override public Component getDisplayName() { return Component.translatable("block.draconicnext.celestial_manipulator"); }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
                return new CelestialMenu(id, inventory, manipulator, new ContainerData() {
                    @Override public int get(int index) {
                        if (index < 8) {
                            long value = index < 4 ? manipulator.energy().amount() : manipulator.energy().limits().capacity();
                            return (int) (value >>> ((index % 4) * 16)) & 0xffff;
                        }
                        return index == 8 ? manipulator.rsMode() : (manipulator.weatherRunning() ? 1 : 0) | (manipulator.timeWarpRunning() ? 2 : 0);
                    }
                    @Override public void set(int index, int value) { /* Server values come only from the manipulator. */ }
                    @Override public int getCount() { return DATA_COUNT; }
                });
            }
        });
    }
}
