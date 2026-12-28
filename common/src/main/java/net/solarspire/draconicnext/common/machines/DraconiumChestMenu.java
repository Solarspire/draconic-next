package net.solarspire.draconicnext.common.machines;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import java.util.List;

/**
 * Draconium chest menu: 260 storage slots, the five smelter lanes, capacitor, core, a persistent 3x3 crafting grid and
 * the player inventory (hotbar first), at the positions printed on {@code draconium_chest.png}.
 */
public final class DraconiumChestMenu extends AbstractContainerMenu {
    public static final int RESULT = DraconiumChestBlockEntity.SIZE, GRID = RESULT + 1, PLAYER = GRID + 9, END = PLAYER + 36;
    public static final int WIDTH = 480, HEIGHT = 266;
    /** Button ids: auto-smelt modes use their ordinal, colours are {@code COLOUR_FLAG | rgb}. */
    public static final int COLOUR_FLAG = 0x1000000;
    private static final int DATA_COUNT = 17;
    private final Container chest;
    private final CraftingContainer grid;
    private final ResultContainer result = new ResultContainer();
    private final ContainerData data;
    private final Player player;
    private final DraconiumChestBlockEntity machine;
    /** Server: the grid contents the result slot was computed from. */
    private final NonNullList<ItemStack> craftedFrom = NonNullList.withSize(9, ItemStack.EMPTY);

    public DraconiumChestMenu(int id, Inventory inventory) {
        this(id, inventory, null, new SimpleContainer(DraconiumChestBlockEntity.SIZE), new SimpleContainerData(DATA_COUNT));
    }
    private DraconiumChestMenu(int id, Inventory inventory, DraconiumChestBlockEntity machine, Container chest, ContainerData data) {
        super(MachinesContent.get().chestMenu.get(), id);
        this.chest = chest; this.data = data; this.player = inventory.player; this.machine = machine;
        this.grid = machine == null ? new TransientCraftingContainer(this, 3, 3) : new ChestGrid(machine.crafting, this, machine);
        checkContainerSize(chest, DraconiumChestBlockEntity.SIZE);
        checkContainerDataCount(data, DATA_COUNT);
        chest.startOpen(player);
        for (int row = 0; row < 10; row++) for (int column = 0; column < 26; column++) {
            addSlot(new ValidSlot(chest, column + row * 26, 7 + column * 18, 7 + row * 18, 99));
        }
        for (int slot = 0; slot < 5; slot++) addSlot(new ValidSlot(chest, DraconiumChestBlockEntity.FIRST_FURNACE + slot, 45 + slot * 18, 207, 99));
        addSlot(new ValidSlot(chest, DraconiumChestBlockEntity.CAPACITOR, 8, 245, 1));
        addSlot(new ValidSlot(chest, DraconiumChestBlockEntity.CORE, 17, 207, 1));
        addSlot(new ResultSlot(player, grid, result, 0, 428, 216) {
            @Override public boolean mayPickup(Player taker) { return resultCurrent() && super.mayPickup(taker); }
        });
        for (int row = 0; row < 3; row++) for (int column = 0; column < 3; column++) addSlot(new Slot(grid, column + row * 3, 334 + column * 18, 198 + row * 18, Slot.Section.INPUT));
        for (int column = 0; column < 9; column++) addSlot(new Slot(inventory, column, 161 + column * 18, 245, Slot.Section.HOTBAR));
        for (int row = 0; row < 3; row++) for (int column = 0; column < 9; column++) addSlot(new Slot(inventory, column + row * 9 + 9, 161 + column * 18, 189 + row * 18, Slot.Section.INVENTORY));
        addDataSlots(data);
        if (machine != null) slotsChanged(grid);
    }

    public long energy() { return longData(0); }
    public long capacity() { return longData(4); }
    public double smeltProgress() { return data.get(8) / 1000D; }
    /** Smelter heat share, 0..1. */
    public double heat() { return data.get(9) / 1000D; }
    public DraconiumChestBlockEntity.AutoSmeltMode mode() { return DraconiumChestBlockEntity.AutoSmeltMode.values()[Math.clamp(data.get(10), 0, 3)]; }
    public int colour() { return (data.get(11) & 0xffff) | (data.get(12) & 0xff) << 16; }
    public int energyPerItem() { return data.get(13) & 0xffff; }
    public int cycleTicks() { return data.get(14) & 0xffff; }
    public boolean coreInstalled() { return data.get(15) != 0; }
    public int upkeep() { return data.get(16) & 0xffff; }
    private long longData(int offset) {
        long value = 0;
        for (int part = 0; part < 4; part++) value |= ((long) data.get(offset + part) & 0xffff) << (part * 16);
        return value;
    }

    @Override public boolean stillValid(Player player) { return chest.stillValid(player); }
    @Override public void removed(Player player) {
        super.removed(player);
        chest.stopOpen(player);
    }
    @Override public void slotsChanged(Container container) {
        if (container == grid) updateResult();
        super.slotsChanged(container);
    }
    /** The grid is shared by everyone viewing the chest, so another menu may have changed it since the last look. */
    @Override public void broadcastChanges() {
        for (int slot = 0; slot < craftedFrom.size(); slot++) {
            if (!ItemStack.matches(craftedFrom.get(slot), grid.getItem(slot))) {
                updateResult();
                break;
            }
        }
        super.broadcastChanges();
    }
    /** Server authority for taking: false when the shown result is not what the grid yields now (it is replaced). */
    private boolean resultCurrent() {
        if (!(player instanceof ServerPlayer)) return true;
        ItemStack shown = result.getItem(0).copy();
        updateResult();
        return ItemStack.matches(shown, result.getItem(0));
    }
    private void updateResult() {
        if (player instanceof ServerPlayer server && server.level() instanceof ServerLevel level) {
            for (int slot = 0; slot < craftedFrom.size(); slot++) craftedFrom.set(slot, grid.getItem(slot).copy());
            var input = grid.asCraftInput();
            ItemStack output = ItemStack.EMPTY;
            var recipe = level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, level);
            if (recipe.isPresent() && result.setRecipeUsed(server, recipe.get())) {
                ItemStack crafted = recipe.get().value().assemble(input);
                if (crafted.isItemEnabled(level.enabledFeatures())) output = crafted;
            }
            if (!ItemStack.matches(result.getItem(0), output)) result.setItem(0, output);
        }
    }
    @Override public boolean clickMenuButton(Player player, int button) {
        if (machine == null || !(player instanceof ServerPlayer) || !stillValid(player) || !player.mayBuild()
                || !machine.getLevel().mayInteract(player, machine.getBlockPos())) return false;
        if (button >= 0 && button < DraconiumChestBlockEntity.AutoSmeltMode.values().length) {
            machine.setMode(DraconiumChestBlockEntity.AutoSmeltMode.values()[button]);
            return true;
        }
        if ((button & ~0xFFFFFF) == COLOUR_FLAG) {
            machine.setColour(button & 0xFFFFFF);
            return true;
        }
        return false;
    }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack original = slot.getItem(), copy = original.copy();
        if (index == RESULT) {
            original.getItem().onCraftedBy(original, player);
            if (!moveItemStackTo(original, PLAYER, END, true) && !moveItemStackTo(original, 0, DraconiumChestBlockEntity.CHEST_SLOTS, false)) return ItemStack.EMPTY;
            slot.onQuickCraft(original, copy);
        } else if (index < DraconiumChestBlockEntity.CHEST_SLOTS) {
            if (!moveItemStackTo(original, PLAYER, END, false)) return ItemStack.EMPTY;
        } else if (index == DraconiumChestBlockEntity.CAPACITOR || index == DraconiumChestBlockEntity.CORE) {
            if (!moveItemStackTo(original, PLAYER, END, false) && !moveItemStackTo(original, 0, DraconiumChestBlockEntity.CHEST_SLOTS, false)) return ItemStack.EMPTY;
        } else if (index < PLAYER) {
            if (!moveItemStackTo(original, 0, DraconiumChestBlockEntity.CHEST_SLOTS, false) && !moveItemStackTo(original, PLAYER, END, false)) return ItemStack.EMPTY;
        } else if (!DraconiumChestBlockEntity.storable(original) || !moveItemStackTo(original, 0, DraconiumChestBlockEntity.CHEST_SLOTS, false)) {
            return ItemStack.EMPTY;
        }
        if (original.isEmpty()) slot.setByPlayer(ItemStack.EMPTY); else slot.setChanged();
        if (original.getCount() == copy.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, original);
        if (index == RESULT) player.drop(original, false, net.minecraft.util.Prediction.PREDICTED);
        return copy;
    }

    public static void open(ServerPlayer player, DraconiumChestBlockEntity chest) {
        player.openMenu(new MenuProvider() {
            @Override public Component getDisplayName() { return Component.translatable("block.draconicnext.draconium_chest"); }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
                return forChest(id, inventory, chest);
            }
        });
    }
    /** The server menu of a placed chest. */
    public static DraconiumChestMenu forChest(int id, Inventory inventory, DraconiumChestBlockEntity chest) {
        return new DraconiumChestMenu(id, inventory, chest, chest, chestData(chest));
    }
    private static ContainerData chestData(DraconiumChestBlockEntity chest) {
        return new ContainerData() {
            @Override public int get(int index) {
                if (index < 8) {
                    long value = index < 4 ? chest.energy().amount() : chest.energy().limits().capacity();
                    return (int) (value >>> ((index % 4) * 16)) & 0xffff;
                }
                return switch (index) {
                    case 8 -> (int) Math.round(chest.smeltProgress() * 1000);
                    case 9 -> chest.heat();
                    case 10 -> chest.mode().ordinal();
                    case 11 -> chest.colour() & 0xffff;
                    case 12 -> chest.colour() >>> 16 & 0xff;
                    case 13 -> (int) Math.min(0xffff, chest.profile().energyPerItem());
                    case 14 -> chest.profile().cycleTicks() & 0xffff;
                    case 15 -> chest.getItem(DraconiumChestBlockEntity.CORE).isEmpty() ? 0 : 1;
                    case 16 -> (int) Math.min(0xffff, chest.profile().upkeepPerTick());
                    default -> 0;
                };
            }
            @Override public void set(int index, int value) { /* Server values come only from the chest. */ }
            @Override public int getCount() { return DATA_COUNT; }
        };
    }

    /** Validating slot with a per-slot stack limit (capacitor and core hold one item). */
    private static final class ValidSlot extends Slot {
        private final int limit;
        ValidSlot(Container container, int slot, int x, int y, int limit) { super(container, slot, x, y, Section.CONTAINER); this.limit = limit; }
        @Override public boolean mayPlace(ItemStack stack) { return container.canPlaceItem(getContainerSlot(), stack); }
        @Override public int getMaxStackSize() { return Math.min(limit, super.getMaxStackSize()); }
        @Override public int getMaxStackSize(ItemStack stack) { return Math.min(limit, super.getMaxStackSize(stack)); }
    }

    /** Crafting grid stored in the chest, so items stay in the grid when the menu closes. */
    private static final class ChestGrid implements CraftingContainer {
        private final NonNullList<ItemStack> items;
        private final AbstractContainerMenu menu;
        private final DraconiumChestBlockEntity owner;
        ChestGrid(NonNullList<ItemStack> items, AbstractContainerMenu menu, DraconiumChestBlockEntity owner) { this.items = items; this.menu = menu; this.owner = owner; }
        @Override public int getWidth() { return 3; }
        @Override public int getHeight() { return 3; }
        @Override public List<ItemStack> getItems() { return List.copyOf(items); }
        @Override public int getContainerSize() { return items.size(); }
        @Override public boolean isEmpty() { return items.stream().allMatch(ItemStack::isEmpty); }
        @Override public ItemStack getItem(int slot) { return slot >= 0 && slot < items.size() ? items.get(slot) : ItemStack.EMPTY; }
        @Override public ItemStack removeItemNoUpdate(int slot) { return ContainerHelper.takeItem(items, slot); }
        @Override public ItemStack removeItem(int slot, int count) {
            ItemStack removed = ContainerHelper.removeItem(items, slot, count);
            if (!removed.isEmpty()) { owner.setChanged(); menu.slotsChanged(this); }
            return removed;
        }
        @Override public void setItem(int slot, ItemStack stack) {
            items.set(slot, stack);
            owner.setChanged();
            menu.slotsChanged(this);
        }
        @Override public void setChanged() { owner.setChanged(); }
        @Override public boolean stillValid(Player player) { return owner.stillValid(player); }
        @Override public void clearContent() { items.clear(); owner.setChanged(); }
        @Override public void fillStackedContents(StackedItemContents contents) { for (ItemStack stack : items) contents.accountSimpleStack(stack); }
    }
}
