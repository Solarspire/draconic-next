package net.solarspire.draconicnext.common.machines.client;

import net.solarspire.draconicnext.api.machines.MachineRules.DetectorAdjustment;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ui.Button;
import net.solarspire.draconicnext.common.client.ui.Chrome;
import net.solarspire.draconicnext.common.client.ui.Eased;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Hint;
import net.solarspire.draconicnext.common.client.ui.Overlay;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.ScrollTrack;
import net.solarspire.draconicnext.common.client.ui.Scroller;
import net.solarspire.draconicnext.common.client.ui.TextInput;
import net.solarspire.draconicnext.common.client.ui.UiMenuScreen;
import net.solarspire.draconicnext.common.machines.DetectorFilterPayload;
import net.solarspire.draconicnext.common.machines.DetectorMenu;
import net.solarspire.draconicnext.common.machines.DetectorSettings;
import net.solarspire.draconicnext.common.machines.EntityDetectorBlockEntity;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.Level;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Entity detector. Main page: four -/+ settings (range, scan interval, signal threshold, full-signal count; shift for
 * big steps), the output mode latch, the filter button, scan cost and energy gauge over the inventory. Filter page:
 * entity type latches and, on the advanced detector, the "other" latch, white/black list mode and a name list with
 * edit/remove buttons and pickers for entity types, online players and typed names.
 */
public final class DetectorScreen extends UiMenuScreen<DetectorMenu> {
    private static final int LIST_X = 4, LIST_Y = 58, LIST_W = 189, LIST_H = 130, ROW = 12, PICK_ROW = 20;
    private static final String[] TYPES = {"hostile", "passive", "players", "other"};
    /** Entity choices are built once per level (creating every entity type is slow). */
    private static List<Choice> choiceCache;
    private static Level choiceLevel;
    private record Setting(DetectorAdjustment down, DetectorAdjustment up, String key, Supplier<String> value) {}
    private record Choice(String value, String label, Entity entity) {}
    private final List<Button> mainPage = new ArrayList<>(), filterControls = new ArrayList<>(), advancedControls = new ArrayList<>();
    private final Button[] typeLatches = new Button[TYPES.length];
    private final Eased gauge = Eased.bar();
    private List<Setting> settings = List.of();
    private Button outputLatch;
    private NameList names;
    /** The filter page is open (kept across resizes). */
    private boolean filterPage;

    public DetectorScreen(DetectorMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, 198, 204); }
    private boolean powered() { return menu.scanCost() > 0; }
    private boolean listShown() { return filterPage && menu.advanced(); }

    // region layout

    @Override protected void init() {
        super.init();
        mainPage.clear(); filterControls.clear(); advancedControls.clear();
        int x = leftPos, y = topPos;
        settings = List.of(
                new Setting(DetectorAdjustment.RANGE_DOWN, DetectorAdjustment.RANGE_UP, "gui.entityDetector.range", () -> Fmt.tr("gui.draconicnext.detector.blocks", menu.range())),
                new Setting(DetectorAdjustment.INTERVAL_DOWN, DetectorAdjustment.INTERVAL_UP, "gui.entityDetector.pulseDelay", () -> Fmt.tr("gui.draconicnext.detector.seconds", menu.scanInterval() / 20D)),
                new Setting(DetectorAdjustment.THRESHOLD_DOWN, DetectorAdjustment.THRESHOLD_UP, "gui.entityDetector.rsMin", () -> String.valueOf(menu.threshold())),
                new Setting(DetectorAdjustment.FULL_DOWN, DetectorAdjustment.FULL_UP, "gui.entityDetector.rsMax", () -> String.valueOf(menu.fullAt())));
        for (int i = 0; i < settings.size(); i++) {
            Setting setting = settings.get(i);
            int rowY = y + 14 + i * 13;
            mainPage.add(addRenderableWidget(Button.vanilla(x + 10, rowY, 12, 12, "-").onPress(() -> adjust(setting.down()))));
            mainPage.add(addRenderableWidget(Button.vanilla(x + 159, rowY, 12, 12, "+").onPress(() -> adjust(setting.up()))));
            hints.add(Hint.text(x + 23, rowY, 135, 12, Fmt.tr(setting.key() + ".info")).when(() -> !filterPage));
        }
        outputLatch = addRenderableWidget(Button.vanilla(x + 9, y + 66, 162, 12, "").latch()
                .label(() -> Fmt.tr(menu.pulseMode() ? "gui.entityDetector.outputPulse" : "gui.entityDetector.outputContin"))
                .onPress(() -> sendButton(DetectorMenu.TOGGLE_PULSE_MODE)));
        mainPage.add(outputLatch);
        hints.add(Hint.text(x + 9, y + 66, 162, 12, Fmt.tr("gui.entityDetector.output.info")).when(() -> !filterPage));
        mainPage.add(addRenderableWidget(Button.vanilla(x + 9, y + 79, 162, 12, Fmt.tr("gui.entityDetector.filter")).onPress(() -> showFilter(true))));
        hints.add(Hint.text(x + 9, y + 92, 162, 12, Fmt.tr("gui.entityDetector.energyCost.info")).when(() -> !filterPage && powered()));
        hints.add(new Hint(x + 9, y + 106, 162, Chrome.GAUGE_WIDTH, () -> Chrome.gaugeText(menu.energy(), menu.capacity())).delay(0).when(() -> !filterPage && powered()));

        for (int flag = 0; flag < TYPES.length; flag++) {
            int bit = flag + 1, id = flag;
            Button latch = addRenderableWidget(Button.vanilla(x + 5 + flag % 2 * 95, y + 15 + flag / 2 * 13, 94, 12, Fmt.tr("gui.entityFilter.button." + TYPES[flag])).latch()
                    .onPress(() -> sendButton(DetectorMenu.TOGGLE_FILTER + id))
                    .tooltip(() -> List.of(Component.translatable(menu.flag(bit) ? "gui.de.button.toggleOff" : "gui.de.button.toggleOn"))).tooltipDelay(5));
            typeLatches[flag] = latch;
            (flag == 3 ? advancedControls : filterControls).add(latch);
        }
        filterControls.add(addRenderableWidget(Button.solid(x + imageWidth - 44, y + imageHeight - 15, 40, 12, Fmt.tr("gui.de.button.close")).onPress(() -> showFilter(false))));
        advancedControls.add(addRenderableWidget(Button.vanilla(x + LIST_X, y + 189, 46, 12, "+Entity").onPress(() -> togglePicker(false))));
        advancedControls.add(addRenderableWidget(Button.vanilla(x + LIST_X + 47, y + 189, 46, 12, "+Player").onPress(() -> togglePicker(true))));
        advancedControls.add(addRenderableWidget(Button.vanilla(x + LIST_X + 94, y + 189, 46, 12, "+Custom").onPress(() -> overlays.openOnly(new NameEditor(null)))));
        advancedControls.add(addRenderableWidget(Button.vanilla(x + LIST_X + 190 - 45, y + 45, 45, 12, Fmt.tr("gui.de.button.toggle"))
                .onPress(() -> sendButton(DetectorMenu.TOGGLE_FILTER + 4))
                .tooltip(() -> List.of(Component.translatable(menu.flag(5) ? "gui.entityFilter.button.blackList" : "gui.entityFilter.button.whiteList")))));
        names = new NameList();
        showFilter(filterPage);
    }
    private void adjust(DetectorAdjustment adjustment) { sendButton(adjustment.ordinal() * 2 + (minecraft.hasShiftDown() ? 1 : 0)); }
    private void showFilter(boolean show) {
        filterPage = show;
        menu.slotsHidden = show;
        if (!show) overlays.closeAll();
        refresh();
    }
    @Override protected void refresh() {
        for (Button button : mainPage) button.visible = !filterPage;
        for (Button button : filterControls) button.visible = filterPage;
        for (Button button : advancedControls) button.visible = listShown();
        outputLatch.pressed = menu.pulseMode();
        for (int flag = 0; flag < TYPES.length; flag++) typeLatches[flag].pressed = menu.flag(flag + 1);
        if (names != null) names.sync();
    }
    @Override public void removed() {
        super.removed();
        menu.slotsHidden = false;
    }

    // endregion
    // region names

    private List<String> savedNames() {
        return minecraft.level != null && minecraft.level.getBlockEntity(menu.position()) instanceof EntityDetectorBlockEntity detector
                ? detector.settings().names() : List.of();
    }
    private void sendNames(List<String> list) {
        DraconicNext.platform().sendToServer(new DetectorFilterPayload(menu.containerId, list.stream()
                .filter(name -> !name.isBlank() && name.length() <= DetectorSettings.MAX_NAME_LENGTH).distinct().limit(DetectorSettings.MAX_NAMES).toList()));
    }
    private void addName(String name) {
        List<String> list = new ArrayList<>(savedNames());
        list.add(name);
        sendNames(list);
    }
    private void togglePicker(boolean players) {
        if (overlays.top() instanceof Picker) { overlays.closeAll(); return; }
        overlays.openOnly(new Picker(players));
    }

    /** The scrolled list of names on the filter page, with "e" (edit) and "x" (remove) per row. */
    private final class NameList {
        private final Scroller scroller = new Scroller(LIST_H - 2);
        private final ScrollTrack track = new ScrollTrack(leftPos + LIST_X + LIST_W - 10, topPos + LIST_Y + 1, 10, LIST_H - 2, scroller);
        private final List<Button> rowButtons = new ArrayList<>();
        private final List<Boolean> longNames = new ArrayList<>();
        private List<String> shown = null;

        void sync() {
            List<String> current = savedNames();
            if (current.equals(shown)) return;
            shown = List.copyOf(current);
            scroller.content(shown.size() * ROW, ROW * 3);
            rowButtons.clear();
            longNames.clear();
            for (String name : shown) {
                rowButtons.add(Button.solid(0, 0, 10, 9, ChatFormatting.GREEN + "e").tooltip(Component.translatable("generic.edit.txt"))
                        .onPress(() -> overlays.openOnly(new NameEditor(name))));
                rowButtons.add(Button.solid(0, 0, 10, 9, ChatFormatting.RED + "x").tooltip(Component.translatable("generic.remove.txt"))
                        .onPress(() -> {
                            List<String> left = new ArrayList<>(savedNames());
                            left.remove(name);
                            sendNames(left);
                        }));
                longNames.add(font.width(name) > textRoom());
            }
        }
        private int textRoom() { return imageWidth - 8 - 35; }
        private int rowTop(int index) { return topPos + LIST_Y + 1 + index * ROW - scroller.offset(); }
        boolean over(double mouseX, double mouseY) { return Paint.inside(mouseX, mouseY, leftPos + LIST_X + 1, topPos + LIST_Y + 1, LIST_W - 2, LIST_H - 2); }
        void layout() {
            int rowX = leftPos + LIST_X + 1;
            for (int i = 0; i < shown.size(); i++) {
                rowButtons.get(i * 2).moveTo(rowX + LIST_W - 32, rowTop(i) + 1);
                rowButtons.get(i * 2 + 1).moveTo(rowX + LIST_W - 22, rowTop(i) + 1);
            }
        }
        void tick() { for (Button button : rowButtons) button.tick(); }
        void paint(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            int x = leftPos, y = topPos;
            Paint.box(g, x + LIST_X, y + LIST_Y, LIST_W + 1, LIST_H, 0x30000000, 0xFF000000);
            layout();
            g.enableScissor(x + LIST_X + 1, y + LIST_Y + 1, x + LIST_X + LIST_W - 1, y + LIST_Y + LIST_H - 1);
            for (int i = 0; i < shown.size(); i++) {
                Paint.text(g, Paint.fit(shown.get(i), textRoom() - 4, "..."), x + LIST_X + 6, rowTop(i) + 2, 0xFFFFFF, true);
                rowButtons.get(i * 2).extractRenderState(g, mouseX, mouseY, partialTick);
                rowButtons.get(i * 2 + 1).extractRenderState(g, mouseX, mouseY, partialTick);
            }
            g.disableScissor();
            track.extractRenderState(g, mouseX, mouseY, partialTick);
        }
        /** Name hints only while the pointer is in the list and nothing covers it. */
        void paintHints(GuiGraphicsExtractor g, int mouseX, int mouseY) {
            if (!over(mouseX, mouseY) || overlays.isOpen()) return;
            for (int i = 0; i < shown.size(); i++) {
                if (longNames.get(i) && Paint.inside(mouseX, mouseY, leftPos + LIST_X + 1, rowTop(i), 155, ROW)) {
                    Hint.showStrings(g, List.of(shown.get(i)), mouseX, mouseY);
                    return;
                }
            }
        }
        boolean click(MouseButtonEvent event, boolean doubleClick) {
            if (track.mouseClicked(event, doubleClick)) { setFocused(null); held = true; return true; }
            if (!over(event.x(), event.y())) return false;
            for (Button button : rowButtons) if (button.mouseClicked(event, doubleClick)) return true;
            return false;
        }
        private boolean held;
        boolean drag(MouseButtonEvent event, double dx, double dy) { return held && track.mouseDragged(event, dx, dy); }
        void release(MouseButtonEvent event) { held = false; track.onRelease(event); }
    }

    // endregion
    // region paint

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos, y = topPos;
        if (filterPage) {
            Chrome.panel(g, x, y, imageWidth, imageHeight);
            return;
        }
        Chrome.panel(g, x, y, imageWidth - 18, imageHeight);
        Chrome.inventory(g, x + 9, y + 123);
        if (powered()) Chrome.gauge(g, x + 9, y + 106, 162, true, gauge.follow(Chrome.fraction(menu.energy(), menu.capacity())));
    }
    @Override protected void paintFront(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos, y = topPos;
        if (!filterPage) {
            Paint.centred(g, title, x + imageWidth / 2, y + 5, Fmt.TITLE, true);
            for (int i = 0; i < settings.size(); i++) {
                Setting setting = settings.get(i);
                Paint.centred(g, Fmt.tr(setting.key()) + ": " + setting.value().get(), x + 23 + 135 / 2, y + 16 + i * 13, 0xFFFFFF, true);
            }
            if (powered()) Paint.centred(g, Fmt.tr("gui.entityDetector.energyCost") + ": " + Fmt.compact(menu.scanCost()) + " RF", x + 90, y + 94, 0xFFFFFF, true);
            return;
        }
        Paint.centred(g, Fmt.tr("gui.entityFilter.filter.txt"), x + 4 + 95, y + 5, 0xFFFFFF, true);
        if (!listShown()) return;
        Paint.centred(g, Fmt.tr(menu.flag(5) ? "gui.entityFilter.button.whiteList" : "gui.entityFilter.button.blackList"), x + LIST_X + 95, y + 47, 0xFFFFFF, true);
        names.paint(g, mouseX, mouseY, partialTick);
        names.paintHints(g, mouseX, mouseY);
    }

    // endregion
    // region input

    @Override protected void containerTick() {
        super.containerTick();
        if (names != null) names.tick();
    }
    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (overlays.isOpen()) return super.mouseClicked(event, doubleClick);
        if (listShown() && names.click(event, doubleClick)) return true;
        return super.mouseClicked(event, doubleClick);
    }
    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (listShown() && !overlays.isOpen() && names.drag(event, dx, dy)) return true;
        return super.mouseDragged(event, dx, dy);
    }
    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (names != null) names.release(event);
        return super.mouseReleased(event);
    }
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!overlays.isOpen() && listShown() && Paint.inside(mouseX, mouseY, leftPos + LIST_X, topPos + LIST_Y, LIST_W, LIST_H)
                && names.scroller.wheel(scrollY, minecraft.hasShiftDown())) return true;
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    // endregion
    // region pickers

    /** Every entity type the level can create; living ones alternate with the rest so both stay easy to reach. */
    private static List<Choice> entityChoices(Level level) {
        if (choiceCache != null && choiceLevel == level) return choiceCache;
        List<Choice> living = new ArrayList<>(), other = new ArrayList<>();
        for (var type : BuiltInRegistries.ENTITY_TYPE) {
            try {
                Entity entity = type.create(level, EntitySpawnReason.LOAD);
                if (entity == null || entity instanceof ItemEntity) continue;
                // Drawing a living entity needs an id; it is never added to the level.
                entity.setId(-1);
                Choice choice = new Choice(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(), entity.getDisplayName().getString(), entity);
                (entity instanceof LivingEntity ? living : other).add(choice);
            } catch (Throwable unsupported) {
                // Some modded types cannot be created without a spawn context; they are left out.
            }
        }
        List<Choice> merged = new ArrayList<>(living.size() + other.size());
        for (int i = 0; i < Math.max(living.size(), other.size()); i++) {
            if (i < living.size()) merged.add(living.get(i));
            if (i < other.size()) merged.add(other.get(i));
        }
        choiceLevel = level;
        return choiceCache = merged;
    }

    /** Covers the name list with entity types (spinning model and name) or online players ("[player]:name"). */
    private final class Picker extends Overlay {
        private final List<Choice> choices = new ArrayList<>();
        private final Scroller scroller = new Scroller(LIST_H - 2);
        private final ScrollTrack track;
        private final boolean players;
        private boolean held;

        Picker(boolean players) {
            super(leftPos + LIST_X, topPos + LIST_Y, LIST_W, LIST_H);
            this.players = players;
            dismissOnOutsideClick = false;
            if (players && minecraft.getConnection() != null) {
                for (PlayerInfo info : minecraft.getConnection().getOnlinePlayers()) {
                    String entry = "[player]:" + info.getProfile().name();
                    choices.add(new Choice(entry, entry, null));
                }
            } else if (!players && minecraft.level != null) choices.addAll(entityChoices(minecraft.level));
            button(Button.vanilla(leftPos + 4, y - 12, 40, 12, ChatFormatting.DARK_RED + Fmt.tr("gui.cancel")).onPress(this::close));
            scroller.content(choices.size() * PICK_ROW, PICK_ROW * 2);
            track = new ScrollTrack(x + width - 11, y + 1, 10, height - 2, scroller);
        }
        private int labelX() { return x + 1 + (players ? 0 : 30); }
        private int labelWidth() { return players ? 178 : 148; }
        private int rowTop(int index) { return y + 1 + index * PICK_ROW - scroller.offset(); }
        private boolean inRows(double mouseX, double mouseY) { return Paint.inside(mouseX, mouseY, x + 1, y + 1, width - 2, height - 2); }
        @Override public boolean covers(double mouseX, double mouseY) { return super.covers(mouseX, mouseY) || Paint.inside(mouseX, mouseY, leftPos + 4, y - 12, 40, 12); }

        @Override protected void paint(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            Paint.box(g, x, y, width + 1, height, 0xFF909090, 0xFF000000);
            track.extractRenderState(g, mouseX, mouseY, partialTick);
            g.enableScissor(x + 1, y + 1, x + width - 1, y + height - 1);
            String hovered = null;
            for (int i = 0; i < choices.size(); i++) {
                int top = rowTop(i);
                if (top + PICK_ROW < y || top > y + height) continue;
                Choice choice = choices.get(i);
                if (choice.entity() != null) model(g, choice.entity(), x + 5, top + 5, x + 29, top + 15, partialTick);
                String label = Paint.fit(choice.label(), labelWidth() - 4, "...");
                Paint.text(g, label, labelX() + 5, top + 6, 0xFFFFFF, true);
                if (inRows(mouseX, mouseY) && Paint.inside(mouseX, mouseY, labelX(), top, labelWidth(), PICK_ROW)) {
                    Paint.box(g, labelX(), top, labelWidth(), PICK_ROW, 0x80FFFFFF, 0xFFFFFFFF);
                    if (!label.equals(choice.label())) hovered = choice.label();
                }
            }
            g.disableScissor();
            if (hovered != null) Hint.showStrings(g, List.of(hovered), mouseX, mouseY);
        }
        /** A slowly turning entity model in a small box. */
        private void model(GuiGraphicsExtractor g, Entity entity, int x0, int y0, int x1, int y1, float partialTick) {
            try {
                var state = minecraft.getEntityRenderDispatcher().getRenderer(entity).createRenderState(entity, 1F);
                state.shadowPieces.clear();
                state.outlineColor = 0;
                if (state instanceof LivingEntityRenderState living) {
                    living.bodyRot = 180F;
                    living.yRot = 0;
                    living.xRot = 0;
                }
                float scale = 10F / Math.max(entity.getBbHeight(), 0.1F);
                var turn = new Quaternionf().rotateZ((float) Math.PI).rotateY((float) Math.toRadians((ticks + partialTick) - 135));
                g.entity(state, scale, new Vector3f(0, state.boundingBoxHeight / 2F, 0), turn, new Quaternionf(), x0, y0, x1, y1);
            } catch (Throwable unrenderable) {
                // Entities whose renderer needs world context are listed without a model.
            }
        }
        @Override protected boolean click(MouseButtonEvent event, boolean doubleClick) {
            if (track.mouseClicked(event, doubleClick)) { held = true; return true; }
            if (!inRows(event.x(), event.y())) return false;
            for (int i = 0; i < choices.size(); i++) {
                if (!Paint.inside(event.x(), event.y(), labelX(), rowTop(i), labelWidth(), PICK_ROW)) continue;
                addName(choices.get(i).value());
                close();
                return true;
            }
            return true;
        }
        @Override public boolean drag(MouseButtonEvent event, double dx, double dy) { return held && track.mouseDragged(event, dx, dy); }
        @Override public boolean release(MouseButtonEvent event) { held = false; track.onRelease(event); return false; }
        @Override public boolean scroll(double mouseX, double mouseY, double notches) {
            return covers(mouseX, mouseY) && scroller.wheel(notches, minecraft.hasShiftDown());
        }
    }

    /** A one-line name editor (field + OK) for "+Custom" and the "e" buttons. */
    private final class NameEditor extends Overlay {
        private final TextInput field;
        private final String original;

        NameEditor(String original) {
            super(leftPos + 49, topPos + 96, 100, 12);
            this.original = original;
            field = new TextInput(x, y, width - 20, height, true).maxLength(DetectorSettings.MAX_NAME_LENGTH);
            if (original != null) field.setValue(original);
            field.setFocused(true);
            button(Button.vanilla(x + width - 20, y, 20, height, "OK").onPress(this::submit));
            hints.add(Hint.text(x, y, width, height, Fmt.tr("gui.entityFilter.customTip.txt")));
        }
        private void submit() {
            String text = field.getValue();
            close();
            if (text.isEmpty()) return;
            if (original == null) { addName(text); return; }
            List<String> list = new ArrayList<>(savedNames());
            int index = list.indexOf(original);
            if (index >= 0) { list.set(index, text); sendNames(list); }
        }
        @Override protected void paint(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            field.extractRenderState(g, mouseX, mouseY, partialTick);
        }
        @Override protected boolean click(MouseButtonEvent event, boolean doubleClick) {
            boolean inField = field.isMouseOver(event.x(), event.y());
            field.setFocused(inField);
            if (inField) field.mouseClicked(event, doubleClick);
            return inField;
        }
        @Override public boolean key(KeyEvent event) {
            if (field.isFocused() && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) { submit(); return true; }
            return field.isFocused() && !event.isEscape() && (field.keyPressed(event) || field.canConsumeInput());
        }
        @Override public boolean typed(CharacterEvent event) { return field.isFocused() && field.charTyped(event); }
    }

    // endregion
}
