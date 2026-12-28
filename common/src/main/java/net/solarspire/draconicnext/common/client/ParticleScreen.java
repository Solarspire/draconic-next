package net.solarspire.draconicnext.common.client;

import net.solarspire.draconicnext.api.machine.ParticleSettings;
import net.solarspire.draconicnext.api.machine.ParticleSettings.Attribute;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ui.Button;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.Sheet;
import net.solarspire.draconicnext.common.client.ui.UiMenuScreen;
import net.solarspire.draconicnext.common.menu.ParticleMenu;
import net.solarspire.draconicnext.common.particle.ParticleSettingsPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Particle generator settings: four pages (colour, motion, spawn area and size, timing and type) of range sliders.
 * The left button sets a slider's base value, the right button the end of its random range; shift drags finely.
 * Releasing a slider or pressing a button sends the whole validated setting set.
 */
public final class ParticleScreen extends UiMenuScreen<ParticleMenu> {
    private static final Sheet ART = Sheet.gui("particle_generator");
    private static final String KEY = "gui.particleGenerator.";
    private static final int PAGES = 4, TYPES = 5;
    /** Open page, kept while the game runs. */
    private static int page = 1;
    private ParticleSettings draft;
    private RangeSlider held;

    public ParticleScreen(ParticleMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, 210, 145); }

    @Override protected void init() {
        super.init();
        held = null;
        if (draft == null && menu.ready()) draft = menu.settings();
        int x = leftPos, y = topPos;
        if (page > 1) addRenderableWidget(Button.vanilla(x + 5, y + imageHeight - 25, 20, 20, "<").onPress(() -> turn(-1)));
        if (page < PAGES) addRenderableWidget(Button.vanilla(x + imageWidth - 25, y + imageHeight - 25, 20, 20, ">").onPress(() -> turn(1)));
        if (draft == null) return;
        int[] rows = {y + 20, y + 45, y + 70, y + 95};
        switch (page) {
            case 2 -> {
                slider(rows[0], "motionX", Attribute.MOTION_X, 3);
                slider(rows[1], "motionY", Attribute.MOTION_Y, 3);
                slider(rows[2], "motionZ", Attribute.MOTION_Z, 3);
                slider(rows[3], "gravity", Attribute.GRAVITY, 3);
            }
            case 3 -> {
                slider(rows[0], "spawnX", Attribute.SPAWN_X, 2);
                slider(rows[1], "spawnY", Attribute.SPAWN_Y, 2);
                slider(rows[2], "spawnZ", Attribute.SPAWN_Z, 2);
                slider(rows[3], "scale", Attribute.SCALE, 2);
            }
            case 4 -> {
                addRenderableWidget(new RangeSlider(x + 5, rows[0], Fmt.tr(KEY + "delay"), null, 1, 200, 0, false, draft.delay(), 0));
                slider(rows[1], "life", Attribute.LIFE, 0);
                slider(rows[2], "fade", Attribute.FADE, 0);
                addRenderableWidget(Button.vanilla(x + 5, rows[3], 98, 20, "").label(() -> Fmt.tr(KEY + "type") + ": " + Fmt.tr(KEY + "type" + draft.type()))
                        .onPress(() -> send(new ParticleSettings(draft.ranges(), draft.delay(), (draft.type() + 1) % TYPES, draft.collision()))));
                addRenderableWidget(Button.vanilla(x + 107, rows[3], 98, 20, "").label(() -> Fmt.tr(KEY + "collision") + ": " + Fmt.tr(draft.collision() ? "options.on" : "options.off"))
                        .onPress(() -> send(new ParticleSettings(draft.ranges(), draft.delay(), draft.type(), !draft.collision()))));
            }
            default -> {
                slider(rows[0], "red", Attribute.RED, 0);
                slider(rows[1], "green", Attribute.GREEN, 0);
                slider(rows[2], "blue", Attribute.BLUE, 0);
                slider(rows[3], "alpha", Attribute.ALPHA, 0);
            }
        }
    }
    private void slider(int y, String key, Attribute attribute, int decimals) {
        var range = draft.ranges().get(attribute.ordinal());
        double min = attribute == Attribute.SCALE ? 0.01 : attribute.min;
        addRenderableWidget(new RangeSlider(leftPos + 5, y, Fmt.tr(KEY + key), attribute, min, attribute.max, decimals, true, range.base(), range.random()));
    }
    private void turn(int pages) {
        page = Math.clamp(page + pages, 1, PAGES);
        rebuildWidgets();
    }
    /** Sends a copy of the settings; values the server would refuse never leave the client. */
    private void send(ParticleSettings settings) {
        draft = settings;
        DraconicNext.platform().sendToServer(new ParticleSettingsPayload(menu.position(), settings));
    }
    private void commit(RangeSlider slider) {
        try {
            if (slider.attribute == null) {
                send(new ParticleSettings(draft.ranges(), (int) Math.clamp(Math.round(slider.base), 1, 200), draft.type(), draft.collision()));
                return;
            }
            Attribute attribute = slider.attribute;
            double base = Math.clamp(slider.base, attribute.min, attribute.max);
            double spread = Math.clamp(slider.end - base, 0, attribute.max - base);
            if (attribute.integer) { base = Math.rint(base); spread = Math.floor(spread); }
            List<ParticleSettings.Range> ranges = new ArrayList<>(draft.ranges());
            ranges.set(attribute.ordinal(), new ParticleSettings.Range(base, spread));
            send(new ParticleSettings(ranges, draft.delay(), draft.type(), draft.collision()));
        } catch (IllegalArgumentException refused) {
            // Out of range after rounding: keep the previous settings, as the server would.
        }
    }

    @Override protected void refresh() {
        if (draft == null && menu.ready()) rebuildWidgets();
    }

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        ART.draw(g, leftPos, topPos, 0, 0, imageWidth, imageHeight);
        Paint.centred(g, Fmt.tr(KEY + "name"), width / 2, topPos + 6, Fmt.TITLE, true);
        Paint.centred(g, page + "/" + PAGES, width / 2, topPos + imageHeight - 19, 0xFFFFFF, true);
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (held != null) { held.drag(event.x(), dx); return true; }
        return super.mouseDragged(event, dx, dy);
    }
    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (held == null) return super.mouseReleased(event);
        RangeSlider slider = held;
        held = null;
        commit(slider);
        return true;
    }

    /**
     * A 200x20 slider over the disabled button sprite with one knob for the base value and, for ranges, one for the end
     * of the random range. Label: {@code "Name: base - end"}.
     */
    private final class RangeSlider extends AbstractWidget {
        private static final Identifier TRACK = Identifier.withDefaultNamespace("widget/button_disabled");
        private static final Identifier KNOB = Identifier.withDefaultNamespace("widget/button");
        private static final int KNOB_W = 8;
        final Attribute attribute;
        private final String name;
        private final double min, max;
        private final int decimals;
        private final boolean range;
        double base, end;
        /** Which knob the drag moves: 0 base, 1 end. */
        private int grabbed;

        RangeSlider(int x, int y, String name, Attribute attribute, double min, double max, int decimals, boolean range, double base, double spread) {
            super(x, y, 200, 20, Component.literal(name));
            this.name = name; this.attribute = attribute; this.min = min; this.max = max; this.decimals = decimals; this.range = range;
            this.base = Math.clamp(base, min, max);
            this.end = Math.clamp(base + spread, this.base, max);
        }
        private double valueAt(double mouseX) { return min + Math.clamp((mouseX - getX() - KNOB_W / 2D) / (width - KNOB_W), 0, 1) * (max - min); }
        private int knobX(double value) { return getX() + (int) ((value - min) / (max - min) * (width - KNOB_W)); }
        private String show(double value) {
            return decimals == 0 ? Long.toString(Math.round(value)) : BigDecimal.valueOf(value).setScale(decimals, RoundingMode.DOWN).toPlainString();
        }
        private String text() { return range ? name + ": " + show(base) + " - " + show(end) : name + ": " + show(base); }
        private void set(double value) {
            if (grabbed == 1) end = Math.clamp(value, base, max);
            else {
                base = Math.clamp(value, min, max);
                if (range && end < base) end = base;
            }
        }

        @Override protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY();
        float partialTick = g.partialTicks();
            g.blitSprite(GuiPipeline.TEXTURED, TRACK, getX(), getY(), width, height);
            if (range) g.blitSprite(GuiPipeline.TEXTURED, KNOB, knobX(end), getY(), KNOB_W, height);
            g.blitSprite(GuiPipeline.TEXTURED, KNOB, knobX(base), getY(), KNOB_W, height);
            Paint.centred(g, Paint.fit(text(), width - 6, "..."), getX() + width / 2, getY() + (height - 8) / 2, isHovered ? Button.TEXT_HOVER : Button.TEXT, true);
        }
        @Override protected boolean isValidClickButton(MouseButtonInfo info) { return info.button() == InputConstants.MOUSE_BUTTON_LEFT || range && info.button() == InputConstants.MOUSE_BUTTON_RIGHT; }
        @Override public void onClick(MouseButtonEvent event, boolean doubleClick) {
            grabbed = event.button() == InputConstants.MOUSE_BUTTON_RIGHT ? 1 : 0;
            set(valueAt(event.x()));
            held = this;
        }
        /** Shift moves a tenth as fast as the pointer. */
        void drag(double mouseX, double dx) {
            if (range && minecraft.hasShiftDown()) set((grabbed == 1 ? end : base) + dx / (width - KNOB_W) * (max - min) / 10);
            else set(valueAt(mouseX));
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
        @Override public Component getMessage() { return Component.literal(text()); }
    }
}
