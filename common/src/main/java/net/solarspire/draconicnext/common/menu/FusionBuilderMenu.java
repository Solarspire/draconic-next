package net.solarspire.draconicnext.common.menu;

import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.solarspire.draconicnext.common.DraconicNext;
import java.util.List;

/**
 * Fusion recipe builder ({@code /de_fusion_builder}): a catalyst, a result and 18 ingredient slots above the player's
 * inventory. The recipe slots hold copies only: clicking one with an item sets it, no item is ever taken or given.
 */
public final class FusionBuilderMenu extends AbstractContainerMenu {
    public static final int CATALYST = 0, RESULT = 1, INGREDIENTS = 2, RECIPE_SLOTS = 20;
    private final SimpleContainer recipe = new SimpleContainer(RECIPE_SLOTS);

    public FusionBuilderMenu(int id, Inventory inventory) {
        super(DraconicNext.content().fusionBuilderMenu.get(), id);
        addSlot(new CopySlot(recipe, CATALYST, 62, 20));
        addSlot(new CopySlot(recipe, RESULT, 122, 20));
        for (int i = 0; i < RECIPE_SLOTS - INGREDIENTS; i++) addSlot(new CopySlot(recipe, INGREDIENTS + i, 20 + i % 9 * 18, 44 + i / 9 * 18));
        for (int y = 0; y < 3; y++) for (int x = 0; x < 9; x++) addSlot(new Slot(inventory, x + y * 9 + 9, 20 + 18 * x, 142 + y * 18, Slot.Section.INVENTORY));
        for (int x = 0; x < 9; x++) addSlot(new Slot(inventory, x, 20 + 18 * x, 200, Slot.Section.HOTBAR));
    }
    public static void open(ServerPlayer player) {
        player.openMenu(new SimpleMenuProvider((id, inventory, owner) -> new FusionBuilderMenu(id, inventory), Component.translatable("gui.draconicnext.fusion_builder")));
    }
    /** The same right as the command that opens it. */
    public static boolean allowed(ServerPlayer player) { return Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_ADMINS).test(player.createCommandSourceStack()); }

    public ItemStack catalyst() { return recipe.getItem(CATALYST); }
    public ItemStack result() { return recipe.getItem(RESULT); }
    public List<ItemStack> ingredients() { return recipe.getItems().subList(INGREDIENTS, RECIPE_SLOTS); }

    @Override public boolean stillValid(Player player) { return true; }
    @Override public void clicked(int slot, int button, ContainerInput input, Player player) {
        if (slot < 0 || slot >= RECIPE_SLOTS) {
            // A double click would otherwise gather the copies onto the cursor.
            if (input != ContainerInput.PICKUP_ALL) super.clicked(slot, button, input, player);
            return;
        }
        ItemStack held = input == ContainerInput.SWAP && button >= 0 && button < 9 ? player.getInventory().getItem(button) : getCarried();
        if (input == ContainerInput.PICKUP || input == ContainerInput.SWAP) set(slot, held, button);
        else if (input == ContainerInput.QUICK_MOVE || input == ContainerInput.THROW) recipe.setItem(slot, ItemStack.EMPTY);
    }
    /** Left click sets the held stack, right click one item; with an empty hand left clears and right adds one. */
    private void set(int slot, ItemStack held, int button) {
        ItemStack current = recipe.getItem(slot);
        boolean counted = slot < INGREDIENTS;
        if (!held.isEmpty()) recipe.setItem(slot, held.copyWithCount(counted && button != 1 ? held.getCount() : 1));
        else if (button == 1 && counted && !current.isEmpty()) recipe.setItem(slot, current.copyWithCount(Math.min(current.getCount() + 1, current.getMaxStackSize())));
        else recipe.setItem(slot, ItemStack.EMPTY);
    }
    /** Shift-click in the inventory copies the item into the first empty ingredient slot. */
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index < RECIPE_SLOTS || !slots.get(index).hasItem()) return ItemStack.EMPTY;
        for (int i = INGREDIENTS; i < RECIPE_SLOTS; i++) {
            if (!recipe.getItem(i).isEmpty()) continue;
            recipe.setItem(i, slots.get(index).getItem().copyWithCount(1));
            break;
        }
        return ItemStack.EMPTY;
    }
    @Override public boolean canDragTo(Slot slot) { return !(slot instanceof CopySlot) && super.canDragTo(slot); }

    private static final class CopySlot extends Slot {
        CopySlot(SimpleContainer container, int index, int x, int y) { super(container, index, x, y, Slot.Section.CONTAINER); }
        @Override public boolean mayPickup(Player player) { return false; }
        @Override public boolean mayPlace(ItemStack stack) { return false; }
    }
}
