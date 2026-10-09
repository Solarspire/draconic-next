package net.solarspire.draconicnext.common.armor.client;

import net.solarspire.draconicnext.common.armor.ArmorSummary;
import net.solarspire.draconicnext.common.client.ui.Eased;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.Sheet;
import net.solarspire.draconicnext.common.tools.client.HudConfigScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.world.entity.player.Player;
import java.util.List;

/**
 * The two HUD elements: the info box (see {@link HudInfo}) drawn as a dark, purple-edged panel, and the armor gauges
 * from {@code hud.png} (shield, entropy and energy columns with the shield icon, upright or turned on its side, with
 * optional numbers). Each sits at its {@link HudSettings} anchor and scale and fades per its fade mode. Updated from
 * {@link ArmorClient}'s tick, drawn from the HUD mixin and live by {@link HudConfigScreen}.
 */
public final class ArmorHud {
    private ArmorHud() {}
    private static final Sheet ART = Sheet.gui("hud", 128, 128);
    private static final Fader INFO = new Fader(), ARMOR = new Fader();
    private static final Eased SHIELD = new Eased(80), STRAIN = new Eased(80), ENERGY = new Eased(80);
    private static List<String> info = List.of();
    private static boolean wearing;
    private static float points, maxPoints, strain;
    private static long energy, maxEnergy;

    /**
     * Fade timing: fully visible for {@link #HOLD} ticks after the last change, then easing over {@link #FADE} ticks to
     * the mode's resting opacity.
     */
    private static final class Fader {
        static final int HOLD = 50, FADE = 20;
        private int quiet = HOLD + FADE;
        void wake() { quiet = 0; }
        void tick() { if (quiet < HOLD + FADE) quiet++; }
        float opacity(int mode, float partialTick) {
            float rest = HudSettings.restingOpacity(mode);
            float t = Math.clamp((quiet + partialTick - HOLD) / FADE, 0F, 1F);
            float eased = t * t * (3 - 2 * t);
            return 1F + (rest - 1F) * eased;
        }
    }

    // region tick

    static void tick(Player player) {
        INFO.tick();
        ARMOR.tick();
        if (player == null) return;
        Minecraft minecraft = Minecraft.getInstance();
        List<String> next;
        if (minecraft.gui.screen() instanceof HudConfigScreen) {
            next = HudInfo.placeholder();
            INFO.wake();
            ARMOR.wake();
        } else next = minecraft.gui.screen() == null ? HudInfo.lines(player) : List.of();
        if (!next.equals(info)) INFO.wake();
        info = next;

        ArmorSummary summary = ArmorSummary.of(player);
        wearing = summary != null;
        if (!wearing) return;
        float nextStrain = ArmorClient.localStrain();
        if (summary.points != points || summary.maxPoints != maxPoints || nextStrain != strain || summary.energy != energy) ARMOR.wake();
        points = summary.points;
        maxPoints = summary.maxPoints;
        strain = nextStrain;
        energy = summary.energy;
        maxEnergy = summary.maxEnergy;
    }

    // endregion
    // region render

    public static void render(GuiGraphicsExtractor g) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.gameRenderer.gameRenderState().guiRenderState.isHudHidden
                || minecraft.getDebugOverlay().showDebugScreen() || minecraft.gui.screen() instanceof ChatScreen) return;
        HudSettings settings = HudSettings.get();
        float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        int width = g.guiWidth(), height = g.guiHeight();
        if (settings.infoShown && !info.isEmpty()) {
            float opacity = INFO.opacity(settings.infoFade, partialTick);
            if (opacity > 0.01F) infoBox(g, info, settings.infoX * width / 1000, settings.infoY * height / 1000, settings.infoScale / 100F, opacity, width, height);
        }
        if (settings.armorShown && wearing) {
            float opacity = ARMOR.opacity(settings.armorFade, partialTick);
            if (opacity > 0.01F) gauges(g, settings.armorX * width / 1000, settings.armorY * height / 1000, settings.armorScale / 100F,
                    settings.armorRotated, settings.armorNumbers, opacity);
        }
    }

    /** The info panel: anchored up and right of the point, flipped left at the screen edge, kept above the bottom. */
    private static void infoBox(GuiGraphicsExtractor g, List<String> lines, int anchorX, int anchorY, float scale, float opacity, int screenW, int screenH) {
        Font font = Paint.font();
        var pose = g.pose();
        pose.pushMatrix();
        pose.scale(scale, scale);
        int x = (int) (anchorX / scale), y = (int) (anchorY / scale), limitW = (int) (screenW / scale), limitH = (int) (screenH / scale);
        int textW = 0;
        for (String line : lines) textW = Math.max(textW, font.width(line));
        int boxH = lines.size() * 10 - 2;
        int left = x + 12, top = y - 12;
        if (left + textW > limitW) left -= 28 + textW;
        if (top + boxH + 6 > limitH) top = limitH - boxH - 6;
        panel(g, left, top, textW, boxH, opacity);
        int text = Math.min(255, (int) (opacity * 240F) + 16) << 24 | 0xFFFFFF;
        for (int i = 0; i < lines.size(); i++) g.text(font, lines.get(i), left, top + i * 10, text, true);
        pose.popMatrix();
    }
    /** Dark violet panel with a purple gradient edge around a {@code w x h} text area at (x, y). */
    private static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, float opacity) {
        int back = Paint.fade(0xF0100010, opacity), top = Paint.fade(0x505000FF, opacity), bottom = Paint.fade(0x5028007F, opacity);
        Paint.fill(g, x - 3, y - 4, w + 6, 1, back);
        Paint.fill(g, x - 3, y + h + 3, w + 6, 1, back);
        Paint.fill(g, x - 3, y - 3, w + 6, h + 6, back);
        Paint.fill(g, x - 4, y - 3, 1, h + 6, back);
        Paint.fill(g, x + w + 3, y - 3, 1, h + 6, back);
        Paint.gradient(g, x - 3, y - 2, 1, h + 4, top, bottom);
        Paint.gradient(g, x + w + 2, y - 2, 1, h + 4, top, bottom);
        Paint.fill(g, x - 3, y - 3, w + 6, 1, top);
        Paint.fill(g, x - 3, y + h + 2, w + 6, 1, bottom);
    }

    /**
     * Gauge frame (17x104) with three columns filling upward: shield (7px), entropy (2px) and energy (2px), each 100px
     * tall. Turned on its side the frame lies left to right from the anchor with the icon on its left.
     */
    private static void gauges(GuiGraphicsExtractor g, int x, int y, float scale, boolean sideways, boolean numbers, float opacity) {
        int tint = Paint.alpha(0xFFFFFF, opacity);
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(scale, scale);
        if (sideways) {
            ART.stretch(g, -15, 1, 14, 16, 2, 0, 13, 15, tint);
            pose.translate(104, 0);
            pose.rotate((float) (Math.PI / 2));
        } else {
            ART.stretch(g, 1, 105, 15, 17, 2, 0, 13, 15, tint);
        }
        int shield = level(SHIELD, maxPoints <= 0 ? 0 : points / maxPoints);
        int load = level(STRAIN, strain);
        int charge = level(ENERGY, maxEnergy <= 0 ? 0 : (float) ((double) energy / maxEnergy));
        ART.draw(g, 0, 0, 0, 15, 17, 104, tint);
        ART.draw(g, 2, 102 - shield, 17, 100 - shield, 7, shield, tint);
        ART.draw(g, 10, 102 - load, 25, 100 - load, 2, load, tint);
        ART.draw(g, 13, 102 - charge, 28, 100 - charge, 2, charge, tint);
        if (numbers) {
            if (sideways) pose.rotate((float) (-Math.PI / 2));
            readout(g, sideways, Math.min(255, (int) (opacity * 240F) + 16) << 24);
        }
        pose.popMatrix();
    }
    private static int level(Eased eased, float fraction) { return Math.round(eased.follow(Math.clamp(fraction, 0F, 1F)) * 100); }
    /** Shield points, energy and entropy beside the gauges (upright) or above and below them (sideways). */
    private static void readout(GuiGraphicsExtractor g, boolean sideways, int alpha) {
        Font font = Paint.font();
        String shield = (int) points + "/" + (int) maxPoints, power = "FE: " + Fmt.compact(energy), load = "EN: " + Math.round(strain * 100) + "%";
        if (!sideways) {
            g.text(font, shield, 18, 74, alpha | 0xFFFFFF, true);
            g.text(font, power, 18, 84, alpha | 0xFFFFFF, true);
            g.text(font, load, 18, 94, alpha | 0xFFFFFF, true);
        } else {
            g.text(font, shield, -52 - font.width(shield) / 2, 2, alpha | 0x0000FF, false);
            g.text(font, load, -font.width(load), 18, alpha | 0xFFFFFF, true);
            g.text(font, power, -102, 18, alpha | 0xFFFFFF, true);
        }
    }

    // endregion
}
