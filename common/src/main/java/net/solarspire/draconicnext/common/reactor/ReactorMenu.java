package net.solarspire.draconicnext.common.reactor;

import net.solarspire.draconicnext.api.reactor.ReactorController;
import net.solarspire.draconicnext.api.reactor.ReactorPhase;
import net.solarspire.draconicnext.api.reactor.ReactorSignal;
import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Reactor controls (including the drive throttle) and virtual fuel slots: three draconium slots and three chaos slots show installed
 * fuel as blocks, ingots and nuggets. Fuel and player slots exist only while the reactor is cold.
 */
public final class ReactorMenu extends AbstractContainerMenu {
    public static final int CHARGE = 0, ACTIVATE = 1, SHUTDOWN = 2, FAIL_SAFE = 3, DRIVE_DOWN = 4, DRIVE_UP = 5, DRIVE_DOWN_BIG = 6, DRIVE_UP_BIG = 7, SIGNAL = 10;
    /** Fuel units per block, ingot and nugget (and per large, medium and small chaos fragment). */
    static final int[] UNITS = {1296, 144, 16};
    private static final int LONGS = 14, DATA = 3 + LONGS * 4;
    private final ContainerData data;
    private final ReactorCoreBlockEntity core;
    private final ReactorComponentBlockEntity component;
    public ReactorMenu(int id, Inventory inventory) { this(id, inventory, null, null, new SimpleContainer(6), new SimpleContainerData(DATA)); }
    private ReactorMenu(int id, Inventory inventory, ReactorCoreBlockEntity core, ReactorComponentBlockEntity component, Container fuel, ContainerData data) {
        super(DraconicNext.content().reactor.menu.get(), id);
        this.core = core; this.component = component; this.data = data;
        for (int row = 0; row < 3; row++) for (int column = 0; column < 9; column++) addSlot(new ColdSlot(inventory, column + row * 9 + 9, 13 + column * 18, 140 + row * 18, Slot.Section.INVENTORY));
        for (int column = 0; column < 9; column++) addSlot(new ColdSlot(inventory, column, 13 + column * 18, 198, Slot.Section.HOTBAR));
        for (int slot = 0; slot < 6; slot++) addSlot(new ColdSlot(fuel, slot, 183 + (slot % 3) * 18, slot < 3 ? 149 : 180, Slot.Section.CONTAINER) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
            @Override public boolean mayPickup(Player player) { return false; }
        });
        addDataSlots(data);
    }
    private class ColdSlot extends Slot {
        ColdSlot(Container container, int index, int x, int y, Section section) { super(container, index, x, y, section); }
        @Override public boolean isActive() { return phase() == ReactorPhase.COLD; }
    }

    public ReactorPhase phase() { return ReactorPhase.values()[Math.floorMod(data.get(0), ReactorPhase.values().length)]; }
    private boolean flag(int bit) { return (data.get(1) & 1 << bit) != 0; }
    public boolean failSafe() { return flag(0); }
    public boolean canCharge() { return flag(1); }
    public boolean canActivate() { return flag(2); }
    public boolean canStop() { return flag(3); }
    public boolean hasComponent() { return flag(4); }
    public ReactorController.Stability stability() {
        return ReactorController.Stability.values()[Math.floorMod(data.get(1) >> 5 & 7, ReactorController.Stability.values().length)];
    }
    public ReactorSignal signal() { return ReactorSignal.values()[Math.floorMod(data.get(2), ReactorSignal.values().length)]; }
    private long longValue(int index) {
        long value = 0;
        for (int part = 0; part < 4; part++) value |= ((long) data.get(3 + index * 4 + part) & 0xffff) << (part * 16);
        return value;
    }
    private double doubleValue(int index) { return Double.longBitsToDouble(longValue(index)); }
    public double temperature() { return doubleValue(0); }
    public double containment() { return doubleValue(1); }
    public double maxContainment() { return doubleValue(2); }
    public long reservoir() { return longValue(3); }
    public long maxReservoir() { return longValue(4); }
    public double fuel() { return doubleValue(5); }
    public double chaos() { return doubleValue(6); }
    public double generationRate() { return doubleValue(7); }
    public double containmentUpkeep() { return doubleValue(8); }
    public double fuelBurnRate() { return doubleValue(9); }
    public int explosionCountdown() { return (int) longValue(10); }
    public double flux() { return doubleValue(11); }
    public double drive() { return doubleValue(12); }
    public double stress() { return doubleValue(13); }

    @Override public boolean stillValid(Player player) {
        return core != null && !core.isRemoved() && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(core.getBlockPos())) <= 64 * 64 / 4.0;
    }
    @Override public boolean clickMenuButton(Player player, int button) {
        if (core == null || !(player instanceof ServerPlayer) || !stillValid(player) || !player.mayBuild()
                || !core.getLevel().mayInteract(player, core.getBlockPos())) return false;
        if (button >= SIGNAL && button < SIGNAL + ReactorSignal.values().length) {
            if (component == null || component.isRemoved()) return false;
            component.setSignal(ReactorSignal.values()[button - SIGNAL]);
            return true;
        }
        return switch (button) {
            case CHARGE -> core.charge();
            case ACTIVATE -> core.activate();
            case SHUTDOWN -> core.shutdown();
            case FAIL_SAFE -> { core.toggleFailSafe(); yield true; }
            case DRIVE_DOWN -> { core.adjustDrive(-0.05); yield true; }
            case DRIVE_UP -> { core.adjustDrive(0.05); yield true; }
            case DRIVE_DOWN_BIG -> { core.adjustDrive(-0.25); yield true; }
            case DRIVE_UP_BIG -> { core.adjustDrive(0.25); yield true; }
            default -> false;
        };
    }
    /** Fuel slot clicks: held fuel is inserted up to the core limit; an empty hand withdraws a slot. */
    @Override public void clicked(int slotIndex, int button, ContainerInput input, Player player) {
        if (slotIndex < 36 || slotIndex >= 42) {
            if (slotIndex >= 0 && slotIndex < 36 && phase() != ReactorPhase.COLD) return;
            super.clicked(slotIndex, button, input, player);
            return;
        }
        if (input != ContainerInput.PICKUP || core == null || !(player instanceof ServerPlayer) || phase() != ReactorPhase.COLD) return;
        var state = core.controller().snapshot();
        int free = ReactorController.FUEL_CAPACITY - (int) Math.ceil(state.fuel() + state.chaos());
        ItemStack held = getCarried();
        if (!held.isEmpty()) {
            int value; boolean chaos = false;
            if ((value = fuelValue(held.getItem(), false)) == 0) { value = fuelValue(held.getItem(), true); chaos = true; }
            if (value == 0) return;
            int insert = Math.min(Math.min(held.getCount(), free / value), button == 1 ? 1 : 64);
            if (insert > 0 && core.addFuel(chaos ? 0 : insert * value, chaos ? insert * value : 0)) held.shrink(insert);
            if (held.isEmpty()) setCarried(ItemStack.EMPTY);
        } else {
            ItemStack stack = slots.get(slotIndex).getItem().copy();
            if (stack.isEmpty()) return;
            boolean chaos = slotIndex - 36 >= 3;
            double value = stack.getCount() * (double) UNITS[(slotIndex - 36) % 3];
            if (core.addFuel(chaos ? 0 : -value, chaos ? -value : 0)) setCarried(stack);
        }
        broadcastChanges();
    }
    /** The chaos fragment for a unit: 0 large, 1 medium, 2 small. */
    static Item chaosItem(int unit) {
        return DraconicNext.content().items.get(new String[]{"chaos_fragment_large", "chaos_fragment_medium", "chaos_fragment_small"}[unit]).get();
    }
    /** Fuel units of one item: awakened draconium (fresh fuel) or, with {@code chaos}, a chaos fragment; 0 for anything else. */
    static int fuelValue(Item item, boolean chaos) {
        var items = DraconicNext.content().items;
        String[] names = chaos ? new String[]{"chaos_fragment_large", "chaos_fragment_medium", "chaos_fragment_small"}
                : new String[]{"draconic_block", "draconic_ingot", "awakened_nugget"};
        for (int i = 0; i < 3; i++) if (items.get(names[i]).get() == item) return UNITS[i];
        return 0;
    }
    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

    public static void open(ServerPlayer player, ReactorCoreBlockEntity core, ReactorComponentBlockEntity component) {
        player.openMenu(new MenuProvider() {
            @Override public Component getDisplayName() { return Component.translatable("gui.reactor.draconicReactor.txt"); }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player opener) {
                return new ReactorMenu(id, inventory, core, component, new FuelSlots(core), data(core, component));
            }
        });
    }
    /** Read-only view of installed fuel as item stacks. */
    private record FuelSlots(ReactorCoreBlockEntity core) implements Container {
        @Override public int getContainerSize() { return 6; }
        @Override public boolean isEmpty() { var state = core.controller().snapshot(); return state.fuel() + state.chaos() < 16; }
        @Override public ItemStack getItem(int slot) {
            var state = core.controller().snapshot();
            int fuel = (int) Math.floor(slot < 3 ? state.fuel() : state.chaos());
            int unit = slot % 3;
            int count = unit == 0 ? fuel / 1296 : unit == 1 ? fuel % 1296 / 144 : fuel % 1296 % 144 / 16;
            if (count == 0) return ItemStack.EMPTY;
            String name = slot < 3 ? new String[]{"draconic_block", "draconic_ingot", "awakened_nugget"}[unit]
                    : new String[]{"chaos_fragment_large", "chaos_fragment_medium", "chaos_fragment_small"}[unit];
            return new ItemStack(DraconicNext.content().items.get(name).get(), count);
        }
        @Override public ItemStack removeItem(int slot, int count) { return ItemStack.EMPTY; }
        @Override public ItemStack removeItemNoUpdate(int slot) { return ItemStack.EMPTY; }
        @Override public void setItem(int slot, ItemStack stack) {}
        @Override public int getMaxStackSize() { return 64; }
        @Override public void setChanged() { core.setChanged(); }
        @Override public boolean stillValid(Player player) { return !core.isRemoved(); }
        @Override public void clearContent() {}
    }
    private static ContainerData data(ReactorCoreBlockEntity core, ReactorComponentBlockEntity component) {
        return new ContainerData() {
            @Override public int get(int index) {
                var controller = core.controller();
                var state = controller.snapshot();
                if (index == 0) return state.phase().ordinal();
                if (index == 1) return (state.failSafe() ? 1 : 0) | (controller.canCharge() ? 2 : 0) | (controller.canActivate() ? 4 : 0)
                        | (controller.canStop() ? 8 : 0) | (component != null && !component.isRemoved() ? 16 : 0) | controller.stability().ordinal() << 5;
                if (index == 2) return component == null ? 0 : component.signal().ordinal();
                int value = (index - 3) / 4, part = (index - 3) % 4;
                var rates = core.rates();
                long bits = switch (value) {
                    case 0 -> Double.doubleToLongBits(state.temperature());
                    case 1 -> Double.doubleToLongBits(state.containment());
                    case 2 -> Double.doubleToLongBits(state.maxContainment());
                    case 3 -> state.reservoir();
                    case 4 -> state.maxReservoir();
                    case 5 -> Double.doubleToLongBits(state.fuel());
                    case 6 -> Double.doubleToLongBits(state.chaos());
                    case 7 -> Double.doubleToLongBits(rates.generation());
                    case 8 -> Double.doubleToLongBits(rates.containmentUpkeep());
                    case 9 -> Double.doubleToLongBits(rates.fuelBurn());
                    case 10 -> core.explosionCountdown();
                    case 11 -> Double.doubleToLongBits(state.flux());
                    case 12 -> Double.doubleToLongBits(state.drive());
                    default -> Double.doubleToLongBits(state.stress());
                };
                return (int) (bits >>> (part * 16)) & 0xffff;
            }
            @Override public void set(int index, int value) { /* Server values come only from the reactor. */ }
            @Override public int getCount() { return DATA; }
        };
    }
}
