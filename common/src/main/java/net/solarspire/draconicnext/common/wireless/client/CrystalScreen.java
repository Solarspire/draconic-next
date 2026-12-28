package net.solarspire.draconicnext.common.wireless.client;

import net.solarspire.draconicnext.common.block.CrystalRelayBlock;
import net.solarspire.draconicnext.common.client.ui.Button;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Overlay;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.ScrollTrack;
import net.solarspire.draconicnext.common.client.ui.Scroller;
import net.solarspire.draconicnext.common.client.ui.Skins;
import net.solarspire.draconicnext.common.client.ui.UiMenuScreen;
import net.solarspire.draconicnext.common.wireless.CrystalFlowPayload;
import net.solarspire.draconicnext.common.wireless.CrystalMenu;
import net.solarspire.draconicnext.common.wireless.WirelessCrystalBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import java.util.ArrayList;
import java.util.List;

/**
 * Energy crystal screen: the crystal's name, a "Links" header with Clear Links (and Clear Receivers on wireless
 * crystals), and the scrolled list of links with their average flow (wireless receivers in orange-red). Clicking a link
 * opens a small Identify / UnLink menu at the pointer.
 */
public final class CrystalScreen extends UiMenuScreen<CrystalMenu> {
    private static final int LIST_Y = 26, LIST_W = 189, LIST_H = 144, ROW_W = LIST_W - 11, ROW_H = 25;
    private record Link(boolean receiver, int index, BlockPos pos, int side, long flow, boolean input) {}
    private final Scroller scroller = new Scroller(LIST_H - 2);
    private ScrollTrack track;
    private Button clearReceivers;

    public CrystalScreen(CrystalMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, 190, 170); }

    /** Client handler of {@link CrystalFlowPayload}. */
    public static void accept(CrystalFlowPayload payload) {
        var player = Minecraft.getInstance().player;
        if (player != null && player.containerMenu instanceof CrystalMenu menu && menu.containerId == payload.containerId()) menu.accept(payload);
    }

    @Override protected void init() {
        super.init();
        addRenderableWidget(new Button(leftPos + imageWidth - 60, topPos + 14, 60, 12, Skins.solid(0xFF000000, 0xFFFF0000, 0xFF400090), Fmt.tr("eNet.de.clearLinks.gui"))
                .onPress(() -> sendButton(CrystalMenu.CLEAR_LINKS)));
        clearReceivers = addRenderableWidget(new Button(leftPos + imageWidth - 150, topPos + 14, 90, 12, Skins.solid(0xFF000000, 0xFFFF0000, 0xFF400090), Fmt.tr("eNet.de.clearReceivers.gui"))
                .onPress(() -> sendButton(CrystalMenu.CLEAR_RECEIVERS)));
        track = addRenderableWidget(new ScrollTrack(leftPos + LIST_W - 10, topPos + LIST_Y + 1, 10, LIST_H - 2, scroller));
        track.keepTrack = true;
        refresh();
    }
    private List<Link> links() {
        var view = menu.view();
        List<Link> links = new ArrayList<>();
        for (int i = 0; i < Math.min(view.links().size(), view.linkFlows().size()); i++) {
            links.add(new Link(false, i, view.links().get(i), -1, view.linkFlows().get(i), false));
        }
        for (int i = 0; i < Math.min(view.receivers().size(), view.receiverFlows().size()); i++) {
            int side = i < view.receiverSides().size() ? view.receiverSides().get(i) : -1;
            links.add(new Link(true, i, view.receivers().get(i), side, view.receiverFlows().get(i), view.inputMode()));
        }
        return links;
    }
    @Override protected void refresh() {
        clearReceivers.setVisible(menu.view().wireless());
        scroller.content(links().size() * ROW_H, ROW_H);
    }
    private int rowTop(int index) { return topPos + LIST_Y + 1 + index * ROW_H - scroller.offset(); }
    private boolean overList(double mouseX, double mouseY) { return Paint.inside(mouseX, mouseY, leftPos, topPos + LIST_Y, LIST_W, LIST_H); }
    private String blockName(BlockPos pos) {
        if (minecraft.level == null) return "Unknown Tile...";
        // A receiver can be a port of a large machine; show the machine's name.
        BlockPos root = net.solarspire.draconicnext.common.wireless.EnergyDevices.root(minecraft.level, pos);
        return minecraft.level.getBlockState(root == null ? pos : root).getBlock().getName().getString();
    }

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos, y = topPos;
        Paint.box(g, x, y, imageWidth, imageHeight, 0xFF000000, 0xFF909090);
        Paint.centred(g, title, x + imageWidth / 2, y + 4, Fmt.TITLE, true);
        Paint.fill(g, x, y + 13, imageWidth, 1, 0xFF909090);
        Paint.text(g, Fmt.tr("eNet.de.hudLinks.info") + ":", x + 5, y + 17, 0x00BF00, true);
        Paint.fill(g, x, y + 26, imageWidth, 1, 0x30909090);
        List<Link> links = links();
        boolean pointerFree = !overlays.isOpen() && overList(mouseX, mouseY);
        g.enableScissor(x + 1, y + LIST_Y + 1, x + LIST_W - 1, y + LIST_Y + LIST_H - 1);
        for (int i = 0; i < links.size(); i++) {
            Link link = links.get(i);
            int rowX = x + 1, rowY = rowTop(i);
            if (rowY + ROW_H < y + LIST_Y || rowY > y + LIST_Y + LIST_H) continue;
            boolean hovered = pointerFree && Paint.inside(mouseX, mouseY, rowX, rowY, ROW_W, ROW_H);
            Paint.box(g, rowX, rowY, ROW_W, ROW_H, 0x50FFFFFF, hovered ? 0x90FFFFFF : 0);
            Paint.text(g, Paint.fit(link.index() + ": " + blockName(link.pos()), ROW_W - 6, "..."), rowX + 3, rowY + 3, link.receiver() ? 0xFF4000 : 0xF08300, true);
            String mode = link.receiver() && link.input() ? "eNet.de.input.info" : "eNet.de.output.info";
            Paint.text(g, Fmt.tr(mode) + ": " + Fmt.compact(link.flow()) + " RF/t", rowX + 3, rowY + 14, 0x00CCCC, true);
        }
        g.disableScissor();
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (overlays.isOpen()) return super.mouseClicked(event, doubleClick);
        // The rows come first: a container screen reports every click inside its panel as used.
        List<Link> links = overList(event.x(), event.y()) ? links() : List.of();
        for (int i = 0; i < links.size(); i++) {
            if (!Paint.inside(event.x(), event.y(), leftPos + 1, rowTop(i), ROW_W, ROW_H)) continue;
            clickSound();
            overlays.openOnly(new LinkMenu(links.get(i), (int) event.x(), (int) event.y()));
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!overlays.isOpen() && overList(mouseX, mouseY) && scroller.wheel(scrollY, minecraft.hasShiftDown())) return true;
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
    private void clickSound() { minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1F, 0.25F)); }

    /** Identify / UnLink for one link, opened at the pointer and kept inside the panel. */
    private final class LinkMenu extends Overlay {
        private static final int W = 70, ITEM_H = 12;
        private final Link link;

        LinkMenu(Link link, int mouseX, int mouseY) {
            super(Math.min(mouseX, leftPos + imageWidth - W), mouseY + 2 * ITEM_H > topPos + imageHeight ? mouseY - 2 * ITEM_H : mouseY, W, 2 * ITEM_H);
            this.link = link;
        }
        @Override protected void paint(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            Paint.box(g, x + W - 5, y - 5, 5, 5, 0xFFFF0000, 0xFF000000);
            Paint.box(g, x, y - 5, W - 5, 5, 0xFF000000, 0xFF000000);
            item(g, y, "eNet.de.identify.gui", mouseX, mouseY);
            item(g, y + ITEM_H, "eNet.de.unlink.gui", mouseX, mouseY);
        }
        private void item(GuiGraphicsExtractor g, int itemY, String key, int mouseX, int mouseY) {
            boolean hovered = Paint.inside(mouseX, mouseY, x, itemY, W, ITEM_H);
            Paint.box(g, x, itemY, W, ITEM_H, 0xFF000000, hovered ? 0xFF0000FF : 0xFF00FF00);
            Paint.centred(g, Fmt.tr(key), x + W / 2, itemY + 2, hovered ? Button.TEXT_HOVER : Button.TEXT, true);
        }
        @Override protected boolean click(MouseButtonEvent event, boolean doubleClick) {
            clickSound();
            if (event.y() < y + ITEM_H) identify();
            else {
                sendButton((link.receiver() ? CrystalMenu.UNLINK_RECEIVER : CrystalMenu.UNLINK) + link.index());
                close();
            }
            return true;
        }
        private void identify() {
            if (minecraft.level == null) return;
            BlockPos crystal = menu.view().pos();
            var block = minecraft.level.getBlockState(crystal).getBlock();
            int tier = block instanceof CrystalRelayBlock relay ? relay.tier() : block instanceof WirelessCrystalBlock wireless ? wireless.tier() : 0;
            CrystalIdentifyEffect.start(crystal, link.pos(), link.receiver() ? link.side() : -1, tier);
        }
    }
}
