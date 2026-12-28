package net.solarspire.draconicnext.common.tools.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ui.Eased;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.TextInput;
import net.solarspire.draconicnext.common.client.ui.UiScreen;
import net.solarspire.draconicnext.common.tools.ConfigurableItem;
import net.solarspire.draconicnext.common.tools.ToolActionPayload;
import net.solarspire.draconicnext.common.tools.client.ToolFields.Control;
import net.solarspire.draconicnext.common.tools.client.ToolFields.Row;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Configures the item in one inventory slot. Top half: the profile name, the field buttons in two columns either side
 * of the spinning item in its red frame. Middle: the adjuster strip for the selected field (a slider, an area drop-down
 * or a switch). Bottom: the field's description. Every change is a {@link ToolActionPayload}; values are read back
 * from the synchronized stack. The inventory key goes back to the {@link ToolConfigScreen}; the screen closes if the
 * item leaves its slot.
 */
public final class ConfigureToolScreen extends UiScreen {
    private static final int EDGE = 0xFF004444, IDLE_EDGE = 0xFF220033, LIT_EDGE = 0xFF009999, STRIP_W = 320, FIELD_W = 138;
    private final Screen parent;
    private final int slot;
    private final Item item;
    private List<Row> rows = List.of();
    private int selected = -1;
    private TextInput profileName;
    private ItemEntity spinner;
    private final Adjuster adjuster = new Adjuster();

    public ConfigureToolScreen(Screen parent, int slot) {
        super(Component.translatable("gui.de.configureItem.txt"));
        this.parent = parent;
        this.slot = slot;
        this.item = slotStack(slot).getItem();
    }

    private static ItemStack slotStack(int slot) {
        var player = Minecraft.getInstance().player;
        return player == null ? ItemStack.EMPTY : player.getInventory().getItem(slot);
    }
    private ItemStack stack() { return slotStack(slot); }
    private int cx() { return width / 2; }
    private int cy() { return height / 2; }
    private void send(ToolActionPayload.Action action, String key, double value) {
        DraconicNext.platform().sendToServer(new ToolActionPayload(action, slot, key, value));
    }
    private void click(float pitch) { minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch, 0.25F)); }

    @Override protected void init() {
        if (stack().getItem() != item) return;
        rows = ToolFields.rows(stack());
        adjuster.reset();
        var config = ConfigurableItem.config(stack());
        String name = profileName != null ? profileName.getValue() : config.name(config.selected());
        profileName = addRenderableWidget(new TextInput(cx() + 50, cy() - 115, 105, 14, false).maxLength(20));
        profileName.setValue(name);
        profileName.setResponder(text -> send(ToolActionPayload.Action.RENAME_PROFILE, text, 0));
    }

    @Override protected void refresh() {
        ItemStack stack = stack();
        if (stack.getItem() != item || !ToolConfigScreen.configurable(stack)) { minecraft.gui.setScreen(null); return; }
        List<String> keys = ToolFields.rows(stack).stream().map(Row::key).toList();
        if (!keys.equals(rows.stream().map(Row::key).toList())) { rebuildWidgets(); return; }
        adjuster.tick();
    }

    // region field grid

    /** Two columns share the 90px above the adjuster strip. */
    private int fieldHeight() { return Math.min(20, 90 / Math.max(1, (rows.size() + 1) / 2)); }
    private int fieldX(int index) { return cx() - 159 + index % 2 * 180; }
    private int fieldY(int index) { return cy() - 103 + index / 2 * fieldHeight(); }
    private int fieldAt(double mouseX, double mouseY) {
        for (int i = 0; i < rows.size(); i++) if (Paint.inside(mouseX, mouseY, fieldX(i), fieldY(i), FIELD_W, fieldHeight() - 1)) return i;
        return -1;
    }
    private Row selectedRow() { return selected >= 0 && selected < rows.size() ? rows.get(selected) : null; }

    // endregion
    // region paint

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int cx = cx(), cy = cy();
        Paint.fill(g, cx - 160, cy - 120, 320, 235, 0xAF000000);
        Paint.edge(g, cx - 162, cy - 122, 324, 239, 2, EDGE);
        Paint.fill(g, cx - 160, cy - 8, 320, 2, EDGE);
        Paint.fill(g, cx - 160, cy + 12, 320, 2, EDGE);
        Paint.box(g, cx - 20, cy - 103, 40, 92, 0xFF000000, 0xFFFF0000);
        spinningItem(g, cx, cy, partialTick);
        Paint.centred(g, title.getString(), cx, cy - 116, Fmt.TITLE, true);
        Row row = selectedRow();
        if (row != null) {
            List<FormattedCharSequence> lines = Paint.wrap(Component.translatable(ToolFields.descriptionKey(row)), 310);
            for (int i = 0; i < lines.size(); i++) Paint.text(g, lines.get(i), cx - 159, cy + 16 + i * 12, 0xFFFFFF, false);
        }
        Paint.fill(g, cx + 47, cy - 118, 108, 14, 0x50303030);
    }
    /** The item as a slowly turning 3D model, tilted 45 degrees, in the red frame. */
    private void spinningItem(GuiGraphicsExtractor g, int cx, int cy, float partialTick) {
        ItemStack stack = stack();
        if (minecraft.level == null || stack.isEmpty()) return;
        if (spinner == null || !ItemStack.matches(spinner.getItem(), stack.copyWithCount(1))) {
            spinner = new ItemEntity(minecraft.level, 0, 0, 0, stack.copyWithCount(1));
            // Never added to the level; render-state extraction still needs an id.
            spinner.setId(-1);
        }
        var state = minecraft.getEntityRenderDispatcher().getRenderer(spinner).createRenderState(spinner, partialTick);
        if (!(state instanceof ItemEntityRenderState itemState) || itemState.item.isEmpty()) return;
        itemState.ageInTicks = 0;
        itemState.bobOffset = 0;
        itemState.count = 1;
        itemState.shadowPieces.clear();
        itemState.outlineColor = 0;
        float scale = 48;
        Quaternionf turn = new Quaternionf().rotateY((float) Math.toRadians((ticks + partialTick) * 2F)).rotateX((float) Math.PI).rotateZ((float) Math.PI / 4);
        // The item renderer lifts the model by its bob height and box bottom; shift the box centre onto the pivot.
        AABB box = itemState.item.getModelBoundingBox();
        Vector3f pivot = new Vector3f((float) box.getCenter().x, 0.1F + 0.0625F + (float) box.getYsize() / 2F, (float) box.getCenter().z);
        turn.transform(pivot).negate();
        int x0 = cx - 19, y0 = cy - 102, x1 = cx + 19, y1 = cy - 12;
        pivot.add(0, ((cy - 60) - (y0 + y1) / 2F) / scale, 0);
        g.entity(state, scale, pivot, turn, null, x0, y0, x1, y1);
    }

    @Override protected void paintFront(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int height = fieldHeight() - 1;
        for (int i = 0; i < rows.size(); i++) {
            int x = fieldX(i), y = fieldY(i);
            boolean lit = selected == i || Paint.inside(mouseX, mouseY, x, y, FIELD_W, height);
            Paint.box(g, x, y, FIELD_W, height, 0xFF000000, lit ? LIT_EDGE : IDLE_EDGE);
            Paint.centred(g, ToolFields.name(rows.get(i)), x + FIELD_W / 2, y + height / 2 - font.lineHeight / 2, 0xFFFFFF, false);
        }
        adjuster.paint(g, mouseX, mouseY, partialTick);
    }

    // endregion
    // region input

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        // Through the screen: a field it still holds as focused would not take the focus again on the next click.
        if (profileName != null && getFocused() == profileName && !profileName.isMouseOver(event.x(), event.y())) setFocused(null);
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            int field = fieldAt(event.x(), event.y());
            if (field >= 0 && field != selected) { click(1F); selected = field; adjuster.select(rows.get(field)); }
            adjuster.press(event.x(), event.y());
        }
        return super.mouseClicked(event, doubleClick) || event.button() == InputConstants.MOUSE_BUTTON_LEFT;
    }
    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) adjuster.release(event.x());
        return super.mouseReleased(event);
    }
    @Override public boolean keyPressed(KeyEvent event) {
        if (super.keyPressed(event)) return true;
        if ((profileName == null || !profileName.isFocused()) && minecraft.options.keyInventory.matches(event)) {
            minecraft.gui.setScreen(parent);
            return true;
        }
        return false;
    }

    // endregion

    /** The strip under the field grid that edits the selected field. */
    private final class Adjuster {
        private static final int OPEN_EXTRA = 103;
        private Row row;
        private boolean listOpen, dragging;
        private float open, lastOpen;
        private final Eased knob = new Eased(70);
        /** After a release the knob stays where it was dropped until the server value arrives (or a second passes). */
        private double dropped = -1;
        private int dropTicks;

        int x() { return cx() - STRIP_W / 2; }
        int y() { return cy() - 6; }
        void reset() { row = null; listOpen = dragging = false; open = lastOpen = 0; dropped = -1; }
        void select(Row next) { row = next; listOpen = false; dragging = false; dropped = -1; knob.snap((float) safePosition()); }
        private double safePosition() { return row != null && row.control() == Control.SLIDER ? Math.clamp(ToolFields.position(row, stack()), 0, 1) : 0; }
        void tick() {
            if (selectedRow() != row) select(selectedRow());
            lastOpen = open;
            open = Math.clamp(open + (listOpen ? 0.2F : -0.2F), 0F, 1F);
            if (dropped >= 0 && (--dropTicks <= 0 || Math.abs(safePosition() - dropped) < 1e-3)) dropped = -1;
        }
        private double pointerPosition(double mouseX) { return Math.clamp((mouseX - 3 - (x() + 4D)) / (STRIP_W - 14D), 0, 1); }
        private List<int[]> choiceCells() {
            List<int[]> cells = new ArrayList<>();
            if (row == null || row.control() != Control.CHOICE || open < 1) return cells;
            Map<Integer, String> choices = ToolFields.choices(row);
            int columns = Math.max(1, (choices.size() + 7) / 8);
            if (STRIP_W % columns >= STRIP_W / columns) columns++;
            int cellW = STRIP_W / columns, i = 0;
            for (int value : choices.keySet()) {
                cells.add(new int[]{x() + cellW * (i % columns) + 1, y() + 23 + i / columns * 12, cellW - 1, 11, value});
                i++;
            }
            return cells;
        }

        void paint(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            if (row == null) return;
            int x = x(), y = y();
            ItemStack stack = stack();
            switch (row.control()) {
                case SLIDER -> {
                    double position = dragging ? pointerPosition(mouseX) : dropped >= 0 ? dropped : safePosition();
                    int knobX = (int) ((STRIP_W - 14) * (dragging ? position : knob.follow((float) position)));
                    boolean lit = dragging || Paint.inside(mouseX, mouseY, x + 3, y + 3, STRIP_W - 6, 12);
                    Paint.fill(g, x + 4, y + 8, STRIP_W - 8, 2, 0xFF222222);
                    Paint.fill(g, x + 1, y + 2, 3, 14, 0xFF770000);
                    Paint.fill(g, x + STRIP_W - 4, y + 2, 3, 14, 0xFF770000);
                    Paint.box(g, x + 4 + knobX, y + 3, 6, 12, 0xFF000000, lit ? 0xFF00FF00 : 0xFFFF0000);
                    String text = dragging ? ToolFields.previewAt(row, position) : ToolFields.text(row, stack);
                    int textW = font.width(text);
                    Paint.fill(g, x + STRIP_W / 2 - textW / 2, y, textW, 8, 0x88000000);
                    Paint.centred(g, text, x + STRIP_W / 2, y + 1, 0xFFFFFF, false);
                }
                case CHOICE -> {
                    boolean lit = Paint.inside(mouseX, mouseY, x + 1, y + 1, STRIP_W - 2, 16);
                    Paint.box(g, x + 1, y + 1, STRIP_W - 2, 16, 0xFF000000, lit ? LIT_EDGE : IDLE_EDGE);
                    Paint.centred(g, ToolFields.text(row, stack), x + STRIP_W / 2, y + 5, 0xFFFFFF, false);
                    float shown = lastOpen + (open - lastOpen) * partialTick;
                    if (shown > 0) Paint.fill(g, x, y + 20, STRIP_W, Math.round(shown * OPEN_EXTRA) - 2, 0xFF000000);
                    Map<Integer, String> names = ToolFields.choices(row);
                    for (int[] cell : choiceCells()) {
                        boolean over = Paint.inside(mouseX, mouseY, cell[0], cell[1], cell[2], cell[3]);
                        Paint.box(g, cell[0], cell[1], cell[2], cell[3], 0xFF000000, over ? 0xFF00A000 : 0xFFA00000);
                        Paint.centred(g, names.get(cell[4]), cell[0] + cell[2] / 2, cell[1] + cell[3] / 2 - font.lineHeight / 2 + 1, 0xFFFFFF, false);
                    }
                }
                case SWITCH -> {
                    boolean over = Paint.inside(mouseX, mouseY, x + 1, y + 1, STRIP_W - 2, 16);
                    Paint.box(g, x + 1, y + 1, STRIP_W - 2, 16, 0xFF000000, over ? 0xFF00A000 : 0xFFA00000);
                    Paint.centred(g, ToolFields.text(row, stack), x + STRIP_W / 2, y + 5, 0xFFFFFF, false);
                }
            }
        }
        void press(double mouseX, double mouseY) {
            if (row == null) return;
            int x = x(), y = y();
            switch (row.control()) {
                case SLIDER -> {
                    dragging = Paint.inside(mouseX, mouseY, x + 3, y + 3, STRIP_W - 6, 12);
                    if (dragging) click(1F);
                }
                case CHOICE -> {
                    for (int[] cell : choiceCells()) {
                        if (!Paint.inside(mouseX, mouseY, cell[0], cell[1], cell[2], cell[3])) continue;
                        send(ToolActionPayload.Action.SET_FIELD, row.key(), cell[4]);
                        click(1F);
                        return;
                    }
                    if (Paint.inside(mouseX, mouseY, x, y, STRIP_W, 18)) { listOpen = !listOpen; click(1F); }
                }
                case SWITCH -> {
                    if (!Paint.inside(mouseX, mouseY, x + 1, y + 1, STRIP_W - 2, 16)) return;
                    if (row.opensFilter()) send(ToolActionPayload.Action.OPEN_JUNK_FILTER, "", 0);
                    else if (row.enchantment() != null) send(ToolActionPayload.Action.TOGGLE_ENCHANT, row.key(), 0);
                    else send(ToolActionPayload.Action.SET_FIELD, row.key(), ToolFields.value(row, stack()) != 0 ? 0 : 1);
                    click(1F);
                }
            }
        }
        void release(double mouseX) {
            if (!dragging || row == null) return;
            dragging = false;
            dropped = pointerPosition(mouseX);
            dropTicks = 20;
            knob.snap((float) dropped);
            send(ToolActionPayload.Action.SET_FIELD, row.key(), ToolFields.valueAt(row, dropped));
            click(0.9F);
        }
    }
}
