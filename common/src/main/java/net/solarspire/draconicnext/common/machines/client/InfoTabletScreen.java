package net.solarspire.draconicnext.common.machines.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ui.Button;
import net.solarspire.draconicnext.common.client.ui.Chrome;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.ScrollTrack;
import net.solarspire.draconicnext.common.client.ui.Scroller;
import net.solarspire.draconicnext.common.client.ui.Skins;
import net.solarspire.draconicnext.common.client.ui.UiScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;

/**
 * The information tablet's guide, full screen: a menu bar, a navigation pane listing the topics (icon in a slot frame
 * and wrapped name; collapsible to a thin strip) and the page pane with a large heading and the topic text. Both panes
 * scroll. Topics are {@code guide.draconicnext.<topic>.title/.body}; the open topic persists while the game runs.
 */
public final class InfoTabletScreen extends UiScreen {
    private static final int SURFACE = 0xFF3C3F41, HEADING = 0x00FFFF, BODY = 0x8C8C8C;
    private static final int BAR_H = 20, NAV_W = 150, STRIP = 12, HEADER_H = 12;
    private record Topic(String key, String... icons) {
        String title() { return Fmt.tr("guide.draconicnext." + key + ".title"); }
        ItemStack icon() {
            for (String name : icons) {
                var item = BuiltInRegistries.ITEM.getOptional(DraconicNext.id(name));
                if (item.isPresent()) return new ItemStack(item.get());
            }
            return ItemStack.EMPTY;
        }
    }
    private static final Topic HOME = new Topic("overview", "info_tablet");
    private static final List<Topic> TOPICS = List.of(
            new Topic("draconium", "draconium_ingot", "draconium_ore"),
            new Topic("cores", "draconic_core"), new Topic("fusion", "fusion_crafting_core"),
            new Topic("energy_core", "energy_storage_core"), new Topic("crystals", "relay_crystal_basic"),
            new Topic("capacitors", "wyvern_capacitor"), new Topic("flow_gates", "flux_gate"),
            new Topic("generator", "generator"), new Topic("grinder", "grinder"),
            new Topic("infuser", "energy_infuser"), new Topic("disenchanter", "diss_enchanter"),
            new Topic("draconium_chest", "draconium_chest"), new Topic("spawner", "draconic_spawner", "mob_soul"),
            new Topic("detector", "entity_detector"), new Topic("celestial", "celestial_manipulator"),
            new Topic("particle_generator", "particle_generator"), new Topic("dislocators", "dislocator"),
            new Topic("magnets", "magnet_basic"), new Topic("equipment", "wyvern_pickaxe", "wyvern_core"),
            new Topic("reactor", "reactor_core", "chaotic_core"), new Topic("guardian", "dragon_heart"));
    private static Topic open = HOME;
    private static boolean navCollapsed;
    private final List<Integer> rowHeights = new ArrayList<>();
    private Scroller navScroll, pageScroll;
    private ScrollTrack navTrack, pageTrack;
    private List<FormattedCharSequence> heading = List.of(), body = List.of();

    public InfoTabletScreen() { super(Component.translatable("item.draconicnext.info_tablet")); }

    private int navWidth() { return navCollapsed ? STRIP : NAV_W; }
    private int pageX() { return navWidth(); }
    private int pageWidth() { return width - navWidth(); }
    private int rowWidth() { return NAV_W - STRIP - 5; }
    private int listTop() { return BAR_H + 24; }

    @Override protected void init() {
        Skins.Solid arrow = new Skins.Solid(0, 0, 0) {
            @Override public void label(GuiGraphicsExtractor g, Button button, String text, boolean hovered) {
                Paint.centred(g, text, button.getX() + 5, button.getY() + 1, Paint.lighten(SURFACE, hovered ? 0x60 : 0x40), true);
            }
        };
        addRenderableWidget(new Button(navWidth() - 11, BAR_H + 1, 10, 10, arrow, navCollapsed ? ">" : "<")
                .tooltip(Component.literal("Toggle Navigation Window"))
                .onPress(() -> { navCollapsed = !navCollapsed; rebuildWidgets(); }));
        rowHeights.clear();
        int listHeight = 0;
        for (Topic topic : TOPICS) {
            int rowHeight = Math.max(22, font.split(Component.literal(topic.title()), rowWidth() - 28).size() * font.lineHeight + 7);
            rowHeights.add(rowHeight);
            listHeight += rowHeight;
        }
        navScroll = new Scroller(height - listTop() - 2).content(listHeight, 44);
        navTrack = new ScrollTrack(NAV_W - 5, listTop() - 1, 6, height - BAR_H - 24, navScroll).colours(0, 0, Paint.lighten(SURFACE, 0x50));
        navTrack.setVisible(!navCollapsed);
        pageScroll = new Scroller(height - BAR_H - HEADER_H - 1);
        pageTrack = new ScrollTrack(width - 5, BAR_H + 11, 6, height - BAR_H - 12, pageScroll).colours(0, 0, Paint.lighten(SURFACE, 0x50));
        layoutPage();
    }
    private void layoutPage() {
        int wrap = pageWidth() - 16;
        heading = font.split(Component.literal(open.title()), (int) (wrap / 1.5F));
        body = font.split(Component.translatable("guide.draconicnext." + open.key() + ".body"), wrap);
        int content = 4 + (int) (heading.size() * font.lineHeight * 1.5F) + 4 + body.size() * font.lineHeight + 4;
        pageScroll.content(content, font.lineHeight * 3);
    }
    private void show(Topic topic) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1F, 0.25F));
        open = topic;
        pageScroll.scrollTo(0);
        layoutPage();
    }

    // region paint

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY();
        float partialTick = g.partialTicks();
        menuBar(g);
        page(g, mouseX, mouseY, partialTick);
        navigation(g, mouseX, mouseY, partialTick);
    }
    private void menuBar(GuiGraphicsExtractor g) {
        Paint.fill(g, 0, 0, width, BAR_H, SURFACE);
        Paint.fill(g, 0, BAR_H - 1, width, 1, Paint.darken(SURFACE, 0x15));
        Paint.fill(g, width - 1, 0, 1, BAR_H, Paint.darken(SURFACE, 0x15));
        Paint.fill(g, 0, 0, width, 1, Paint.lighten(SURFACE, 0x30));
        Paint.fill(g, 0, 0, 1, BAR_H, Paint.lighten(SURFACE, 0x30));
    }
    private void navigation(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int y = BAR_H, w = navWidth(), h = height - BAR_H;
        Paint.fill(g, 0, y, w, h, SURFACE);
        Paint.fill(g, (double) w, y, 0.5, h, Paint.darken(SURFACE, 0x10));
        Paint.fill(g, 0, y, w, 12, Paint.lighten(SURFACE, 0x10));
        Paint.fill(g, 0D, y, w, 0.5, Paint.lighten(SURFACE, 0x20));
        Paint.fill(g, 0D, y + 11.5, w, 0.5, Paint.darken(SURFACE, 0x10));
        Paint.fill(g, 11.5, y + 12, 0.5, h - 12, Paint.darken(SURFACE, 0x15));
        Paint.fill(g, 12D, y + 12, 0.5, h - 12, Paint.lighten(SURFACE, 0x15));
        Paint.fill(g, 0D, y + 12, w, 0.5, Paint.lighten(SURFACE, 0x20));
        Paint.fill(g, 12D, y + 23.5, w - 12, 0.5, Paint.darken(SURFACE, 0x10));
        Paint.fill(g, STRIP, y + h - 2, w - STRIP, 2, Paint.darken(SURFACE, 0x15));
        if (navCollapsed) return;
        if (navTrack.shown() && navTrack.isMouseOver(mouseX, mouseY)) Paint.fill(g, w - 4, y + 24, 4, h - 24, Paint.fade(Paint.lighten(SURFACE, 0x50), 0.2F));
        Paint.text(g, Fmt.tr("guiwiki.label.navigation"), 5, y + 2, BODY, false);
        Paint.centred(g, Paint.fit(open.title(), w - STRIP - 4, "..."), STRIP + (w - STRIP) / 2, y + 14, BODY, false);
        if (open != HOME) homeTab(g, y + 12, mouseX, mouseY);
        g.enableScissor(STRIP, listTop(), w - 1, y + h - 2);
        int rowY = listTop() - navScroll.offset();
        for (int i = 0; i < TOPICS.size(); i++) {
            topicRow(g, TOPICS.get(i), STRIP, rowY, rowWidth(), rowHeights.get(i), mouseX, mouseY);
            rowY += rowHeights.get(i);
        }
        g.disableScissor();
        navTrack.extractRenderState(g);
    }
    private int homeTabHeight() { return font.width(HOME.title()) + 6; }
    /** The vertical "back to the overview" tab in the left strip. */
    private void homeTab(GuiGraphicsExtractor g, int y, int mouseX, int mouseY) {
        boolean hovered = Paint.inside(mouseX, mouseY, 0, y, STRIP, homeTabHeight());
        int fill = hovered ? Paint.darken(SURFACE, 0x20) : 0;
        int edge = hovered ? Paint.lighten(SURFACE, 0x40) : Paint.darken(SURFACE, 0x20);
        Paint.box(g, 0.5, y + 0.5, STRIP - 1.5, homeTabHeight() - 1, 0.5, fill, edge);
        Paint.turned(g, HOME.title(), 6F, y + homeTabHeight() / 2F, true, hovered ? Paint.lighten(BODY, 0x20) : BODY, false);
    }
    private void topicRow(GuiGraphicsExtractor g, Topic topic, int x, int y, int w, int h, int mouseX, int mouseY) {
        boolean lit = topic == open || Paint.inside(mouseX, mouseY, x, y, w, h) && mouseY >= listTop();
        Paint.fill(g, x + 1, y + 1, w - 2, h - 2, Paint.lighten(SURFACE, lit ? 0x40 : 0x20));
        int light = Paint.lighten(SURFACE, 0x50), shade = Paint.darken(SURFACE, 0x20);
        Paint.fill(g, (double) x + 1, y + 1, w - 2, 0.5, light);
        Paint.fill(g, (double) x + 1, y + 1, 0.5, h - 2, light);
        Paint.fill(g, (double) x + 1, y + h - 1, w - 2, 0.5, shade);
        Paint.fill(g, (double) x + w - 1, y + 1, 0.5, h - 2, shade);
        if (lit) Paint.edge(g, x + 1, y + 1, w - 2, h - 2, 1, 0xFF000000);
        int iconY = y + (h - 18) / 2;
        Paint.item(g, topic.icon(), x + 4, iconY + 1);
        Chrome.frameSlot(g, x + 3, iconY, 18, 18);
        List<FormattedCharSequence> lines = font.split(Component.literal(topic.title()), w - 28);
        int textY = y + (h - lines.size() * font.lineHeight) / 2;
        for (FormattedCharSequence line : lines) {
            Paint.text(g, line, x + 23, textY, HEADING, true);
            textY += font.lineHeight;
        }
    }
    private void page(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = pageX(), y = BAR_H, w = pageWidth(), h = height - BAR_H;
        int shade = Paint.darken(SURFACE, 0x15), light = Paint.lighten(SURFACE, 0x20), deep = Paint.darken(SURFACE, 0x30);
        Paint.fill(g, x, y, w, h, SURFACE);
        Paint.fill(g, (double) x, y, w, 0.5, light);
        Paint.fill(g, (double) x, y + 0.5, w, 0.6, shade);
        Paint.fill(g, x, y + 1, w, HEADER_H - 1, Paint.darken(SURFACE, 0x08));
        Paint.fill(g, (double) x, y + 11.5, w, 0.5, deep);
        Paint.fill(g, x, y + h - 1, w, 1, deep);
        Paint.fill(g, (double) x, y, 0.6, h, light);
        Paint.fill(g, x + 0.6, y + 0.5, 0.6, h - 1, shade);
        Paint.fill(g, x + w - 0.6, y, 0.6, HEADER_H, light);
        Paint.fill(g, x + w - 1.2, y + 0.5, 0.6, HEADER_H - 1, shade);
        if (pageTrack.shown() && pageTrack.isMouseOver(mouseX, mouseY)) Paint.fill(g, x + w - 4, y + HEADER_H, 4, h - HEADER_H, Paint.fade(Paint.lighten(SURFACE, 0x50), 0.2F));
        Paint.text(g, open.title(), x + 5, y + 3, HEADING, true);
        g.enableScissor(x + 1, y + HEADER_H, x + w - 4, y + h - 1);
        int textY = y + HEADER_H + 4 - pageScroll.offset();
        var pose = g.pose();
        for (FormattedCharSequence line : heading) {
            pose.pushMatrix();
            pose.translate(x + 5F, textY);
            pose.scale(1.5F, 1.5F);
            Paint.text(g, line, 0, 0, BODY, false);
            pose.popMatrix();
            textY += (int) (font.lineHeight * 1.5F);
        }
        textY += 4;
        for (FormattedCharSequence line : body) {
            Paint.text(g, line, x + 4, textY, BODY, false);
            textY += font.lineHeight;
        }
        g.disableScissor();
        pageTrack.extractRenderState(g);
    }

    // endregion
    // region input

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        double mouseX = event.x(), mouseY = event.y();
        if (pageTrack.isMouseOver(mouseX, mouseY) && pageTrack.mouseClicked(event, doubleClick)) { setFocused(pageTrack); setDragging(true); return true; }
        if (navCollapsed) return false;
        if (navTrack.isMouseOver(mouseX, mouseY) && navTrack.mouseClicked(event, doubleClick)) { setFocused(navTrack); setDragging(true); return true; }
        if (open != HOME && Paint.inside(mouseX, mouseY, 0, BAR_H + 12, STRIP, homeTabHeight())) { show(HOME); return true; }
        if (!Paint.inside(mouseX, mouseY, STRIP, listTop(), NAV_W - STRIP - 1, height - listTop() - 2)) return false;
        int rowY = listTop() - navScroll.offset();
        for (int i = 0; i < TOPICS.size(); i++) {
            if (Paint.inside(mouseX, mouseY, STRIP, rowY, rowWidth(), rowHeights.get(i))) { show(TOPICS.get(i)); return true; }
            rowY += rowHeights.get(i);
        }
        return false;
    }
    @Override public boolean mouseReleased(MouseButtonEvent event) {
        navTrack.onRelease(event);
        pageTrack.onRelease(event);
        return super.mouseReleased(event);
    }
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        boolean page = minecraft.hasShiftDown();
        if (!navCollapsed && mouseX < NAV_W && mouseY > BAR_H && navScroll.wheel(scrollY, page)) return true;
        if (mouseX >= pageX() && mouseY > BAR_H && pageScroll.wheel(scrollY, page)) return true;
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
    @Override public boolean isPauseScreen() { return true; }

    // endregion
}
