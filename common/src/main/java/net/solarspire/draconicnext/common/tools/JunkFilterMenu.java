package net.solarspire.draconicnext.common.tools;

import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * Junk filter menu: hotbar (0-8), main inventory (9-35) and 9 filter slots per row (36+) placed to match the filter
 * GUI texture, backed by the configured tool's {@code junk_filter} component. There is one menu type per
 * row count so the client builds the same slots. Slots hold one item each and no duplicates; the tool itself is locked.
 */
public final class JunkFilterMenu extends AbstractContainerMenu {
    public static final int PLAYER_SLOTS = 36;
    private final ItemStack tool;
    private final Container filter;
    private final int rows;

    /** Client constructor. */
    public JunkFilterMenu(int id, Inventory inventory, int rows) { this(id, inventory, rows, new SimpleContainer(rows * 9) {
        @Override public int getMaxStackSize() { return 1; }
    }, ItemStack.EMPTY); }
    private JunkFilterMenu(int id, Inventory inventory, int rows, Container filter, ItemStack tool) {
        super(ToolsContent.get().junkFilterMenus.get(rows - 1).get(), id);
        this.tool = tool;
        this.filter = filter;
        this.rows = rows;
        int playerY = 29 + rows * 18;
        for (int x = 0; x < 9; x++) addSlot(new Slot(inventory, x, 8 + 18 * x, playerY + 54 + 4, Slot.Section.HOTBAR));
        for (int y = 0; y < 3; y++) for (int x = 0; x < 9; x++) addSlot(new Slot(inventory, x + y * 9 + 9, 8 + 18 * x, playerY + y * 18, Slot.Section.INVENTORY));
        for (int i = 0; i < rows * 9; i++) addSlot(new Slot(filter, i, 8 + i % 9 * 18, 21 + i / 9 * 18, Slot.Section.CONTAINER));
    }
    public static void open(ServerPlayer player, ItemStack tool, ToolItem item) {
        int rows = Math.clamp(item.junkFilterSlots() / 9, 1, 3);
        player.openMenu(new SimpleMenuProvider((id, inventory, owner) -> new JunkFilterMenu(id, inventory, rows, new FilterContainer(rows * 9, tool), tool),
                Component.translatable("gui.de.junkFilter.name")));
    }
    public int rows() { return rows; }

    /** The filter stays open while the same tool stack is anywhere in the player's inventory (it may be configured from any slot). */
    @Override public boolean stillValid(Player player) {
        if (tool.isEmpty()) return false;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) if (inventory.getItem(i) == tool) return true;
        return false;
    }
    @Override public void clicked(int slot, int button, ContainerInput input, Player player) {
        if (!tool.isEmpty() && slot >= 0 && slot < slots.size() && slots.get(slot).getItem() == tool) return;
        if (!tool.isEmpty() && input == ContainerInput.SWAP && player.getInventory().getItem(button) == tool) return;
        super.clicked(slot, button, input, player);
        // Filters hold no duplicates; return any to the player.
        for (int i = 0; i < filter.getContainerSize(); i++) {
            ItemStack stack = filter.getItem(i);
            if (stack.isEmpty()) continue;
            for (int j = 0; j < i; j++) {
                if (ItemStack.isSameItemSameComponents(stack, filter.getItem(j))) {
                    player.getInventory().placeItemBackInInventory(filter.removeItemNoUpdate(i), net.minecraft.util.Prediction.SERVER_ONLY);
                    break;
                }
            }
        }
        filter.setChanged();
    }
    /** Shift-click: filter slots to the player inventory, player slots into the filter. */
    @Override public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem() || slot.getItem() == tool) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), result = stack.copy();
        if (index >= PLAYER_SLOTS) {
            if (!moveItemStackTo(stack, 0, PLAYER_SLOTS, false)) return ItemStack.EMPTY;
        } else {
            // One of each item: only into the first free filter slot, and never as a duplicate.
            Slot free = null;
            for (int i = PLAYER_SLOTS; i < slots.size(); i++) {
                ItemStack existing = slots.get(i).getItem();
                if (ItemStack.isSameItemSameComponents(existing, stack)) return ItemStack.EMPTY;
                if (existing.isEmpty() && free == null) free = slots.get(i);
            }
            if (free == null) return ItemStack.EMPTY;
            free.setByPlayer(stack.split(1));
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return result;
    }

    private static final class FilterContainer extends SimpleContainer {
        private final ItemStack tool;
        FilterContainer(int size, ItemStack tool) {
            super(size);
            this.tool = tool;
            NonNullList<ItemStack> items = getItems();
            tool.getOrDefault(ToolsContent.get().junkFilter.get(), ItemContainerContents.EMPTY).copyInto(items);
        }
        @Override public int getMaxStackSize() { return 1; }
        @Override public void setChanged() {
            super.setChanged();
            tool.set(ToolsContent.get().junkFilter.get(), ItemContainerContents.fromItems(getItems()));
        }
    }
}
