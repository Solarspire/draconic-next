package net.solarspire.draconicnext.common.transport.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ui.Button;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Hint;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.Sheet;
import net.solarspire.draconicnext.common.client.ui.TextInput;
import net.solarspire.draconicnext.common.client.ui.UiScreen;
import net.solarspire.draconicnext.common.transport.AdvancedDislocatorData;
import net.solarspire.draconicnext.common.transport.AdvancedDislocatorItem;
import net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload;
import net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.Action;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.List;

/**
 * Advanced dislocator destinations on the dislocator panel: twelve visible rows (left click selects, right click
 * travels, the padlock protects), scroll arrows and bar, the selected destination's coordinates, fuel with a low-fuel
 * warning and the edit buttons. Renaming or adding opens a name field above the panel. The visible window follows the
 * server-held selection; every change is an {@link AdvancedDislocatorPayload}.
 */
public final class AdvancedDislocatorScreen extends UiScreen {
    private static final Sheet ART = Sheet.gui("dislocator_advanced");
    private static final int W = 182, H = 141, ROWS = 12, ROW_H = 11, BAR_H = 99;
    private enum Edit { NONE, RENAME, ADD }
    private int left, top, first, followed = -1;
    private Edit edit = Edit.NONE;
    private TextInput name;
    private Button rename, setHere, remove, up, down, addNew, addFuel, cancel;

    public AdvancedDislocatorScreen() { super(Component.translatable("item.draconicnext.dislocator_advanced")); }
    private ItemStack held() { return minecraft.player == null ? ItemStack.EMPTY : AdvancedDislocatorItem.held(minecraft.player); }
    private AdvancedDislocatorData data() { return AdvancedDislocatorItem.data(held()); }
    private static void send(Action action, int index, int value) { DraconicNext.platform().sendToServer(AdvancedDislocatorPayload.of(action, index, value)); }
    private static void send(Action action, int index, String text) { DraconicNext.platform().sendToServer(new AdvancedDislocatorPayload(action, index, 0, text)); }

    @Override protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        rename = side(45, 66, "button.de.rename.txt", this::renamePressed);
        setHere = side(58, 66, "button.de.setHere.txt", () -> send(Action.SET_HERE, data().selected(), 0));
        remove = side(71, 66, "button.de.remove.txt", () -> send(Action.REMOVE, data().selected(), 0));
        up = addRenderableWidget(Button.vanilla(left + 112, top + 99, 33, 12, Fmt.tr("button.de.UP.txt")).onPress(() -> send(Action.MOVE, data().selected(), 1)));
        down = addRenderableWidget(Button.vanilla(left + 146, top + 99, 33, 12, Fmt.tr("button.de.DOWN.txt")).onPress(() -> send(Action.MOVE, data().selected(), 0)));
        addNew = side(112, 66, "button.de.addNew.txt", this::addPressed);
        addFuel = side(125, 66, "button.de.addFuel.txt", this::fuelPressed);
        cancel = addRenderableWidget(Button.vanilla(left + W - 63, top - 15, 60, 15, Fmt.tr("button.de.cancel.txt")).onPress(this::endEdit));
        name = addRenderableWidget(new TextInput(left + 3, top - 14, W - 67, 12, true).colours(0xFF000000, 0xFF000000).maxLength(AdvancedDislocatorData.MAX_NAME));
        name.setTextColor(0xFFFFFFFF);
        name.setTextColorUneditable(0xFFFFFFFF);
        name.setResponder(text -> refresh());
        name.setVisible(edit != Edit.NONE);
        cancel.setVisible(edit != Edit.NONE);
        hints.add(new Hint(left + 17, top + 6, 80, ROWS * ROW_H, () -> List.of(Component.translatable("info.de.rightClickToTeleport.txt"))).delay(0)
                .when(() -> rowAt(lastMouseX, lastMouseY) >= 0));
        refresh();
    }
    private Button side(int y, int width, String key, Runnable action) {
        return addRenderableWidget(Button.vanilla(left + 112, top + y, width, 12, Fmt.tr(key)).onPress(action));
    }

    // region editing

    private void renamePressed() {
        if (edit == Edit.RENAME) {
            if (!name.getValue().isEmpty()) { send(Action.RENAME, data().selected(), name.getValue()); endEdit(); }
            return;
        }
        var selected = data().selectedEntry();
        if (selected != null && edit == Edit.NONE) beginEdit(Edit.RENAME, selected.name());
    }
    private void addPressed() {
        if (edit == Edit.ADD) {
            if (!name.getValue().isEmpty()) { send(Action.ADD, 0, name.getValue()); endEdit(); }
            return;
        }
        var player = minecraft.player;
        if (edit != Edit.NONE || player == null) return;
        beginEdit(Edit.ADD, player.level().dimension().identifier().getPath() + " " + player.getBlockX() + " " + player.getBlockY() + " " + player.getBlockZ());
    }
    private void fuelPressed() {
        var player = minecraft.player;
        if (player == null) return;
        if (!player.getInventory().contains(stack -> stack.is(Items.ENDER_PEARL))) {
            player.sendSystemMessage(Component.translatable("msg.teleporterOutOfPearls.txt"));
            return;
        }
        send(Action.ADD_FUEL, 0, minecraft.hasShiftDown() ? 1 : 0);
    }
    private void beginEdit(Edit mode, String initial) {
        edit = mode;
        name.setVisible(true);
        name.setValue(initial.length() > AdvancedDislocatorData.MAX_NAME ? initial.substring(0, AdvancedDislocatorData.MAX_NAME) : initial);
        name.moveCursorToEnd(false);
        name.setHighlightPos(0);
        setFocused(name);
        name.setFocused(true);
        cancel.setVisible(true);
        refresh();
    }
    private void endEdit() {
        edit = Edit.NONE;
        name.setVisible(false);
        name.setFocused(false);
        cancel.setVisible(false);
        refresh();
    }

    @Override protected void refresh() {
        if (rename == null) return;
        var player = minecraft.player;
        if (ticks > 0 && (player == null || !player.isAlive() || held().isEmpty())) { onClose(); return; }
        var data = data();
        var selected = data.selectedEntry();
        int count = data.destinations().size();
        boolean editable = selected != null && !selected.locked();
        rename.disabled = setHere.disabled = remove.disabled = !editable;
        if (edit == Edit.RENAME) rename.disabled = name.getValue().isEmpty();
        up.disabled = selected == null || data.selected() <= 0;
        down.disabled = selected == null || data.selected() >= count - 1;
        rename.label(Fmt.tr(edit == Edit.RENAME ? "button.de.commit.txt" : "button.de.rename.txt"));
        addNew.label(Fmt.tr(edit == Edit.ADD ? "button.de.commit.txt" : "button.de.addNew.txt"));
        addNew.disabled = edit == Edit.ADD ? name.getValue().isEmpty() : count >= AdvancedDislocatorData.MAX_DESTINATIONS;
        addFuel.disabled = data.fuel() >= AdvancedDislocatorData.MAX_FUEL;
    }
    @Override public boolean isInGameUi() { return true; }

    // endregion
    // region list window

    /** First visible row: clamped to the list and moved to show the selection whenever it changes. */
    private int window(AdvancedDislocatorData data) {
        int lastFirst = Math.max(0, data.destinations().size() - ROWS);
        if (data.selected() != followed) {
            followed = data.selected();
            if (followed < first) first = Math.max(0, followed);
            else if (followed >= first + ROWS) first = followed - ROWS + 1;
        }
        first = Math.clamp(first, 0, lastFirst);
        return first;
    }
    private int visibleRows(AdvancedDislocatorData data) { return Math.min(ROWS, data.destinations().size() - window(data)); }
    private int lastMouseX, lastMouseY;
    /** Index of the destination under the pointer, or -1. */
    private int rowAt(double mouseX, double mouseY) {
        var data = data();
        int localX = (int) mouseX - left, localY = (int) mouseY - top;
        for (int row = 0; row < visibleRows(data); row++) if (Paint.inside(localX, localY, 17, 6 + row * ROW_H, 80, 10)) return window(data) + row;
        return -1;
    }

    // endregion
    // region paint

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        lastMouseX = mouseX; lastMouseY = mouseY;
        var data = data();
        int count = data.destinations().size(), firstRow = window(data), lastFirst = Math.max(0, count - ROWS);
        int localX = mouseX - left, localY = mouseY - top;
        art(g, 0, 0, 0, 0, W, H);
        int fuel = data.fuel(), cost = minecraft.player == null ? 1 : Math.max(1, AdvancedDislocatorItem.selectedCost(held(), minecraft.player));
        if (fuel < cost) { if (ticks / 8 % 2 == 0) art(g, 169, 86, 40, 150, 7, 7); }
        else if (fuel < cost * 4) art(g, 169, 86, 40, 143, 7, 7);
        art(g, 4, 4, 0, firstRow > 0 ? (Paint.inside(localX, localY, 4, 4, 13, 15) ? 158 : 143) : 173, 13, 15);
        art(g, 4, 122, 13, firstRow < lastFirst ? (Paint.inside(localX, localY, 4, 122, 13, 15) ? 158 : 143) : 173, 13, 15);
        int bar = count <= ROWS ? BAR_H : Math.max(8, BAR_H * ROWS / count);
        int barTop = 21 + (lastFirst == 0 ? 0 : (BAR_H - bar) * firstRow / lastFirst);
        art(g, 5, barTop, 182, 0, 11, bar);
        art(g, 5, barTop + bar - 1, 182, 98, 11, 1);
        for (int row = 0; row < visibleRows(data); row++) {
            int index = firstRow + row, rowY = row * ROW_H;
            if (index == data.selected() || Paint.inside(localX, localY, 17, 6 + rowY, 80, 10)) art(g, 19, 5 + rowY, 0, 188, 80, 10);
            var entry = data.entry(index);
            if (entry.locked()) art(g, 102, 7 + rowY, 26, Paint.inside(localX, localY, 102, 7 + rowY, 6, 6) ? 149 : 143, 6, 6);
            else art(g, 101, 7 + rowY, 32, Paint.inside(localX, localY, 101, 7 + rowY, 8, 7) ? 150 : 143, 8, 7);
            Paint.text(g, Paint.fit(entry.name(), 80, "..."), left + 21, top + 7 + rowY, index == data.selected() ? 0x3A0060 : 0x000000, false);
        }
        var selected = data.selectedEntry();
        if (selected != null) {
            var target = selected.destination();
            String gold = ChatFormatting.GOLD.toString();
            Paint.text(g, gold + "X: " + (int) Math.floor(target.x()), left + 114, top + 7, 0, false);
            Paint.text(g, gold + "Y: " + (int) Math.floor(target.y()), left + 114, top + 16, 0, false);
            Paint.text(g, gold + "Z: " + (int) Math.floor(target.z()), left + 114, top + 25, 0, false);
            Paint.text(g, gold + target.dimension().identifier().getPath(), left + 114, top + 34, 0, false);
        }
        ChatFormatting fuelColour = fuel < cost ? ChatFormatting.DARK_RED : fuel < cost * 4 ? ChatFormatting.YELLOW : ChatFormatting.GREEN;
        Paint.text(g, fuelColour + Fmt.tr("info.teleporterInfFuel.txt") + " " + fuel, left + 115, top + 87, 0, false);
        if (name.isVisible()) Paint.fill(g, name.getX() - 1, name.getY() - 1, name.getWidth() + 2, name.getHeight() + 2, 0xFFA0A0A0);
    }
    private void art(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) { ART.draw(g, left + x, top + y, u, v, w, h); }

    // endregion
    // region input

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (name.isVisible() && !name.isMouseOver(event.x(), event.y())) name.setFocused(false);
        if (super.mouseClicked(event, doubleClick)) {
            // The clicked button takes the focus; while a name is being edited, typing still goes to the name.
            if (edit != Edit.NONE) setFocused(name);
            return true;
        }
        var data = data();
        int firstRow = window(data);
        int localX = (int) event.x() - left, localY = (int) event.y() - top;
        if (Paint.inside(localX, localY, 3, 5, 13, 15)) { first = Math.max(0, firstRow - 1); return true; }
        if (Paint.inside(localX, localY, 3, 123, 13, 15)) { first = firstRow + 1; return true; }
        for (int row = 0; row < visibleRows(data); row++) {
            int index = firstRow + row;
            if (Paint.inside(localX, localY, 17, 6 + row * ROW_H, 80, 10)) {
                if (edit == Edit.RENAME) return true;
                if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) send(Action.SELECT, index, 0);
                else if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) send(Action.TELEPORT, index, 0);
                return true;
            }
            if (Paint.inside(localX, localY, 99, 8 + row * ROW_H, 8, 7)) {
                send(Action.LOCK, index, data.entry(index).locked() ? 0 : 1);
                return true;
            }
        }
        return false;
    }
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) first = Math.max(0, window(data()) - (int) Math.signum(scrollY));
        return true;
    }
    /** Enter commits an edit; the inventory key closes unless the name field is taking keys. */
    @Override public boolean keyPressed(KeyEvent event) {
        if (edit != Edit.NONE && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
            if (edit == Edit.ADD) addPressed(); else renamePressed();
            return true;
        }
        if (super.keyPressed(event)) return true;
        if (!(name.isVisible() && name.isFocused()) && minecraft.options.keyInventory.matches(event)) { onClose(); return true; }
        return false;
    }

    // endregion
}
