package net.solarspire.draconicnext.common.machines.client;

import net.solarspire.draconicnext.api.machines.MachineRules.CelestialAction;
import net.solarspire.draconicnext.common.client.ui.Button;
import net.solarspire.draconicnext.common.client.ui.Chrome;
import net.solarspire.draconicnext.common.client.ui.Eased;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Hint;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.Sheet;
import net.solarspire.draconicnext.common.client.ui.Skins;
import net.solarspire.draconicnext.common.client.ui.UiMenuScreen;
import net.solarspire.draconicnext.common.machines.CelestialManipulatorBlockEntity;
import net.solarspire.draconicnext.common.machines.CelestialMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Celestial manipulator: a translucent control area with Weather and Time tabs over the weather actions or the
 * "skip to" times, the energy gauge and inventory below, and a redstone panel that slides out of the right edge with
 * the ten trigger modes. Sparkles drift off the title and off hovered controls.
 */
public final class CelestialScreen extends UiMenuScreen<CelestialMenu> {
    private static final Sheet ICONS = Sheet.gui("widgets");
    private static final Identifier SPARKS = net.solarspire.draconicnext.common.DraconicNext.id("textures/particle/particles.png");
    private static final int AREA_Y = 97, MODES = 10;
    /** Which tab is showing; kept while the game runs. */
    private static boolean weatherTab = true;
    private final List<Button> weather = new ArrayList<>(), time = new ArrayList<>(), sparkling = new ArrayList<>();
    private final Button[] modes = new Button[MODES];
    private final List<Spark> sparks = new ArrayList<>();
    private final RandomSource random = RandomSource.create();
    private final Eased gauge = Eased.bar();
    private Button weatherButton, timeButton;
    private boolean panelOpen;
    private float panel, lastPanel;
    private double pointerX, pointerY;

    public CelestialScreen(CelestialMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, 180, 200); }

    @Override protected void init() {
        super.init();
        weather.clear(); time.clear(); sparkling.clear();
        int x = leftPos, y = topPos, w = imageWidth;
        // The tabs sit under the translucent control area, so paintBack draws them.
        weatherButton = addWidget(tab(x + 5, "gui.de.celMod.weather", true));
        timeButton = addWidget(tab(x + w - 55, "gui.de.celMod.time", false));
        List<CelestialAction> rain = List.of(CelestialAction.STOP_RAIN, CelestialAction.START_RAIN, CelestialAction.START_STORM);
        for (int i = 0; i < rain.size(); i++) weather.add(action(x + 4, y + 26 + i * 22, w - 8, rain.get(i).ordinal(), langKey(rain.get(i))));
        CelestialAction[] skips = {CelestialAction.SUN_RISE, CelestialAction.MID_DAY, CelestialAction.SUN_SET, CelestialAction.MOON_RISE, CelestialAction.MIDNIGHT, CelestialAction.MOON_SET};
        int column = w / 3 - 4;
        for (int i = 0; i < skips.length; i++) {
            int cell = i % 3;
            int cellX = x + 4 + cell * (w / 3) - cell * 2;
            time.add(action(cellX, y + 32 + i / 3 * 20, column, skips[i].ordinal(), langKey(skips[i])));
        }
        time.add(action(x + 4, y + 72, w / 2 - 5, CelestialAction.SKIP_24.ordinal(), "gui.de.celMod.skip24"));
        time.add(action(x + 1 + w / 2, y + 72, w / 2 - 5, CelestialManipulatorBlockEntity.STOP, "gui.de.celMod.stop"));

        Button toggle = addRenderableWidget(new Button(x + w, y + AREA_Y, 18, 18, Skins.solid(0, 0, 0), "")
                .onPress(() -> panelOpen = !panelOpen).tooltip(Component.translatable("generic.configureRedstone.txt")).tooltipDelay(2));
        sparkling.add(toggle);
        for (int mode = 0; mode < MODES; mode++) modes[mode] = addRenderableWidget(modeButton(mode));
        hints.add(new Hint(x + 9, y + 102, w - 18, Chrome.GAUGE_WIDTH, () -> Chrome.gaugeText(menu.energy(), menu.capacity())).delay(0));
        refresh();
    }
    /** "SUN_RISE" -> "gui.de.celMod.sunRise". */
    private static String langKey(CelestialAction action) {
        String[] words = action.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder key = new StringBuilder("gui.de.celMod.").append(words[0]);
        for (int i = 1; i < words.length; i++) key.append(Character.toUpperCase(words[i].charAt(0))).append(words[i].substring(1));
        return key.toString();
    }
    private Button action(int x, int y, int width, int id, String key) {
        Button button = addRenderableWidget(Button.solid(x, y, width, 14, Fmt.tr(key)).onPress(() -> sendButton(id)));
        sparkling.add(button);
        return button;
    }
    /** Translucent tab; the open tab is shown as the disabled one. */
    private Button tab(int x, String key, boolean weatherSide) {
        Skins.Solid skin = new Skins.Solid(0x90000000, 0x9000FFFF, 0x9000FF00) {
            @Override public int edge(Button button, boolean hovered) { return button.disabled || hovered ? 0x9000FF00 : 0x9000FFFF; }
        };
        Button[] self = new Button[1];
        self[0] = new Button(x, topPos + 1, 50, 12, skin, Fmt.tr(key))
                .textColour(() -> self[0].disabled ? 0x90600000 : self[0].isHovered() ? 0x9080FFFF : 0x9060FF60)
                .onPress(() -> { weatherTab = weatherSide; refresh(); });
        sparkling.add(self[0]);
        return self[0];
    }
    private Button modeButton(int mode) {
        int cellX = leftPos + imageWidth + 3 + mode % 3 * 21, cellY = topPos + 115 + mode / 3 * 21;
        Skins.Solid frame = new Skins.Solid(0, 0xFF505050, 0xFF707070) {
            @Override public void frame(GuiGraphicsExtractor g, Button button, boolean hovered) {
                ICONS.draw(g, button.getX() + 1, button.getY() + 1, 36, 40 + mode * 18, 18, 18);
                super.frame(g, button, hovered);
            }
            @Override public int edge(Button button, boolean hovered) { return button.disabled ? 0xFFF00000 : super.edge(button, hovered); }
        };
        return new Button(cellX - 1, cellY - 1, 20, 20, frame, "")
                .tooltip(Component.translatable("gui.de.celMod.rs." + mode))
                .onPress(() -> sendButton(CelestialManipulatorBlockEntity.SET_MODE + mode));
    }

    // region tick

    private int panelWidth(float open) { return 18 + (int) (open * 48); }
    /** The redstone mode panel at its current size. */
    @Override public List<int[]> extraAreas() {
        return List.of(new int[]{leftPos + imageWidth, topPos + AREA_Y, panelWidth(panel), panelHeight(panel)});
    }
    private int panelHeight(float open) { return 18 + (int) (open * 84); }

    @Override protected void refresh() {
        for (Button button : weather) button.visible = weatherTab;
        for (Button button : time) button.visible = !weatherTab;
        weatherButton.disabled = weatherTab;
        timeButton.disabled = !weatherTab;
        lastPanel = panel;
        panel = Math.clamp(panel + (panelOpen ? 0.2F : -0.2F), 0F, 1F);
        int right = leftPos + imageWidth + panelWidth(panel), bottom = topPos + AREA_Y + panelHeight(panel);
        for (int mode = 0; mode < MODES; mode++) {
            Button button = modes[mode];
            button.visible = button.getX() + 19 < right && button.getY() + 19 < bottom;
            button.disabled = menu.rsMode() == mode;
        }
        if (ticks > 0) emitSparks();
    }
    private void emitSparks() {
        for (Button button : sparkling) {
            boolean lit = button.visible && (button.isMouseOver(pointerX, pointerY) || (button == weatherButton || button == timeButton) && button.disabled);
            if (lit) sparks.add(Spark.small(random, button.getX() + 4 + random.nextInt(Math.max(1, button.getWidth() - 8)), button.getY() + button.getHeight() / 2F));
        }
        sparks.add(Spark.title(random, leftPos + imageWidth / 2F, topPos + 6));
        sparks.removeIf(spark -> !spark.step(random));
    }

    // endregion
    // region paint

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        pointerX = mouseX; pointerY = mouseY;
        int x = leftPos, y = topPos, w = imageWidth;
        Chrome.panel(g, x, y + AREA_Y, w, imageHeight - AREA_Y);
        Chrome.inventoryCentred(g, x + w / 2, y + 119);
        weatherButton.extractRenderState(g, mouseX, mouseY, partialTick);
        timeButton.extractRenderState(g, mouseX, mouseY, partialTick);
        Chrome.gauge(g, x + 9, y + 102, w - 18, true, gauge.follow(Chrome.fraction(menu.energy(), menu.capacity())));
        Paint.box(g, x + 2, y - 1, w - 4, imageHeight - 102, 0x40000000, 0x90000000);
        if (!weatherTab) Paint.centred(g, Fmt.tr("gui.de.celMod.skipTo"), x + w / 2, y + 22, 0xFFFFFF, true);
        float open = lastPanel + (panel - lastPanel) * partialTick;
        Paint.box(g, x + w, y + AREA_Y, panelWidth(open), panelHeight(open), 0xFF000000, 0xFF505050);
        g.item(new ItemStack(Items.REDSTONE), x + w + 1, y + AREA_Y + 1);
    }
    @Override protected void paintFront(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        Paint.centred(g, title, leftPos + imageWidth / 2, topPos - 10, Fmt.TITLE, true);
        for (Spark spark : sparks) spark.paint(g, partialTick);
    }

    // endregion

    /** A star from the particle sheet drifting and shrinking away. */
    private static final class Spark {
        private float x, y, lastX, lastY, vx, vy, size;
        private final float startSize;
        private final int life, colour;
        private int age, frame;

        private Spark(float x, float y, float vx, float vy, float size, int life, int colour) {
            this.x = lastX = x; this.y = lastY = y; this.vx = vx; this.vy = vy;
            this.size = startSize = size; this.life = life; this.colour = colour;
        }
        /** Bright cyan stars that burst off the title. */
        static Spark title(RandomSource random, float x, float y) {
            return new Spark(x, y, (random.nextFloat() - 0.5F) * 5F, (random.nextFloat() - 0.5F) * 1.25F, 4F, 10 + random.nextInt(10), 0xFF00FFFF);
        }
        /** Tiny white motes over a lit control. */
        static Spark small(RandomSource random, float x, float y) {
            return new Spark(x, y, (random.nextFloat() - 0.5F) * 0.5F, (random.nextFloat() - 0.5F) * 0.5F, 0.8F, 10 + random.nextInt(10), 0xFFFFFFFF);
        }
        /** One tick; false once spent. */
        boolean step(RandomSource random) {
            lastX = x; lastY = y;
            if (++age >= life) return false;
            x += vx; y += vy;
            vx *= 0.98F; vy *= 0.98F;
            frame = random.nextInt(5);
            int left = life - age;
            size = left < 10 ? startSize * left / 10F : startSize;
            return true;
        }
        void paint(GuiGraphicsExtractor g, float partialTick) {
            if (age == 0) return;
            float drawX = lastX + (x - lastX) * partialTick, drawY = lastY + (y - lastY) * partialTick;
            var pose = g.pose();
            pose.pushMatrix();
            pose.translate(drawX - size, drawY - size);
            pose.scale(size * 2 / 32F, size * 2 / 32F);
            g.blit(RenderPipelines.GUI_TEXTURED, SPARKS, 0, 0, frame * 32, 32, 32, 32, 256, 256, colour);
            pose.popMatrix();
        }
    }
}
