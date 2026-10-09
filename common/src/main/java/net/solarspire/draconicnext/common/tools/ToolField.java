package net.solarspire.draconicnext.common.tools;

import java.util.List;

/**
 * One configurable value of a tool profile. Booleans store 0/1. The translation keys are
 * {@code config.field.<key>.entry} and {@code config.field.<key>.description}.
 */
public record ToolField(String key, Kind kind, double min, double max, double defaultValue, double step) {
    public enum Kind { BOOLEAN, INTEGER, DECIMAL, AOE }
    public static ToolField bool(String key, boolean defaultValue) { return new ToolField(key, Kind.BOOLEAN, 0, 1, defaultValue ? 1 : 0, 1); }
    public static ToolField integer(String key, int min, int max, int defaultValue) { return new ToolField(key, Kind.INTEGER, min, max, defaultValue, 1); }
    /** Area radius shown as {@code (2r+1)x(2r+1)}. */
    public static ToolField aoe(String key, int max) { return new ToolField(key, Kind.AOE, 0, max, 0, 1); }
    public static ToolField decimal(String key, double min, double max, double defaultValue, double step) { return new ToolField(key, Kind.DECIMAL, min, max, defaultValue, step); }
    public double clamp(double value) {
        if (!Double.isFinite(value)) return defaultValue;
        double clamped = Math.max(min, Math.min(max, value));
        return kind == Kind.DECIMAL ? clamped : Math.round(clamped);
    }
    public String display(double value) {
        return switch (kind) {
            case BOOLEAN -> value != 0 ? "On" : "Off";
            case INTEGER -> key.equals("lungeLevel") ? (value <= 0 ? "Off" : LUNGE[Math.min((int) value, 4)])
                    : (key.equals("bowArrowSpeedModifier") ? "+" : "") + (int) value
                    + (key.equals("digSpeed") || key.equals("bowArrowSpeedModifier") || key.equals("bowZoomModifier") ? "%" : "");
            case AOE -> { int size = (int) value * 2 + 1; yield size + "x" + size; }
            case DECIMAL -> String.format(java.util.Locale.ROOT, "%.1f", value);
        };
    }
    private static final String[] LUNGE = {"Off", "I", "II", "III", "IV"};
    public static ToolField find(List<ToolField> fields, String key) {
        for (ToolField field : fields) if (field.key.equals(key)) return field;
        return null;
    }
}
