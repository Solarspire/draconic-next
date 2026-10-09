package net.solarspire.draconicnext.common.client.ui;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** Number and text formatting shared by screens and the HUD. */
public final class Fmt {
    private Fmt() {}
    private static final String[] SUFFIXES = {"", "K", "M", "G", "T", "P", "E"};
    /** Dark aqua label text and gold italic value text, the colours Draconic uses for info lines. */
    public static final String LABEL = "" + ChatFormatting.RESET + ChatFormatting.DARK_AQUA;
    public static final String VALUE = "" + ChatFormatting.RESET + ChatFormatting.ITALIC + ChatFormatting.GOLD;
    /** Every GUI heading is drawn in this cyan. */
    public static final int TITLE = 0x00FFFF;

    public static String tr(String key, Object... args) { return Component.translatable(key, args).getString(); }

    /** {@code 1234567 -> "1,234,567"}. */
    public static String grouped(long value) { return String.format(java.util.Locale.ROOT, "%,d", value); }

    /**
     * Compact form with a thousands suffix and at most three decimals: {@code 999}, {@code 1.5K}, {@code 12.345M},
     * {@code 9.223E}. Negative values keep their sign.
     */
    public static String compact(long value) {
        if (value < 0) return "-" + compact(value == Long.MIN_VALUE ? Long.MAX_VALUE : -value);
        int tier = 0;
        long scale = 1;
        while (tier < SUFFIXES.length - 1 && value / scale >= 1000) { scale *= 1000; tier++; }
        if (tier == 0) return Long.toString(value);
        BigDecimal scaled = BigDecimal.valueOf(value).divide(BigDecimal.valueOf(scale), 3, RoundingMode.DOWN).stripTrailingZeros();
        return scaled.toPlainString() + SUFFIXES[tier];
    }
    public static String compact(double value) {
        if (Math.abs(value) < 1000) return BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        return compact((long) value);
    }
    /** {@code fraction} (0..1) as a whole percentage. */
    public static String percent(double fraction) { return Math.round(fraction * 100) + "%"; }
    /** {@code fraction} (0..1) as a percentage with up to {@code decimals} decimals. */
    public static String percent(double fraction, int decimals) {
        if (!Double.isFinite(fraction)) return "0%";
        return BigDecimal.valueOf(fraction * 100).setScale(decimals, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%";
    }
    /** Rounds to {@code decimals} places and drops trailing zeros. */
    public static String decimal(double value, int decimals) {
        if (!Double.isFinite(value)) return "0";
        return BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
    /** Game ticks as {@code hh:mm:ss.tt} (ticks within the second last). */
    public static String clock(long ticks) {
        long seconds = ticks / 20;
        return String.format(java.util.Locale.ROOT, "%02d:%02d:%02d.%02d", seconds / 3600 % 24, seconds / 60 % 60, seconds % 60, ticks % 20);
    }
}
