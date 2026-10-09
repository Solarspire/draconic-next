package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.common.guardian.GuardianTitlePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;
import java.util.Locale;

/**
 * The Devourer hand-off title, drawn character by character so each character takes
 * its own colour off a drifting crimson to violet gradient (the boss bar's palette) and the line can be letter spaced. A
 * small wide-tracked line sits above the big line; lines too wide for the screen are scaled down to fit.
 */
public final class GuardianTitle {
    private static final int[] GRADIENT = {0x8E0B24, 0xFF5A2A, 0xFFA8E8, 0xFF5CF5, 0x7A1FD6};
    private static final float TITLE_TRACKING = 3F;
    private static final float SUBTITLE_TRACKING = 2F;
    private static final float TITLE_SCALE = 3.2F;
    private static final float SUBTITLE_SCALE = 1.4F;
    private static final int LINE_GAP = 46;
    private static final float MAX_WIDTH_FRACTION = 0.92F;

    private static @Nullable String title;
    private static @Nullable String subtitle;
    private static int fadeIn = 10, hold = 90, fadeOut = 30;
    private static int ticks, prevTicks;

    private GuardianTitle() {}

    /** Client thread. */
    static void show(GuardianTitlePayload payload) {
        title = payload.titleKey().isEmpty() ? null : I18n.get(payload.titleKey(), payload.arg());
        subtitle = payload.subtitleKey().isEmpty() ? null : I18n.get(payload.subtitleKey(), payload.arg());
        fadeIn = payload.fadeIn();
        hold = payload.hold();
        fadeOut = payload.fadeOut();
        ticks = prevTicks = fadeIn + hold + fadeOut;
    }

    static void clear() {
        title = subtitle = null;
        ticks = prevTicks = 0;
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clear();
            return;
        }
        if (mc.isPaused()) return;
        prevTicks = ticks;
        if (ticks > 0 && --ticks == 0) title = subtitle = null;
    }

    /** Draws the title; called after the boss bars every frame while the HUD is visible. */
    public static void extract(GuiGraphicsExtractor graphics) {
        String line = title;
        if (ticks <= 0 || line == null) return;
        Minecraft mc = Minecraft.getInstance();
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float remaining = prevTicks + (ticks - prevTicks) * partial;
        float alpha = alphaFor(remaining);
        if (alpha <= 0.01F) return;
        int centreX = graphics.guiWidth() / 2;
        int centreY = graphics.guiHeight() / 2;
        // Phase makes the gradient drift along the text rather than sitting still.
        float phase = (fadeIn + hold + fadeOut - remaining) * 0.012F;
        int maxWidth = (int) (graphics.guiWidth() * MAX_WIDTH_FRACTION);
        String sub = subtitle;
        if (sub != null) {
            // Rises slightly into place as it fades in, so the two lines do not appear as one block.
            float rise = (1F - fadeInProgress(remaining)) * 6F;
            drawTracked(graphics, mc.font, sub, centreX, centreY - LINE_GAP + (int) rise, SUBTITLE_SCALE, SUBTITLE_TRACKING, alpha, phase, maxWidth);
        }
        drawTracked(graphics, mc.font, line, centreX, centreY, TITLE_SCALE, TITLE_TRACKING, alpha, phase, maxWidth);
    }

    /** Vanilla's title opacity curve: ramp in, hold solid, ramp out. */
    private static float alphaFor(float remaining) {
        float elapsed = (fadeIn + hold + fadeOut) - remaining;
        if (elapsed < fadeIn) return fadeIn <= 0 ? 1F : Mth.clamp(elapsed / fadeIn, 0F, 1F);
        if (remaining < fadeOut) return fadeOut <= 0 ? 1F : Mth.clamp(remaining / fadeOut, 0F, 1F);
        return 1F;
    }

    private static float fadeInProgress(float remaining) {
        float elapsed = (fadeIn + hold + fadeOut) - remaining;
        return fadeIn <= 0 ? 1F : Mth.clamp(elapsed / fadeIn, 0F, 1F);
    }

    private static void drawTracked(GuiGraphicsExtractor graphics, Font font, String text, int centreX, int centreY, float scale, float tracking, float alpha,
            float phase, int maxWidth) {
        String upper = text.toUpperCase(Locale.ROOT);
        float width = 0F;
        for (int i = 0; i < upper.length(); i++) width += font.width(String.valueOf(upper.charAt(i))) + tracking;
        if (width > 0F) width -= tracking;
        // Long taunts are shrunk until they fit rather than running off the screen.
        if (width * scale > maxWidth) scale = maxWidth / width;
        int packedAlpha = Mth.clamp((int) (alpha * 255F), 0, 255);
        if (packedAlpha < 8) return;
        graphics.pose().pushMatrix();
        graphics.pose().translate(centreX, centreY);
        graphics.pose().scale(scale, scale);
        float x = -width / 2F;
        for (int i = 0; i < upper.length(); i++) {
            char c = upper.charAt(i);
            String s = String.valueOf(c);
            if (c != ' ') {
                float t = upper.length() <= 1 ? 0F : i / (float) (upper.length() - 1);
                graphics.pose().pushMatrix();
                graphics.pose().translate(x, -font.lineHeight / 2F);
                graphics.text(font, s, 0, 0, packedAlpha << 24 | sample(t + phase), true);
                graphics.pose().popMatrix();
            }
            x += font.width(s) + tracking;
        }
        graphics.pose().popMatrix();
    }

    /** Samples {@link #GRADIENT}, wrapping so the drifting phase never falls off either end. */
    private static int sample(float t) {
        t = t - (float) Math.floor(t);
        float scaled = t * GRADIENT.length;
        int index = (int) scaled;
        float frac = scaled - index;
        int a = GRADIENT[index % GRADIENT.length], b = GRADIENT[(index + 1) % GRADIENT.length];
        int r = (int) (((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * frac);
        int g = (int) (((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * frac);
        int bl = (int) ((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * frac);
        return r << 16 | g << 8 | bl;
    }
}
