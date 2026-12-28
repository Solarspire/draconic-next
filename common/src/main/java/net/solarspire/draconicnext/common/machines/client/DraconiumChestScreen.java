package net.solarspire.draconicnext.common.machines.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ui.Button;
import net.solarspire.draconicnext.common.client.ui.Chrome;
import net.solarspire.draconicnext.common.client.ui.Eased;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Hint;
import net.solarspire.draconicnext.common.client.ui.Overlay;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.Sheet;
import net.solarspire.draconicnext.common.client.ui.Skins;
import net.solarspire.draconicnext.common.client.ui.TextInput;
import net.solarspire.draconicnext.common.client.ui.UiMenuScreen;
import net.solarspire.draconicnext.common.machines.DraconiumChestBlockEntity.AutoSmeltMode;
import net.solarspire.draconicnext.common.machines.DraconiumChestMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import java.util.List;
import java.util.Locale;

/**
 * Draconium chest: the large chest panel with the smelter's heat flames, energy bar and cycle arrow, the core icon
 * behind the core slot, the feed-mode drop-down and the colour picker. The I/O regions button is shown inert.
 */
public final class DraconiumChestScreen extends UiMenuScreen<DraconiumChestMenu> {
    private static final Sheet ART = Sheet.gui("draconium_chest", 512, 512);
    private final Eased heat = Eased.bar(), energy = Eased.bar(), cycle = Eased.bar();
    private ItemStack coreIcon = ItemStack.EMPTY;
    private int lastSentColour = -1;

    public DraconiumChestScreen(DraconiumChestMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, DraconiumChestMenu.WIDTH, DraconiumChestMenu.HEIGHT);
    }

    @Override protected void init() {
        super.init();
        int x = leftPos, y = topPos;
        coreIcon = BuiltInRegistries.ITEM.getOptional(DraconicNext.id("draconic_core")).map(ItemStack::new).orElse(ItemStack.EMPTY);
        Button mode = addRenderableWidget(Button.solid(x + 44, y + 190, 90, 12, "").label(() -> Fmt.tr("gui.draconiumChest.fMode.btn") + ": "
                + ChatFormatting.GOLD + Fmt.tr("gui.draconiumChest.fMode." + menu.mode().name().toLowerCase(Locale.ROOT) + ".btn")));
        mode.onPress(() -> overlays.openOnly(new ModeList(mode.getX(), mode.getBottom())));
        addRenderableWidget(Button.vanilla(x + 390, y + 188, 84, 12, Fmt.tr("gui.draconiumChest.ioRegions.btn")).disabled(true));
        Skins.Solid swatch = new Skins.Solid(0xFF000000, 0xFF555555, 0xFF777777) {
            @Override public int fill(Button button, boolean hovered) { return 0xFF000000 | menu.colour(); }
        };
        addRenderableWidget(new Button(x + 390, y + 248, 84, 12, swatch, Fmt.tr("gui.draconiumChest.pickColour.btn"))
                .onPress(() -> overlays.openOnly(new ColourPicker(leftPos + imageWidth / 2 - 40, topPos + imageHeight / 2 - 40, menu.colour()))));

        hints.add(Hint.strings(x + 44, y + 245, 90, 16, () -> List.of(
                Fmt.LABEL + Fmt.tr("gui.de.energyStorage.txt"),
                Fmt.VALUE + Fmt.compact(menu.energy()) + " / " + Fmt.compact(menu.capacity()),
                Fmt.tr("gui.draconiumChest.energyConsumption.info") + ": " + Fmt.tr("gui.draconicnext.chest.energyUse",
                        Fmt.grouped(menu.energyPerItem()), Fmt.grouped(menu.upkeep())))).delay(0));
        hints.add(Hint.strings(x + 45, y + 227, 88, 13, () -> List.of(
                Fmt.tr("gui.draconiumChest.processTime.info") + ": " + Fmt.tr("gui.draconicnext.chest.cycle", Fmt.decimal(menu.cycleTicks() / 20D, 2)),
                Fmt.tr("gui.draconicnext.chest.heat", Math.round(menu.heat() * 100)))).delay(0));
        hints.add(Hint.text(x + 7, y + 197, 36, 36, Fmt.tr("gui.draconiumChest.speedBoost.info")));
        hints.add(Hint.text(x + 44, y + 190, 90, 12, Fmt.tr("gui.draconiumChest.fMode.info")));
        hints.add(Hint.text(x + 390, y + 248, 84, 12, Fmt.tr("gui.draconiumChest.pickColour.info")));
    }

    private void sendColour(int colour) {
        if (colour == lastSentColour) return;
        lastSentColour = colour;
        sendButton(DraconiumChestMenu.COLOUR_FLAG | colour & 0xFFFFFF);
    }

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos, y = topPos;
        ART.draw(g, x, y, 0, 0, imageWidth, imageHeight);
        rise(g, x + 45, y + 227, 0, 282, 88, 14, heat.follow((float) menu.heat()));
        int lit = Math.round(90 * energy.follow(Chrome.fraction(menu.energy(), menu.capacity())));
        ART.draw(g, x + 44, y + 245, 0, 266, lit, 16);
        rise(g, x + 139, y + 202, 0, 297, 16, 22, cycle.follow((float) menu.smeltProgress()));
        Paint.item(g, coreIcon, x + 9, y + 199, 2F);
        Chrome.frameSlot(g, x + 16, y + 206, 18, 18);
    }
    /** Bottom-anchored partial region of the chest sheet. */
    private static void rise(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h, float fraction) {
        int shown = Math.round(Math.clamp(fraction, 0F, 1F) * h);
        ART.draw(g, x, y + h - shown, u, v + h - shown, w, shown);
    }

    /** The feed modes listed under the mode button; picking one closes the list. */
    private final class ModeList extends Overlay {
        ModeList(int x, int y) {
            super(x, y, 90, 51);
            closeAfterUse = true;
            for (AutoSmeltMode mode : AutoSmeltMode.values()) {
                String name = mode.name().toLowerCase(Locale.ROOT);
                int rowY = y + 1 + mode.ordinal() * 12;
                button(Button.solid(x + 1, rowY, 88, 12, Fmt.tr("gui.draconiumChest.fMode." + name + ".btn")).onPress(() -> sendButton(mode.ordinal())));
                hints.add(Hint.text(x + 1, rowY, 88, 12, Fmt.tr("gui.draconiumChest.fMode." + name + ".info")));
            }
        }
        @Override protected void paint(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            Paint.box(g, x, y, width, height, 0xFF707070, 0xFF000000);
        }
    }

    /** Colour picker (80x70): hex field, red/green/blue sliders, preview strip and OK. Changes apply live. */
    private final class ColourPicker extends Overlay {
        private static final int[] CHANNEL_COLOURS = {0xFFFF0000, 0xFF00FF00, 0xFF0000FF};
        private final TextInput hex;
        private int colour, held = -1;
        private boolean echo;

        ColourPicker(int x, int y, int colour) {
            super(x, y, 80, 70);
            this.colour = colour & 0xFFFFFF;
            hex = new TextInput(x + 4, y + 4, width - 8, 12, true).maxLength(6).accept(text -> text.chars().allMatch(c -> Character.digit(c, 16) >= 0));
            hex.setValue(Integer.toHexString(this.colour));
            hex.setResponder(this::hexEdited);
            button(Button.solid(x + 4, y + height - 14, 72, 10, Fmt.tr("generic.ok.txt")).onPress(() -> { sendColour(this.colour); close(); }));
        }
        private int channel(int index) { return colour >> 16 - index * 8 & 0xFF; }
        private int sliderY(int index) { return y + 18 + index * 10; }
        private int trackX() { return x + 4; }
        private int trackWidth() { return width - 8; }
        private void hexEdited(String text) {
            if (echo) return;
            colour = text.isEmpty() ? 0 : Integer.parseInt(text, 16) & 0xFFFFFF;
            sendColour(colour);
        }
        private void setChannel(int index, double fraction) {
            int value = (int) Math.round(Math.clamp(fraction, 0, 1) * 255);
            int shift = 16 - index * 8;
            colour = colour & ~(0xFF << shift) | value << shift;
            echo = true;
            int cursor = hex.getCursorPosition();
            hex.setValue(Integer.toHexString(colour));
            hex.setCursorPosition(Math.min(cursor, hex.getValue().length()));
            echo = false;
            sendColour(colour);
        }
        private double fractionAt(double mouseX) { return (mouseX - trackX() - 2.5) / (trackWidth() - 5); }

        @Override protected void paint(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            Paint.box(g, x, y, width, height, 0xFFFFFFFF, 0xFF000000);
            Paint.box(g, (double) x + 4, y + height - 22, width - 8, 6, 0.5, 0xFF000000 | colour, 0xFF000000);
            hex.extractRenderState(g, mouseX, mouseY, partialTick);
            for (int i = 0; i < 3; i++) {
                int sy = sliderY(i);
                Paint.fill(g, (double) trackX(), sy + 3.5, trackWidth(), 1, 0xFF000000);
                Paint.fill(g, trackX(), sy, 1, 8, 0xFF000000);
                Paint.fill(g, trackX() + trackWidth() - 1, sy, 1, 8, 0xFF000000);
                double knob = trackX() + 1 + channel(i) / 255D * (trackWidth() - 5);
                Paint.box(g, knob, sy, 3, 8, 0.5, CHANNEL_COLOURS[i], Paint.darken(CHANNEL_COLOURS[i], 0x40));
            }
        }
        @Override protected boolean click(MouseButtonEvent event, boolean doubleClick) {
            boolean inField = hex.isMouseOver(event.x(), event.y());
            hex.setFocused(inField);
            if (inField) { hex.mouseClicked(event, doubleClick); return true; }
            for (int i = 0; i < 3; i++) {
                if (!Paint.inside(event.x(), event.y(), trackX(), sliderY(i), trackWidth(), 8)) continue;
                held = i;
                setChannel(i, fractionAt(event.x()));
                return true;
            }
            return false;
        }
        @Override public boolean drag(MouseButtonEvent event, double dx, double dy) {
            if (held < 0) return false;
            setChannel(held, fractionAt(event.x()));
            return true;
        }
        @Override public boolean release(MouseButtonEvent event) {
            boolean was = held >= 0;
            held = -1;
            return was;
        }
        @Override public boolean scroll(double mouseX, double mouseY, double notches) {
            for (int i = 0; i < 3; i++) {
                if (notches == 0 || !Paint.inside(mouseX, mouseY, trackX(), sliderY(i), trackWidth(), 8)) continue;
                int step = minecraft.hasShiftDown() ? 16 : 1;
                setChannel(i, (channel(i) + (notches > 0 ? -step : step)) / 255D);
                return true;
            }
            return covers(mouseX, mouseY);
        }
        @Override public boolean key(KeyEvent event) {
            return hex.isFocused() && !event.isEscape() && (hex.keyPressed(event) || hex.canConsumeInput());
        }
        @Override public boolean typed(CharacterEvent event) { return hex.isFocused() && hex.charTyped(event); }
    }
}
