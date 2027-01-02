package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.client.shader.GuiMesh;
import net.solarspire.draconicnext.common.client.shader.ShaderSettings;
import net.solarspire.draconicnext.common.guardian.GuardianBarPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import org.jspecify.annotations.Nullable;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The guardian's boss bar (docs/next/guardian.md section 1.10), in the shape of the original Draconic Evolution
 * guardian bar: the name centred above two sheared (parallelogram) lanes, a thin 4 px shield lane over an 11 px health
 * lane, each in a violet frame over a dark track. The shield lane runs the {@code guardian_shield} shader in bar mode
 * ({@link DEShaders#GUARDIAN_SHIELD_GUI}: pulses rippling outward from the middle of the lane, violet, cyan while
 * immune; a flat gradient without shaders) and carries a small tick at the crystal ward floor. The health lane is a
 * crimson-to-ember gradient with the readout centred inside it. Displayed values ease toward the real ones and a pale
 * damage trail lingers before draining. The spinning guardian crystal ({@link GuardianCrystalIcon}) sits left of the
 * lanes with the number of living crystals beneath it.
 * <p>
 * Glitch mode (Devourer hand-off) tears the lanes into displaced rows in hash-driven bursts and corrupts the name.
 * <p>
 * Driven by {@code GuardianBossBarMixin}: {@link #extractBar} replaces vanilla's bar when it returns true,
 * {@link #extractName} replaces the following name line and {@link #extractOverlay} draws the hand-off title after the
 * bars. The server keeps the vanilla bar's name, colour and progress meaningful, so it is a sane fallback.
 */
public final class GuardianBossBar {
    private static final int WIDTH = 208;
    private static final int SHIELD_HEIGHT = 4;
    private static final int HEALTH_HEIGHT = 11;
    private static final int GAP = 1;
    /** Horizontal offset of a lane's top edge relative to its bottom edge: the shear. */
    private static final float SKEW = 3F;
    private static final int SHIELD_ROW = 1;
    private static final int HEALTH_ROW = SHIELD_ROW + SHIELD_HEIGHT + GAP;
    private static final int NAME_ROW = -11;
    private static final int ICON_OFFSET = 15;
    private static final int EDGE = 0xFF6E1AA6;
    private static final int TRACK = 0xFF150A1E;
    private static final int HEALTH_LOW = 0xFF8E0B24;
    private static final int HEALTH_HIGH = 0xFFFF5A2A;
    private static final int SHIELD_LOW = 0xFF7A1FD6;
    private static final int SHIELD_HIGH = 0xFFFF9BFF;
    private static final int IMMUNE_LOW = 0xFF00A8C8;
    private static final int IMMUNE_HIGH = 0xFFDFFFFF;
    /** Base colours of the shield lane shader: violet, cyan while immune. */
    private static final int SHIELD_SHADER = 0xFF8C26FF;
    private static final int IMMUNE_SHADER = 0xFF00FFFF;
    private static final int TRAIL = 0xB4FFE8F4;
    /** The ward floor: a dark notch cut through the shield lane. */
    private static final int WARD_TICK = 0xF0150A1E;
    private static final int NAME_COLOUR = 0xFFE9D7FF;
    private static final int READOUT_COLOUR = 0xFFFFFFFF;
    private static final int GLITCH_HOT = 0xFFFF2BC8;
    private static final int GLITCH_COLD = 0xFF6A18C4;
    private static final char[] GLITCH_CHARS = {'#', '%', '&', '@', '?', '!', '*', '█', '▒', '░'};
    /** Seconds over which displayed values close about 63 % of the gap. */
    private static final double EASE_SECONDS = 0.15D;
    /** The damage trail holds this long before draining. */
    private static final double TRAIL_HOLD_SECONDS = 0.4D;
    private static final double TRAIL_DRAIN_SECONDS = 0.25D;
    /** Shader clock period: {@code guardian_shield} repeats after 300 seconds. */
    static final double SHIELD_PERIOD = 300;

    private static final Map<UUID, Animated> BARS = new ConcurrentHashMap<>();
    /** True while the bar the overlay is currently drawing is ours, so its vanilla name line is replaced too. */
    private static @Nullable Animated drawing;

    private GuardianBossBar() {}

    /** Per-bar display state, eased on the render thread. */
    private static final class Animated {
        GuardianBarPayload info;
        float shield, health, shieldTrail, healthTrail;
        long shieldDropAt, healthDropAt, lastFrame;
        boolean fresh = true;

        Animated(GuardianBarPayload info) { this.info = info; }

        float shieldTarget() { return info.immune() ? 1F : Math.clamp(info.shield(), 0F, 1F); }

        float healthTarget() { return info.maxHealth() <= 0 ? 0F : Math.clamp(info.health() / info.maxHealth(), 0F, 1F); }

        void step(long now) {
            float shieldTarget = shieldTarget(), healthTarget = healthTarget();
            if (fresh) {
                shield = shieldTrail = shieldTarget;
                health = healthTrail = healthTarget;
                lastFrame = now;
                fresh = false;
                return;
            }
            double dt = Math.min(0.25D, (now - lastFrame) / 1.0E9D);
            lastFrame = now;
            float ease = (float) (1D - Math.exp(-dt / EASE_SECONDS));
            float drain = (float) (1D - Math.exp(-dt / TRAIL_DRAIN_SECONDS));
            if (shieldTarget < shield - 0.002F) shieldDropAt = now;
            if (healthTarget < health - 0.002F) healthDropAt = now;
            shield += (shieldTarget - shield) * ease;
            health += (healthTarget - health) * ease;
            shieldTrail = trail(shieldTrail, shield, shieldDropAt, now, drain);
            healthTrail = trail(healthTrail, health, healthDropAt, now, drain);
        }

        private static float trail(float trail, float value, long dropAt, long now, float drain) {
            if (trail <= value) return value;
            if ((now - dropAt) / 1.0E9D < TRAIL_HOLD_SECONDS) return trail;
            return trail + (value - trail) * drain;
        }
    }

    static void update(GuardianBarPayload payload) {
        if (!payload.active()) {
            BARS.remove(payload.barId());
            return;
        }
        BARS.compute(payload.barId(), (id, existing) -> {
            if (existing == null) return new Animated(payload);
            existing.info = payload;
            return existing;
        });
    }

    static void clear() { BARS.clear(); }

    /** Draws the Devourer hand-off title after the boss bars (the title shares this overlay's HUD layer). */
    public static void extractOverlay(GuiGraphicsExtractor graphics) { GuardianTitle.extract(graphics); }

    /** Draws the custom bar for {@code event} if it is a guardian bar; returns true when vanilla's bar must be skipped. */
    public static boolean extractBar(GuiGraphicsExtractor graphics, int vanillaX, int y, BossEvent event) {
        Animated bar = BARS.get(event.getId());
        drawing = bar;
        if (bar == null) return false;
        int x = left(graphics);
        if (bar.info.glitch()) {
            extractGlitched(graphics, x, y);
            return true;
        }
        bar.step(System.nanoTime());
        GuardianBarPayload info = bar.info;
        float time = GuardianClient.clientTicks() + DEShaders.partialTick();
        boolean shader = ShaderSettings.useScreenShaders();
        int shieldY = y + SHIELD_ROW, healthY = y + HEALTH_ROW;

        GuiMesh.Builder mesh = GuiMesh.builder();
        frames(mesh, x, y);
        if (bar.healthTrail > bar.health) lane(mesh, x, healthY, HEALTH_HEIGHT, bar.healthTrail, TRAIL, TRAIL);
        if (bar.health > 0) {
            int high = HEALTH_HIGH;
            // Exposed: the health lane flashes white-hot.
            if (info.exposed()) high = mix(HEALTH_HIGH, 0xFFFFFFFF, 0.5F + 0.5F * Mth.sin(time * 0.6F));
            lane(mesh, x, healthY, HEALTH_HEIGHT, bar.health, HEALTH_LOW, mix(HEALTH_LOW, high, bar.health));
        }
        if (bar.shieldTrail > bar.shield && !info.immune()) lane(mesh, x, shieldY, SHIELD_HEIGHT, bar.shieldTrail, TRAIL, TRAIL);
        if (bar.shield > 0 && !shader) {
            float pulse = info.immune() ? 0.5F + 0.5F * Mth.sin(time * 0.35F) : 0F;
            int low = info.immune() ? mix(IMMUNE_LOW, IMMUNE_HIGH, pulse * 0.4F) : SHIELD_LOW;
            int high = info.immune() ? IMMUNE_HIGH : SHIELD_HIGH;
            lane(mesh, x, shieldY, SHIELD_HEIGHT, bar.shield, low, mix(low, high, bar.shield));
        }
        mesh.submit(graphics, DEShaders.GUI_COLOR, TextureSetup.noTexture());
        // The shield lane keeps the guardian's own shield shader so the bar and the boss read as the same effect.
        if (bar.shield > 0 && shader) shieldShader(graphics, x, shieldY, bar.shield, info.immune(), time);

        if (!info.immune() && info.wardFloor() > 0.001F) {
            GuiMesh.Builder tick = GuiMesh.builder();
            float at = WIDTH * Math.clamp(info.wardFloor(), 0F, 1F);
            band(tick, x, shieldY, SHIELD_HEIGHT, at - 0.5F, at + 0.5F, 0F, 1F, WARD_TICK, WARD_TICK, WARD_TICK, WARD_TICK);
            tick.submit(graphics, DEShaders.GUI_COLOR, TextureSetup.noTexture());
        }

        Font font = Minecraft.getInstance().font;
        String readout = readout(info);
        if (readout != null) {
            float centre = x + WIDTH / 2F + SKEW / 2F;
            graphics.text(font, readout, Math.round(centre - font.width(readout) / 2F), healthY + (HEALTH_HEIGHT - font.lineHeight) / 2 + 1,
                    READOUT_COLOUR, true);
        }
        int iconX = x - ICON_OFFSET, iconY = healthY + HEALTH_HEIGHT / 2;
        if (info.crystalsTotal() > 0) {
            GuardianCrystalIcon.draw(graphics, iconX, iconY, time, info.crystals() <= 0);
            String count = Integer.toString(info.crystals());
            graphics.text(font, count, iconX - font.width(count) / 2, iconY + 7, info.crystals() > 0 ? 0xFFFF9CF5 : 0xFF6B5C78, true);
        }
        return true;
    }

    /** Replaces vanilla's name line (drawn 9 px above the bar) for the custom bar: centred, 11 px above the lanes. */
    public static void extractName(GuiGraphicsExtractor graphics, Font font, Component name, int x, int y, int color) {
        Animated bar = drawing;
        if (bar == null) {
            graphics.text(font, name, x, y, color);
            return;
        }
        drawing = null;
        int barY = y + 9;
        float centre = left(graphics) + WIDTH / 2F + SKEW / 2F;
        if (bar.info.glitch()) {
            long frame = glitchFrame();
            String corrupted = corrupt(name.getString(), frame);
            int nameX = Math.round(centre - font.width(corrupted) / 2F) + (int) (hash(frame, 7) % 5) - 2;
            graphics.text(font, corrupted, nameX - 1, barY + NAME_ROW, 0xFFFF3060, false);
            graphics.text(font, corrupted, nameX + 1, barY + NAME_ROW, 0xFF30E0FF, false);
            graphics.text(font, corrupted, nameX, barY + NAME_ROW, NAME_COLOUR, true);
            return;
        }
        graphics.text(font, name, Math.round(centre - font.width(name) / 2F), barY + NAME_ROW, NAME_COLOUR, true);
    }

    private static int left(GuiGraphicsExtractor graphics) { return graphics.guiWidth() / 2 - WIDTH / 2; }

    private static @Nullable String readout(GuardianBarPayload info) {
        if (info.immune()) return I18n.get("gui.draconicnext.guardian_bar.immune");
        String numbers = null;
        if (info.shield() > 0 && info.maxShieldPoints() > 0) numbers = format(info.shieldPoints()) + " / " + format(info.maxShieldPoints());
        else if (info.maxHealth() > 0) numbers = format(info.health()) + " / " + format(info.maxHealth());
        if (info.exposed()) return I18n.get("gui.draconicnext.guardian_bar.exposed") + (numbers == null ? "" : "  " + numbers);
        return numbers;
    }

    private static String format(float value) { return NumberFormat.getIntegerInstance(Locale.ROOT).format((long) Math.ceil(value)); }

    /** Both lanes' one pixel violet frames and their dark tracks. */
    private static void frames(GuiMesh.Builder mesh, int x, int y) {
        for (int[] lane : new int[][]{{y + SHIELD_ROW, SHIELD_HEIGHT}, {y + HEALTH_ROW, HEALTH_HEIGHT}}) {
            float out = 1F / lane[1];
            band(mesh, x, lane[0], lane[1], -1F, WIDTH + 1F, -out, 1F + out, EDGE, EDGE, EDGE, EDGE);
        }
        lane(mesh, x, y + SHIELD_ROW, SHIELD_HEIGHT, 1F, TRACK, TRACK);
        lane(mesh, x, y + HEALTH_ROW, HEALTH_HEIGHT, 1F, TRACK, TRACK);
    }

    /** A lane filled to {@code fill} of its width, coloured {@code left} to {@code right} across the fill. */
    private static void lane(GuiMesh.Builder mesh, int x, int y, int height, float fill, int left, int right) {
        if (fill <= 0F) return;
        band(mesh, x, y, height, 0F, WIDTH * Math.clamp(fill, 0F, 1F), 0F, 1F, left, right, left, right);
    }

    /**
     * Part of a sheared lane: columns {@code u0..u1} (pixels from the lane's left edge, measured along the bottom) and
     * rows {@code r0..r1} (fractions of the lane height from the top). A point's x moves right by {@link #SKEW} from the
     * bottom edge to the top edge. Colours per corner: top left, top right, bottom left, bottom right.
     */
    private static void band(GuiMesh.Builder mesh, float x, float y, float height, float u0, float u1, float r0, float r1, int topLeft, int topRight,
            int bottomLeft, int bottomRight) {
        float shearTop = SKEW * (1F - r0), shearBottom = SKEW * (1F - r1);
        float top = y + height * r0, bottom = y + height * r1;
        mesh.quad(x + u0 + shearBottom, bottom, bottomLeft, x + u1 + shearBottom, bottom, bottomRight, x + u1 + shearTop, top, topRight,
                x + u0 + shearTop, top, topLeft);
    }

    /**
     * The {@code guardian_shield} shader in bar mode over the whole shield lane: texture coordinates 0..1 across and down
     * the lane, cut off by the shader at {@code fill}. Base colour cyan while immune, otherwise violet.
     */
    private static void shieldShader(GuiGraphicsExtractor graphics, int x, int y, float fill, boolean immune, float time) {
        float clock = DEShaders.wrap(time / 20D, SHIELD_PERIOD);
        int colour = immune ? IMMUNE_SHADER : SHIELD_SHADER;
        GuiMesh.builder().params(clock, fill, 0)
                .vertex(x, y + SHIELD_HEIGHT, 0, 1, colour)
                .vertex(x + WIDTH, y + SHIELD_HEIGHT, 1, 1, colour)
                .vertex(x + WIDTH + SKEW, y, 1, 0, colour)
                .vertex(x + SKEW, y, 0, 0, colour)
                .submit(graphics, DEShaders.GUARDIAN_SHIELD_GUI, TextureSetup.noTexture());
    }

    /** Frames of the glitch hold for three client ticks so the corruption is readable. */
    private static long glitchFrame() { return GuardianClient.clientTicks() / 3L; }

    private static long hash(long a, long b) {
        long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        return (h ^ h >>> 32) & Long.MAX_VALUE;
    }

    /** The lanes torn apart: every few frames bands of rows slide sideways and split colour. */
    private static void extractGlitched(GuiGraphicsExtractor graphics, int x, int y) {
        long frame = glitchFrame();
        GuiMesh.Builder mesh = GuiMesh.builder();
        frames(mesh, x, y);
        boolean burst = hash(frame, 1) % 3 != 0;
        for (int[] lane : new int[][]{{y + SHIELD_ROW, SHIELD_HEIGHT, 0}, {y + HEALTH_ROW, HEALTH_HEIGHT, 1}}) {
            for (int row = 0; row < lane[1]; row++) {
                long h = hash(frame, row * 2 + lane[2] + 11);
                if (h % 4 == 0) continue;
                double wave = Math.sin(row * 1.7D + frame * 0.9D);
                int shift = (int) Math.round(wave * (burst ? 7D : 2D)) + (int) (h % 3) - 1;
                float length = WIDTH * (0.3F + (h >>> 8) % 70 / 100F);
                float start = (h >>> 16) % Math.max(1, (int) (WIDTH - length)) + shift;
                int colour = lane[2] == 0 || (h >>> 24) % 4 == 0 ? GLITCH_HOT : GLITCH_COLD;
                int faded = colour & 0x50FFFFFF;
                float r0 = row / (float) lane[1], r1 = (row + 1) / (float) lane[1];
                band(mesh, x, lane[0], lane[1], start, start + length, r0, r1, colour, faded, colour, faded);
            }
        }
        mesh.submit(graphics, DEShaders.GUI_COLOR, TextureSetup.noTexture());
    }

    /** Swaps characters for corruption glyphs; spaces are left alone so the shape of the line survives. */
    private static String corrupt(String message, long frame) {
        StringBuilder builder = new StringBuilder(message.length());
        for (int i = 0; i < message.length(); i++) {
            char c = message.charAt(i);
            long h = hash(frame, i + 101);
            builder.append(c != ' ' && h % 5 == 0 ? GLITCH_CHARS[(int) ((h >>> 12) % GLITCH_CHARS.length)] : c);
        }
        return builder.toString();
    }

    private static int mix(int a, int b, float t) {
        t = Math.clamp(t, 0F, 1F);
        int aa = (int) (((a >>> 24) & 0xFF) + (((b >>> 24) & 0xFF) - ((a >>> 24) & 0xFF)) * t);
        int r = (int) (((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t);
        int g = (int) (((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t);
        int bl = (int) ((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
        return aa << 24 | r << 16 | g << 8 | bl;
    }
}
