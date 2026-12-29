package net.solarspire.draconicnext.common.client.machine;

import net.solarspire.draconicnext.api.energy.EnergyCoreController.StabilizerRule;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.MachineScreen;
import net.solarspire.draconicnext.common.client.ui.Button;
import net.solarspire.draconicnext.common.client.ui.Chrome;
import net.solarspire.draconicnext.common.client.ui.ColourPicker;
import net.solarspire.draconicnext.common.client.ui.Eased;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Hint;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.menu.MachineMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import java.util.ArrayList;
import java.util.List;

/**
 * Energy core control panel. Online it reads out capacity, charge, transfer and the time until full or empty above the
 * energy gauge; offline it lists what the structure still needs. Buttons switch the core, change its tier, assemble it
 * and toggle the build guide; the layer selector above the panel is client-side and read by the core renderer. The swatch
 * in the top right corner opens a colour picker for the core's colour (live, back to the charge colour with "Default").
 */
public final class EnergyCoreScreen extends MachineScreen {
    /**
     * Build guide layer drawn by the core renderer: -1 follows the viewer (rings closer to the core than the camera),
     * otherwise the rings up to {@code layer + 0.5} blocks from the core. 7 covers the tier 8 shell.
     */
    public static int layer = -1;
    private static final int MAX_LAYER = 7;
    private static final int TOGGLE = 0, TIER_DOWN = 1, TIER_UP = 2, ASSEMBLE = 3, GUIDE = 4;
    private static final int GOLD = 0xFFAA00, MUTED = 0x555555;
    private final Eased gauge = Eased.bar();
    private Button activate, tierUp, tierDown, guide, assemble, layerDown, layerUp;
    /** Colour picked but not yet sent, and the last colour sent (-1 = charge colour, -2 = nothing yet). */
    private int pendingColour = -2, sentColour = -2;
    /** Ticks until the core is full (charging) or empty (draining); 0 when idle. */
    private long etaTicks;

    public EnergyCoreScreen(MachineMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, 180, 210); }

    private int flags() { return menu.coreFlags(); }
    private boolean online() { return menu.active(); }
    private boolean stabilizersValid() { return (flags() & 1) != 0; }
    private boolean structureValid() { return (flags() & 2) != 0; }
    private boolean guideOn() { return (flags() & 4) != 0; }
    private boolean forming() { return (flags() & 8) != 0; }
    private int tier() { return menu.progress(); }
    private StabilizerRule rule() { return net.solarspire.draconicnext.common.block.EnergyCoreBlockEntity.rules(Math.clamp(tier(), 1, 8)).stabilizerRule(); }

    @Override protected void init() {
        super.init();
        int x = leftPos, y = topPos;
        guide = addRenderableWidget(Button.vanilla(x + 9, y + 83, 162, 12, "").onPress(() -> sendButton(GUIDE))
                .label(() -> Fmt.tr("button.de.buildGuide.txt") + " " + Fmt.tr(guideOn() ? "gui.de.active.txt" : "gui.de.inactive.txt")));
        tierDown = addRenderableWidget(Button.vanilla(x + 9, y + 96, 80, 12, Fmt.tr("button.de.tierDown.txt")).onPress(() -> sendButton(TIER_DOWN)));
        tierUp = addRenderableWidget(Button.vanilla(x + 91, y + 96, 80, 12, Fmt.tr("button.de.tierUp.txt")).onPress(() -> sendButton(TIER_UP)));
        activate = addRenderableWidget(Button.vanilla(x + 9, y + 109, 162, 12, "").onPress(() -> sendButton(TOGGLE))
                .label(() -> Fmt.tr(online() || forming() ? "button.de.deactivate.txt" : "button.de.activate.txt")));
        assemble = addRenderableWidget(Button.vanilla(x + 9, y + 109, 162, 12, Fmt.tr("button.de.assembleCore.txt")).onPress(() -> sendButton(ASSEMBLE)));
        layerDown = addRenderableWidget(Button.vanilla(x + 5, y - 13, 70, 12, "Layer-").onPress(() -> layer = Math.clamp(layer - 1, -1, MAX_LAYER)));
        layerUp = addRenderableWidget(Button.vanilla(x + 105, y - 13, 70, 12, "Layer+").onPress(() -> layer = Math.clamp(layer + 1, -1, MAX_LAYER)));
        var swatch = new net.solarspire.draconicnext.common.client.ui.Skins.Solid(0xFF000000, 0xFF555555, 0xFF777777) {
            @Override public int fill(Button button, boolean hovered) { return 0xFF000000 | shownColour(); }
        };
        addRenderableWidget(new Button(x + imageWidth - 19, y + 4, 14, 10, swatch, "").onPress(() -> overlays.openOnly(new ColourPicker(
                leftPos + (imageWidth - ColourPicker.WIDTH) / 2, topPos + 14, menu.coreColour(), DEFAULT_SWATCH, true, colour -> pendingColour = colour))));
        hints.add(Hint.text(x + imageWidth - 19, y + 4, 14, 10, Fmt.tr("gui.draconicnext.energy_core.colour")));
        hints.add(Hint.strings(x + 40, y + 27, imageWidth - 80, 8, () -> List.of(ChatFormatting.GRAY + "[" + Fmt.grouped(menu.capacity()) + " RF]")).delay(0).when(this::online));
        hints.add(Hint.strings(x + 40, y + 48, imageWidth - 80, 8, () -> List.of(ChatFormatting.GRAY + "[" + Fmt.grouped(menu.energy()) + " RF]")).delay(0).when(this::online));
        hints.add(new Hint(x + 5, y + 92, 170, Chrome.GAUGE_WIDTH, () -> Chrome.gaugeText(menu.energy(), menu.capacity())).delay(0).when(this::online));
        hints.add(Hint.strings(x + 40, y + 80, imageWidth - 80, 8, this::etaLines).delay(0).when(() -> online() && menu.transferRate() != 0));
        refresh();
    }

    /** What the core looks like empty-ish with no custom colour: the violet end of the charge colour. */
    private static final int DEFAULT_SWATCH = 0x732BFF;
    private int shownColour() {
        int colour = pendingColour != -2 ? pendingColour : menu.coreColour();
        return colour < 0 ? DEFAULT_SWATCH : colour;
    }
    @Override protected void containerTick() {
        super.containerTick();
        if (pendingColour != -2 && pendingColour != sentColour && ticks % 3 == 0) sendColour();
    }
    @Override public void removed() {
        if (pendingColour != -2 && pendingColour != sentColour) sendColour();
        super.removed();
    }
    private void sendColour() {
        sentColour = pendingColour;
        sendButton(pendingColour < 0 ? MachineMenu.CORE_COLOUR_DEFAULT : MachineMenu.CORE_COLOUR_FLAG | pendingColour & 0xFFFFFF);
    }
    @Override protected void refresh() {
        boolean idle = !online() && !forming();
        if (!online()) {
            tierUp.disabled = tier() >= 8;
            tierDown.disabled = tier() <= 1;
        }
        tierUp.setVisible(idle); tierDown.setVisible(idle); guide.setVisible(idle);
        assemble.setVisible(!structureValid() && !forming());
        activate.setVisible(structureValid() || forming());
        layerUp.setVisible(guideOn()); layerDown.setVisible(guideOn());
        long rate = menu.transferRate();
        long room = rate > 0 ? menu.capacity() - menu.energy() : menu.energy();
        etaTicks = rate == 0 ? 0 : Math.abs(room / rate);
    }

    // region text

    private static final long TICKS_PER_DAY = 20L * 60 * 60 * 24;
    private long years() { return etaTicks / (TICKS_PER_DAY * 365); }
    private long days() { return etaTicks / TICKS_PER_DAY % 365; }
    private String eta() {
        if (years() > 0) return years(years()) + ", " + days() + " Days";
        return (days() > 0 ? days() + " Days, " : "") + Fmt.clock(etaTicks);
    }
    private List<String> etaLines() {
        List<String> lines = new ArrayList<>();
        lines.add(ChatFormatting.AQUA + "ETA");
        if (years() > 0) lines.add(ChatFormatting.GOLD + years(years()));
        if (etaTicks >= TICKS_PER_DAY) lines.add(ChatFormatting.GOLD + "" + days() + " Days");
        lines.add(ChatFormatting.GOLD + Fmt.clock(etaTicks));
        return lines;
    }
    private static final String[] YEAR_SCALES = {"", " Thousand", " Million", " Billion", " Trillion", " Quadrillion", " Quintillion"};
    /** Years in words for very long waits: {@code 12 Years}, {@code 3.45 Million Years}. */
    public static String years(long years) {
        int scale = 0;
        double value = years;
        while (value >= 1000 && scale < YEAR_SCALES.length - 1) { value /= 1000; scale++; }
        return (scale == 0 ? Long.toString(years) : Fmt.decimal(value, 2)) + YEAR_SCALES[scale] + " Years";
    }
    private String firstFault() {
        BlockPos pos = BlockPos.of(menu.invalidPos());
        String expected = BuiltInRegistries.BLOCK.getKey(BuiltInRegistries.BLOCK.byId(menu.expectedBlock())).toString();
        return "Error At: x:" + pos.getX() + ", y:" + pos.getY() + ", z:" + pos.getZ() + " Expected: " + expected;
    }

    // endregion
    // region paint

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos, y = topPos, centre = x + imageWidth / 2;
        Chrome.panel(g, x, y, imageWidth, imageHeight);
        Chrome.inventoryCentred(g, centre, y + 125);
        Paint.centred(g, Fmt.tr("gui.de.energyStorageCore.name", String.valueOf(tier())), centre, y + 5, Fmt.TITLE, true);
        if (online()) onlineReadout(g, centre, y);
        else offlineReadout(g, centre, y);
    }
    private void onlineReadout(GuiGraphicsExtractor g, int centre, int y) {
        Paint.centred(g, Fmt.tr("gui.de.capacity.txt"), centre, y + 16, GOLD, true);
        Paint.centred(g, tier() == 8 ? Fmt.tr("gui.de.almostInfinite.txt") : Fmt.compact(menu.capacity()), centre, y + 27, MUTED, false);
        double share = menu.capacity() <= 0 ? 0 : (double) menu.energy() / menu.capacity();
        Paint.centred(g, Fmt.tr("info.bc.charge.txt"), centre, y + 38, GOLD, true);
        Paint.centred(g, Fmt.compact(menu.energy()) + "RF [" + Fmt.decimal(share * 100, 3) + "%]", centre, y + 49, MUTED, false);
        long rate = menu.transferRate();
        String direction = rate > 0 ? ".charge" : rate < 0 ? ".discharge" : "";
        Paint.centred(g, Fmt.tr("gui.de.transfer" + direction + ".txt"), centre, y + 59, GOLD, true);
        String sign = rate > 0 ? "+" : rate < 0 ? "-" : "";
        int colour = rate > 0 ? 0x00FF00 : rate < 0 ? 0xFF0000 : 0x222222;
        Paint.centred(g, sign + Fmt.compact(Math.abs(rate)) + " RF/t", centre, y + 70, colour, rate > 0);
        if (rate != 0) Paint.centred(g, eta(), centre, y + 80, MUTED, false);
    }
    private void offlineReadout(GuiGraphicsExtractor g, int centre, int y) {
        boolean stabilizers = stabilizersValid(), structure = structureValid();
        Paint.centred(g, Fmt.tr("gui.de.stabilizers.txt") + ": " + Fmt.tr(stabilizers ? "gui.de.valid.txt" : "gui.de.invalid.txt"),
                centre, y + 18, stabilizers ? 0x00FF00 : 0xFF0000, stabilizers);
        StabilizerRule rule = rule();
        Paint.centred(g, Fmt.tr(rule.large() ? "gui.draconicnext.energy_core.large_stabilizers" : "gui.draconicnext.energy_core.stabilizers",
                String.valueOf(rule.count()), String.valueOf(rule.minDistance()), String.valueOf(rule.maxDistance())), centre, y + 28, 0x777777, false);
        // Large tiers: one more line saying what a large stabilizer is.
        int shift = rule.large() ? 9 : 0;
        if (rule.large()) Paint.centred(g, Fmt.tr("gui.draconicnext.energy_core.large_stabilizers.hint"), centre, y + 37, 0x777777, false);
        Paint.centred(g, Fmt.tr("gui.de.core.txt") + ": " + Fmt.tr(structure ? "gui.de.valid.txt" : "gui.de.invalid.txt"),
                centre, y + 36 + shift, structure ? 0x00FF00 : 0xFF0000, structure);
        if (!structure) Paint.paragraph(g, Component.literal(firstFault()), centre, y + 46 + shift, imageWidth, 0xFF0000, false, true);
        if (forming()) Paint.centred(g, Fmt.tr("gui.draconicnext.energy_core.forming"), centre, y + 66 + shift, 0x30E0FF, true);
    }
    @Override protected void paintFront(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        if (online()) Chrome.gauge(g, leftPos + 5, topPos + 92, 170, true, gauge.follow(Chrome.fraction(menu.energy(), menu.capacity())));
        if (guideOn()) Paint.centred(g, layer < 0 ? "All" : String.valueOf(layer), leftPos + imageWidth / 2, topPos - 10, 0xFFFFFF, true);
    }

    // endregion
}
