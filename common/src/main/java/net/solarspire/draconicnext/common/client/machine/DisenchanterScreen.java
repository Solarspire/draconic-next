package net.solarspire.draconicnext.common.client.machine;

import net.solarspire.draconicnext.common.block.DisenchanterBlockEntity;
import net.solarspire.draconicnext.common.client.MachineScreen;
import net.solarspire.draconicnext.common.client.ui.Button;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Overlay;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.ScrollTrack;
import net.solarspire.draconicnext.common.client.ui.Scroller;
import net.solarspire.draconicnext.common.client.ui.Sheet;
import net.solarspire.draconicnext.common.menu.MachineMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import java.util.ArrayList;
import java.util.List;

/**
 * Disenchanter: the Extract button opens a list under the panel with every enchantment on the item and its level cost
 * (green when affordable, red otherwise; curses are bound and cannot be picked). Picking an entry sends its enchantment
 * id as the menu button. The list closes when extraction becomes impossible.
 */
public final class DisenchanterScreen extends MachineScreen {
    private static final Sheet ART = Sheet.gui("diss_enchanter");
    private static final int ROW = 12, MAX_LIST = 70, TRACK = 10;
    private Button extract;
    private Choices choices;

    public DisenchanterScreen(MachineMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, 175, 212); }

    @Override protected void init() {
        super.init();
        choices = null;
        extract = addRenderableWidget(Button.vanilla(leftPos + imageWidth / 2 - 30, topPos + 42, 60, 15, Fmt.tr("gui.de.button.extract"))
                .onPress(this::toggleChoices));
    }
    private boolean ready() {
        ItemStack tool = menu.getSlot(0).getItem();
        return !tool.isEmpty() && tool.isEnchanted() && menu.getSlot(1).getItem().is(Items.BOOK) && menu.getSlot(2).getItem().isEmpty();
    }
    private void toggleChoices() {
        if (choices != null) { choices.close(); return; }
        if (ready()) choices = overlays.open(new Choices());
    }
    /** Opens the list like the Extract button (scripted use). */
    public void openSelector() { if (choices == null) toggleChoices(); }
    /** Extracts the list entry at {@code index}. */
    public void selectOption(int index) {
        if (choices != null) choices.pick(index);
    }

    @Override protected void refresh() {
        extract.disabled = !ready();
        if (extract.disabled && choices != null) choices.close();
    }

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        ART.draw(g, leftPos, topPos, 0, 0, imageWidth, imageHeight);
        Paint.centred(g, Fmt.tr("gui.de.dissEnchanter.name"), leftPos + imageWidth / 2, topPos + 5, Fmt.TITLE, true);
    }

    /** The enchantment list, centred below the panel. Clicks elsewhere go to the screen as usual. */
    private final class Choices extends Overlay {
        private record Entry(Holder<Enchantment> enchantment, String name, int cost, int width) {}
        private final List<Entry> entries = new ArrayList<>();
        private final Scroller scroller;
        private final ScrollTrack track;
        private final int labelWidth;

        Choices() {
            super(0, 0, 0, 0);
            dismissOnOutsideClick = false;
            int widest = 0;
            for (var entry : menu.getSlot(0).getItem().getEnchantments().entrySet()) {
                Holder<Enchantment> enchantment = entry.getKey();
                int level = entry.getIntValue();
                String name = Enchantment.getFullname(enchantment, level).getString();
                int cost = DisenchanterBlockEntity.extractable(enchantment) ? DisenchanterBlockEntity.cost(enchantment, level, menu.disenchanterCostMultiplier()) : -1;
                entries.add(new Entry(enchantment, name, cost, font.width(name) + 19));
                widest = Math.max(widest, font.width(name) + 4 + (cost < 0 ? 44 : 20));
            }
            labelWidth = widest;
            width = labelWidth + 12;
            height = Math.min(MAX_LIST, 2 + entries.size() * ROW);
            x = leftPos + imageWidth / 2 - width / 2;
            y = topPos + 142;
            scroller = new Scroller(height - 2).content(entries.size() * ROW, ROW * 3);
            track = new ScrollTrack(x + width - 1 - TRACK, y + 1, TRACK, height - 2, scroller);
            track.keepTrack = true;
        }
        void pick(int index) {
            if (index < 0 || index >= entries.size() || entries.get(index).cost() < 0 || minecraft.level == null) return;
            sendButton(minecraft.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getId(entries.get(index).enchantment().value()));
        }
        private int rowTop(int index) { return y + 1 + index * ROW - scroller.offset(); }

        @Override protected void paint(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            Paint.box(g, x, y, width, height, 0xFF707070, 0xFF000000);
            boolean inList = Paint.inside(mouseX, mouseY, x + 1, y + 1, width - 2, height - 2);
            g.enableScissor(x + 1, y + 1, x + width - 1, y + height - 1);
            for (int i = 0; i < entries.size(); i++) {
                Entry entry = entries.get(i);
                int top = rowTop(i);
                boolean hovered = inList && Paint.inside(mouseX, mouseY, x + 1, top, entry.width(), ROW);
                Paint.box(g, x + 1, top, entry.width(), ROW, 0xFF707070, 0xFF707070);
                Paint.text(g, entry.name(), x + 3, top + 2, hovered ? Button.TEXT_HOVER : Button.TEXT, true);
                String cost = entry.cost() < 0 ? ChatFormatting.DARK_PURPLE + Fmt.tr("gui.draconicnext.disenchanter.bound")
                        : (minecraft.player != null && minecraft.player.experienceLevel >= entry.cost() ? ChatFormatting.GREEN : ChatFormatting.RED) + Integer.toString(entry.cost());
                Paint.right(g, cost, x + 1 + labelWidth - 5, top + 2, 0xFFFFFF, true);
            }
            g.disableScissor();
            track.extractRenderState(g, mouseX, mouseY, partialTick);
        }
        @Override protected boolean click(MouseButtonEvent event, boolean doubleClick) {
            if (track.mouseClicked(event, doubleClick)) return true;
            if (event.x() >= x + 1 + labelWidth) return true;
            int index = (int) Math.floor((event.y() - y - 1 + scroller.offset()) / ROW);
            pick(index);
            return true;
        }
        @Override public boolean drag(MouseButtonEvent event, double dx, double dy) { return track.mouseDragged(event, dx, dy); }
        @Override public boolean release(MouseButtonEvent event) { track.onRelease(event); return false; }
        @Override public boolean scroll(double mouseX, double mouseY, double notches) {
            return covers(mouseX, mouseY) && scroller.wheel(notches, minecraft.hasShiftDown());
        }
        @Override protected void closed() { if (choices == this) choices = null; }
    }
}
