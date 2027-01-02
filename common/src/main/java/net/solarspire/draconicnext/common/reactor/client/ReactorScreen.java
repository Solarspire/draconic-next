package net.solarspire.draconicnext.common.reactor.client;

import net.solarspire.draconicnext.api.reactor.ReactorController;
import net.solarspire.draconicnext.api.reactor.ReactorPhase;
import net.solarspire.draconicnext.api.reactor.ReactorSignal;
import net.solarspire.draconicnext.common.client.obj.ObjModels;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.GuiMesh;
import net.solarspire.draconicnext.common.client.shader.ShaderSettings;
import net.solarspire.draconicnext.common.client.ui.Button;
import net.solarspire.draconicnext.common.client.ui.Chrome;
import net.solarspire.draconicnext.common.client.ui.Eased;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Hint;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.Sheet;
import net.solarspire.draconicnext.common.client.ui.Skins;
import net.solarspire.draconicnext.common.client.ui.UiMenuScreen;
import net.solarspire.draconicnext.common.reactor.ReactorMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.player.Inventory;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reactor control screen. Four gauges with sliding markers (core heat, containment, energy reservoir, fuel burn-up)
 * flank the core preview; under them the status line, then either the statistics box (drive with -/+, generation,
 * containment upkeep, fuel time; or the priming readout), or, while cold, the fuel slots and inventory. The control
 * column holds prime/activate/shutdown, the fail-safe latch and the comparator signal panel, which slides out of the
 * right edge. Once the reactor is beyond saving the box explains and the column counts down.
 */
public final class ReactorScreen extends UiMenuScreen<ReactorMenu> {
    private static final Sheet ART = Sheet.gui("reactor");
    /** 16 frames of the core sphere (left half) and its hot spots (right half), 64px each, 4x4 per half. */
    private static final Sheet PREVIEW = Sheet.gui("reactor_core_preview", 512, 256);
    private static final String KEY = "gui.draconicnext.reactor.";
    private static final ChatFormatting[] PHASE_COLOURS = {ChatFormatting.RED, ChatFormatting.DARK_AQUA, ChatFormatting.LIGHT_PURPLE,
            ChatFormatting.GREEN, ChatFormatting.LIGHT_PURPLE, ChatFormatting.LIGHT_PURPLE, ChatFormatting.DARK_RED};
    private static final ChatFormatting[] STABILITY_COLOURS = {ChatFormatting.GREEN, ChatFormatting.YELLOW, ChatFormatting.GOLD,
            ChatFormatting.RED, ChatFormatting.DARK_RED};
    private static final int SIGNAL_Y = 103, SIGNAL_PITCH = 11, GAUGE_TRAVEL = 107;
    /** Priming targets shown on the readout (docs/next/reactor.md). */
    private static final double PRIME_FIELD = 0.25, IGNITION_FIELD = 0.5, IGNITION_HEAT = 2000;
    /** The signal panel stays open between visits. */
    private static boolean signalsOpen;
    private static float signalSlide;
    private float lastSlide = signalSlide, preview, lastPreview;
    private final Eased[] markers = {new Eased(90), new Eased(90), new Eased(90), new Eased(90)};
    private final List<Button> signalButtons = new ArrayList<>();
    private Button prime, activate, shutdown, failSafe, driveDown, driveUp, signalToggle;

    public ReactorScreen(ReactorMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, 248, 222); }

    // region state

    private ReactorPhase phase() { return menu.phase(); }
    private boolean cold() { return phase() == ReactorPhase.COLD; }
    private boolean doomed() { return phase() == ReactorPhase.BEYOND_HOPE; }
    private boolean live() { return !cold() && !doomed(); }
    /** The comparator signal panel while it is out. */
    @Override public List<int[]> extraAreas() {
        int width = (int) (signalSlide * 70);
        return width <= 0 ? List.of() : List.of(new int[]{leftPos + imageWidth, topPos + SIGNAL_Y, width, ReactorSignal.values().length * SIGNAL_PITCH + 3});
    }
    private boolean signalControls() { return live() && menu.hasComponent(); }
    private boolean reacting() { return phase() == ReactorPhase.RUNNING || phase() == ReactorPhase.STOPPING; }
    private static double unit(double value) { return Double.isNaN(value) ? 0 : Math.clamp(value, 0, 1); }
    private double[] gaugeLevels() {
        return new double[]{
                unit(menu.temperature() / ReactorController.HEAT_DISPLAY_MAX),
                unit(menu.containment() / Math.max(menu.maxContainment(), 1)),
                unit(menu.reservoir() / (double) Math.max(menu.maxReservoir(), 1)),
                unit(menu.chaos() / Math.max(menu.fuel() + menu.chaos(), 1))};
    }
    private ChatFormatting stabilityColour() { return STABILITY_COLOURS[menu.stability().ordinal()]; }

    // endregion
    // region controls

    @Override protected void init() {
        super.init();
        int x = leftPos, y = topPos;
        prime = control(182, 199, 54, 14, Fmt.tr(KEY + "prime.btn"), ReactorMenu.CHARGE);
        activate = control(182, 182, 54, 14, Fmt.tr("gui.reactor.activate.btn"), ReactorMenu.ACTIVATE);
        shutdown = control(182, 199, 54, 14, Fmt.tr("gui.reactor.shutdown.btn"), ReactorMenu.SHUTDOWN);
        failSafe = addRenderableWidget(new Button(x + 182, y + 165, 54, 14, new Skins.Solid(0xFF000000, 0xFF555555, 0xFF777777) {
            @Override public int fill(Button button, boolean hovered) { return menu.failSafe() ? 0xFF4040FF : 0xFF000000; }
        }, Fmt.tr("gui.reactor.failSafe.btn")).onPress(() -> sendButton(ReactorMenu.FAIL_SAFE)));
        driveDown = addRenderableWidget(Button.solid(x + 148, y + 141, 11, 10, "-")
                .onPress(() -> sendButton(minecraft.hasShiftDown() ? ReactorMenu.DRIVE_DOWN_BIG : ReactorMenu.DRIVE_DOWN)));
        driveUp = addRenderableWidget(Button.solid(x + 161, y + 141, 11, 10, "+")
                .onPress(() -> sendButton(minecraft.hasShiftDown() ? ReactorMenu.DRIVE_UP_BIG : ReactorMenu.DRIVE_UP)));
        signalToggle = addRenderableWidget(Button.solid(x + 182, y + 138, 54, 24, "").onPress(() -> signalsOpen = !signalsOpen));
        signalButtons.clear();
        for (ReactorSignal signal : ReactorSignal.values()) {
            String key = KEY + "signal." + signal.name().toLowerCase(Locale.ROOT);
            int rowY = y + SIGNAL_Y + 2 + signal.ordinal() * SIGNAL_PITCH;
            Skins.Solid skin = new Skins.Solid(0, 0, 0) {
                @Override public int fill(Button button, boolean hovered) { return menu.signal() == signal ? 0xFFAA0000 : hovered ? 0xFF656565 : 0xFF454545; }
                @Override public int edge(Button button, boolean hovered) { return fill(button, hovered); }
            };
            signalButtons.add(addRenderableWidget(new Button(x + imageWidth + 2, rowY, 66, 10, skin, Fmt.tr(key + ".btn"))
                    .onPress(() -> sendButton(ReactorMenu.SIGNAL + signal.ordinal()))));
            hints.add(Hint.text(x + imageWidth + 2, rowY, 66, 10, Fmt.tr(key + ".txt")).when(() -> signalSlide == 1 && menu.hasComponent()));
        }
        String[] statHelp = {"drive.txt", "generation.txt", "upkeep.txt", "fuelTime.txt"};
        for (int i = 0; i < statHelp.length; i++) hints.add(Hint.text(x + 10, y + 140 + i * 19, i == 0 ? 136 : 162, 8, Fmt.tr(KEY + statHelp[i])).delay(2).when(this::live));
        hints.add(Hint.strings(x + 11, y + 5, 14, 112, this::heatLines).delay(5));
        hints.add(Hint.strings(x + 35, y + 5, 14, 112, this::containmentLines).delay(5));
        hints.add(Hint.strings(x + 199, y + 5, 14, 112, this::reservoirLines).delay(5));
        hints.add(Hint.strings(x + 223, y + 5, 14, 112, this::fuelLines).delay(5));
        hints.add(Hint.text(x + 182, y + 165, 54, 14, Fmt.tr(KEY + "failSafe.txt")).when(this::live));
        hints.add(Hint.text(x + 180, y + 138, 58, 24, Fmt.tr("gui.reactor.redstoneMode.txt")).when(this::signalControls));
        refresh();
    }
    private Button control(int x, int y, int width, int height, String label, int id) {
        return addRenderableWidget(Button.solid(leftPos + x, topPos + y, width, height, label).onPress(() -> sendButton(id)));
    }

    @Override protected void refresh() {
        lastPreview = preview;
        preview += previewSpeed();
        lastSlide = signalSlide;
        signalSlide = Math.clamp(signalSlide + (signalsOpen ? 0.1F : -0.1F), 0F, 1F);
        prime.setVisible(menu.canCharge());
        shutdown.setVisible(!prime.isVisible() && menu.canStop());
        activate.setVisible(menu.canActivate());
        failSafe.setVisible(live()); driveDown.setVisible(live()); driveUp.setVisible(live());
        signalToggle.setVisible(signalControls());
        for (Button button : signalButtons) button.setVisible(signalSlide == 1 && menu.hasComponent());
    }

    // endregion
    // region hover text

    private List<String> heatLines() { return List.of(Fmt.tr(KEY + "heat.info"), Fmt.grouped(Math.round(menu.temperature())) + "C"); }
    private List<String> containmentLines() {
        List<String> lines = new ArrayList<>();
        lines.add(Fmt.tr(KEY + "containment.info"));
        if (menu.maxContainment() > 0) lines.add(Fmt.percent(menu.containment() / menu.maxContainment(), 2));
        lines.add(Fmt.grouped((long) menu.containment()) + " / " + Fmt.grouped((long) menu.maxContainment()));
        lines.add(stabilityColour() + Fmt.tr(KEY + "stress.info") + ": " + Fmt.percent(menu.stress()));
        return lines;
    }
    private List<String> reservoirLines() {
        List<String> lines = new ArrayList<>();
        lines.add(Fmt.tr(KEY + "reservoir.info"));
        if (menu.maxReservoir() > 0) lines.add(Fmt.percent((double) menu.reservoir() / menu.maxReservoir(), 2));
        lines.add(Fmt.grouped(menu.reservoir()) + " / " + Fmt.grouped(menu.maxReservoir()));
        return lines;
    }
    private List<String> fuelLines() {
        double total = menu.fuel() + menu.chaos();
        List<String> lines = new ArrayList<>();
        lines.add(Fmt.tr(KEY + "burnUp.info"));
        if (total > 0) lines.add(Fmt.percent(menu.chaos() / total, 2));
        lines.add(Fmt.decimal(menu.chaos(), 2) + " / " + Fmt.decimal(total, 2));
        return lines;
    }
    /** Run time left at the current burn rate, or a dash. */
    private String fuelTime() {
        double burn = menu.fuelBurnRate();
        if (burn <= 1e-9 || !reacting()) return "--";
        long seconds = (long) Math.min(menu.fuel() / burn / 20, 359_999);
        return seconds >= 3600 ? seconds / 3600 + "h " + seconds % 3600 / 60 + "m" : seconds / 60 + "m " + seconds % 60 + "s";
    }

    // endregion
    // region paint

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos, y = topPos;
        int panel = (int) ((lastSlide + (signalSlide - lastSlide) * partialTick) * 70);
        if (panel > 0) Paint.box(g, x + imageWidth, y + SIGNAL_Y, panel, ReactorSignal.values().length * SIGNAL_PITCH + 3, 0xFF000000, 0xFFFFFFFF);
        ART.draw(g, x, y, 0, 0, imageWidth, imageHeight);
        corePreview(g, partialTick);
        if (!cold()) Paint.box(g, x + 12, y + 138, 162, 77, 0xFF000000, 0xFFFFFFFF);
        if (live()) {
            if (phase() == ReactorPhase.WARMING_UP) primingReadout(g, y + 140);
            else statistics(g, y + 140);
        }
        if (doomed()) Paint.block(g, Fmt.tr(KEY + "beyondHope.txt"), x + 13, y + 139, 161, 77, 0xB0B0B0, false, false);
        if (cold()) {
            Chrome.inventory(g, x + 12, y + 139);
            for (int i = 0; i < 3; i++) {
                Chrome.slot(g, x + 182 + i * 18, y + 148);
                Chrome.slot(g, x + 182 + i * 18, y + 179);
            }
            Paint.centred(g, Fmt.tr("gui.reactor.fuelIn.txt"), x + 209, y + 139, 0xFFFFFF, true);
            Paint.centred(g, Fmt.tr("gui.reactor.chaosOut.txt"), x + 209, y + 170, 0xFFFFFF, true);
        }
        Paint.centred(g, Fmt.tr("gui.reactor.draconicReactor.txt"), x + imageWidth / 2, y + 4, Fmt.TITLE, true);
        statusLine(g);
        double[] levels = gaugeLevels();
        int[] columns = {11, 35, 199, 223};
        for (int i = 0; i < columns.length; i++) marker(g, columns[i], markers[i].follow(levels[i]));
        if (doomed()) {
            int countdown = menu.explosionCountdown();
            String text = Fmt.tr(KEY + "detonation.txt").replace("\\n", "\n") + "\n\n" + ChatFormatting.UNDERLINE
                    + (countdown >= 0 ? countdown / 20 + "s" : Fmt.tr(KEY + "calculating.txt"));
            Paint.block(g, text, x + 175, y + 138, 68, 80, 0xFF0000, false, true);
        }
    }
    @Override protected void paintFront(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        if (signalControls()) Paint.block(g, Fmt.tr("gui.reactor.rsMode.btn").replace("\\n", "\n"), leftPos + 180, topPos + 138, 58, 24, 0xFFFFFF, true, true);
    }
    /** Statistics rows: a blue label with its grey value 8px below, rows 19px apart. */
    private int stat(GuiGraphicsExtractor g, int y, String labelKey, String value) {
        Paint.text(g, Fmt.tr(labelKey), leftPos + 15, y, 0x00C0FF, false);
        Paint.text(g, value, leftPos + 18, y + 8, 0xB0B0B0, false);
        return y + 19;
    }
    private void statistics(GuiGraphicsExtractor g, int y) {
        String drive = Fmt.percent(menu.drive());
        if (reacting()) drive += "  (" + Fmt.tr(KEY + "reaction.info") + " " + Fmt.percent(menu.flux()) + ")";
        y = stat(g, y, KEY + "drive.info", (menu.drive() > 1.5 ? ChatFormatting.GOLD.toString() : "") + drive);
        y = stat(g, y, KEY + "generation.info", Fmt.grouped(Math.round(menu.generationRate())) + " FE/t");
        y = stat(g, y, KEY + "upkeep.info", Fmt.grouped(Math.round(menu.containmentUpkeep())) + " FE/t");
        stat(g, y, KEY + "fuelTime.info", fuelTime());
    }
    /** While warming up: field charge against the ignition share, heat against the ignition point, and the next step. */
    private void primingReadout(GuiGraphicsExtractor g, int y) {
        double max = menu.maxContainment(), field = max > 0 ? menu.containment() / max : 0;
        boolean fieldReady = field >= IGNITION_FIELD, heatReady = menu.temperature() >= IGNITION_HEAT;
        y = stat(g, y, KEY + "prime.field.info", (fieldReady ? ChatFormatting.GREEN : ChatFormatting.GOLD) + Fmt.percent(field)
                + ChatFormatting.GRAY + " / " + Fmt.percent(IGNITION_FIELD) + "  (" + Fmt.compact(Math.round(menu.containment())) + " FE)");
        y = stat(g, y, KEY + "prime.heat.info", (heatReady ? ChatFormatting.GREEN : ChatFormatting.GOLD) + Fmt.grouped(Math.round(menu.temperature()))
                + ChatFormatting.GRAY + " / " + Fmt.grouped(Math.round(IGNITION_HEAT)) + " C");
        y = stat(g, y, KEY + "upkeep.info", Fmt.grouped(Math.round(menu.containmentUpkeep())) + " FE/t");
        String next = fieldReady && heatReady ? ChatFormatting.GREEN + Fmt.tr(KEY + "prime.ready.txt")
                : field < PRIME_FIELD ? ChatFormatting.YELLOW + Fmt.tr(KEY + "prime.feed.txt") : ChatFormatting.AQUA + Fmt.tr(KEY + "prime.heating.txt");
        Paint.text(g, next, leftPos + 15, y, 0xFFFFFF, false);
    }
    /** "Status: phase (stability)"; the prefix is dropped when the line would reach the control column. */
    private void statusLine(GuiGraphicsExtractor g) {
        ReactorPhase phase = phase();
        String state = PHASE_COLOURS[phase.ordinal()] + Fmt.tr(KEY + "status." + phase.name().toLowerCase(Locale.ROOT));
        if (doomed()) state = ChatFormatting.DARK_RED + (ticks % 10 > 5 ? "**" + state + "**" : "--" + state + "--");
        else if (phase != ReactorPhase.COLD && phase != ReactorPhase.INVALID) {
            state += " " + stabilityColour() + "(" + Fmt.tr(KEY + "stability." + menu.stability().name().toLowerCase(Locale.ROOT)) + ")";
        }
        String line = ChatFormatting.GOLD + Fmt.tr("gui.reactor.status.info") + ": " + state;
        if (font.width(line) > 166) line = state;
        Paint.text(g, line, leftPos + 12, topPos + 129, 0xFFFFFF, !doomed());
    }
    /** A gauge marker: 14x5, slides over the gauge with sub-pixel precision. */
    private void marker(GuiGraphicsExtractor g, int column, float level) {
        float offset = (1 - level) * GAUGE_TRAVEL;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(0, offset - (int) offset);
        ART.draw(g, leftPos + column, topPos + 5 + (int) offset, 0, 222, 14, 5);
        pose.popMatrix();
    }

    /** Preview churn speed, like the core in the world: the reaction level, or a slow stir from heat while idle. */
    private float previewSpeed() {
        return (float) switch (phase()) {
            case RUNNING, STOPPING -> Math.clamp(0.15 + 0.85 * menu.flux(), 0, 1);
            case BEYOND_HOPE -> 1;
            default -> Math.clamp((menu.temperature() - 20) / 2000D, 0, 1) * 0.4;
        };
    }
    /**
     * The core (100px) and its containment shell (5% larger) centred at (width / 2, 70.5): through the reactor
     * shaders when enabled, otherwise the pre-rendered frames tinted by heat with the shell tinted by field strength.
     */
    private void corePreview(GuiGraphicsExtractor g, float partialTick) {
        float clock = lastPreview + (preview - lastPreview) * partialTick;
        float heat = ReactorRendering.heatGlow(menu.temperature());
        float coreHeat = ReactorRendering.coreHeat(menu.temperature()), unrest = ReactorRendering.coreUnrest(menu.stress(), phase() == ReactorPhase.BEYOND_HOPE);
        float field = menu.maxContainment() > 0 ? (float) (menu.containment() / menu.maxContainment()) : 0;
        float shell = ReactorRendering.shellPower(field, Math.min(1, field * 4), false);
        if (ShaderSettings.useScreenShaders()) {
            var sphere = ObjModels.get(ReactorRendering.CORE_MESH).quads();
            float cx = leftPos + imageWidth / 2F, cy = topPos + 70.5F, turn = DEShaders.time() / 400F;
            float time = DEShaders.wrap(clock / 20D, ReactorRendering.CORE_PERIOD);
            var core = GuiMesh.builder().params(time, coreHeat, unrest);
            ReactorRendering.guiSphere(core, sphere, cx, cy, 50, turn);
            core.submit(g, DEShaders.REACTOR_CORE_GUI, TextureSetup.noTexture());
            var shield = GuiMesh.builder().params(time, shell, 0);
            ReactorRendering.guiSphere(shield, sphere, cx, cy, 50 * ReactorRendering.SHIELD_SCALE, turn);
            shield.submit(g, DEShaders.REACTOR_SHIELD_GUI, TextureSetup.noTexture());
            return;
        }
        int frame = Math.floorMod((int) (clock / 2), 16);
        int u = frame % 4 * 64, v = frame / 4 * 64, x = leftPos + 74, y = topPos + 20;
        PREVIEW.stretch(g, x, y, 100, 100, u, v, 64, 64, ReactorRendering.coreColour(heat));
        int glow = ReactorRendering.coreGlowColour(heat);
        if (ARGB.alpha(glow) > 0) PREVIEW.stretch(g, x, y, 100, 100, u + 256, v, 64, 64, glow);
        int shellFrame = (frame + 5) % 16;
        PREVIEW.stretch(g, x - 3, y - 3, 105, 105, shellFrame % 4 * 64, shellFrame / 4 * 64, 64, 64, ReactorRendering.shieldColour(shell));
    }

    // endregion
}
