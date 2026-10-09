package net.solarspire.draconicnext.common.tools.client;

import net.solarspire.draconicnext.common.armor.client.ArmorHud;
import net.solarspire.draconicnext.common.armor.client.HudSettings;
import net.solarspire.draconicnext.common.client.ui.Button;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Hint;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.Skins;
import net.solarspire.draconicnext.common.client.ui.UiScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * HUD layout: buttons for the info box (scale, fade, hide) and the armor gauges (scale, fade, numbers, rotation, hide),
 * and two purple handles to drag each element's anchor. Both HUD elements are drawn live; every change is saved.
 */
public final class HudConfigScreen extends UiScreen {
    private static final int HANDLE = 19, SCALE_STEP = 10;
    private final Screen parent;
    /** Element being dragged: 0 none, 1 info box, 2 armor gauges; and the grab offset. */
    private int dragging, grabX, grabY;

    public HudConfigScreen(Screen parent) {
        super(Component.translatable("gui.de.configureGuiElements.txt"));
        this.parent = parent;
    }
    private static HudSettings settings() { return HudSettings.get(); }

    @Override protected void init() {
        int x = width / 2, y = height / 2 - 30;
        addRenderableWidget(new Button(x - 35, y + 95, 70, 15, Skins.violet(), Fmt.tr("gui.back")).onPress(() -> minecraft.gui.setScreen(parent)));
        option(x + 2, y - 37, 80, () -> Fmt.tr("button.de.scaleUp.txt"), s -> s.infoScale = Math.min(HudSettings.MAX_SCALE, s.infoScale + SCALE_STEP));
        option(x - 81, y - 37, 80, () -> Fmt.tr("button.de.scaleDown.txt"), s -> s.infoScale = Math.max(HudSettings.MIN_SCALE, s.infoScale - SCALE_STEP));
        option(x - 81, y - 20, 163, () -> Fmt.tr("button.de.fadeMode" + settings().infoFade + ".txt"), s -> s.infoFade = (s.infoFade + 1) % HudSettings.FADE_MODES);
        option(x - 81, y - 3, 163, () -> Fmt.tr("button.de.toggleHidden.txt"), s -> s.infoShown = !s.infoShown);
        option(x + 2, y + 25, 80, () -> Fmt.tr("button.de.scaleUp.txt"), s -> s.armorScale = Math.min(HudSettings.MAX_SCALE, s.armorScale + SCALE_STEP));
        option(x - 81, y + 25, 80, () -> Fmt.tr("button.de.scaleDown.txt"), s -> s.armorScale = Math.max(HudSettings.MIN_SCALE, s.armorScale - SCALE_STEP));
        option(x - 81, y + 42, 163, () -> Fmt.tr("button.de.fadeMode" + settings().armorFade + ".txt"), s -> s.armorFade = (s.armorFade + 1) % HudSettings.FADE_MODES);
        option(x + 2, y + 59, 80, () -> Fmt.tr("button.de.numeric.txt") + " " + Fmt.tr(settings().armorNumbers ? "gui.de.on.txt" : "gui.de.off.txt"), s -> s.armorNumbers = !s.armorNumbers);
        option(x - 81, y + 59, 80, () -> Fmt.tr("button.de.rotate.txt"), s -> s.armorRotated = !s.armorRotated);
        option(x - 81, y + 76, 163, () -> Fmt.tr("button.de.toggleHidden.txt"), s -> s.armorShown = !s.armorShown);
        hints.add(new Hint(0, 0, width, height, () -> handleAt(lastX, lastY) != 0 ? List.of(Component.translatable("info.de.hudDisplayConfigTxt2.txt")) : null).delay(0));
    }
    private void option(int x, int y, int width, Supplier<String> label, Consumer<HudSettings> change) {
        addRenderableWidget(new Button(x, y, width, 15, Skins.violet(), "").label(label).onPress(() -> {
            change.accept(settings());
            HudSettings.save();
        }));
    }

    private int anchorX(boolean info) { return (info ? settings().infoX : settings().armorX) * width / 1000; }
    private int anchorY(boolean info) { return (info ? settings().infoY : settings().armorY) * height / 1000; }
    private int lastX, lastY;
    /** 1 over the info handle, 2 over the armor handle, else 0. */
    private int handleAt(double mouseX, double mouseY) {
        if (Paint.inside(mouseX, mouseY, anchorX(true) - HANDLE, anchorY(true) - HANDLE, HANDLE * 2 + 1, HANDLE * 2 + 1)) return 1;
        if (Paint.inside(mouseX, mouseY, anchorX(false) - HANDLE, anchorY(false) - HANDLE, HANDLE * 2 + 1, HANDLE * 2 + 1)) return 2;
        return 0;
    }

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        lastX = mouseX; lastY = mouseY;
        ArmorHud.render(g);
        int x = width / 2, y = height / 2;
        Paint.centred(g, Fmt.tr("gui.de.configureGuiElements.txt"), x, y - 90, Fmt.TITLE, true);
        Paint.centred(g, Fmt.tr("gui.de.hudDisplaySettings.txt"), x, y - 77, 0xFFFFFF, true);
        Paint.centred(g, Fmt.tr("gui.de.shieldDisplaySettings.txt"), x, y - 15, 0xFFFFFF, true);
        Paint.centred(g, Fmt.tr("gui.de.clickAndDragPurpleBoxes.txt"), x, y + 85, 0xFFFFFF, true);
        Paint.centred(g, settings().infoScale + "%", x + 97, y - 63, 0xFFFFFF, true);
        Paint.centred(g, settings().armorScale + "%", x + 97, y - 1, 0xFFFFFF, true);
    }
    @Override protected void paintFront(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        for (boolean info : new boolean[]{true, false}) {
            int x = anchorX(info), y = anchorY(info), size = HANDLE * 2 + 1;
            Paint.fill(g, x - HANDLE, y - HANDLE, size, size, 0x20FF00FF);
            Paint.edge(g, x - HANDLE, y - HANDLE, size, size, 1, 0xFFFFFFFF);
            Paint.fill(g, x - 4, y, 9, 1, 0xFFFFFFFF);
            Paint.fill(g, x, y - 4, 1, 9, 0xFFFFFFFF);
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int handle = handleAt(event.x(), event.y());
        if (handle != 0) {
            dragging = handle;
            grabX = anchorX(handle == 1) - (int) event.x();
            grabY = anchorY(handle == 1) - (int) event.y();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }
    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging == 0) return super.mouseDragged(event, dx, dy);
        int x = Math.clamp(((int) event.x() + grabX) * 1000 / Math.max(1, width), 0, 1000);
        int y = Math.clamp(((int) event.y() + grabY) * 1000 / Math.max(1, height), 0, 1000);
        if (dragging == 1) { settings().infoX = x; settings().infoY = y; }
        else { settings().armorX = x; settings().armorY = y; }
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != 0) {
            dragging = 0;
            HudSettings.save();
            return true;
        }
        return super.mouseReleased(event);
    }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    @Override public boolean keyPressed(KeyEvent event) {
        if (super.keyPressed(event)) return true;
        if (minecraft.options.keyInventory.matches(event)) { onClose(); return true; }
        return false;
    }
}
