package net.solarspire.draconicnext.api.machine;

import java.util.List;

public record ParticleSettings(List<Range> ranges, int delay, int type, boolean collision) {
    public enum Attribute {
        RED(0, 255, true), GREEN(0, 255, true), BLUE(0, 255, true), ALPHA(0, 255, true),
        SCALE(0, 50, false), LIFE(0, 200, true), GRAVITY(-.2, .2, false), FADE(0, 200, true),
        MOTION_X(-2, 2, false), MOTION_Y(-2, 2, false), MOTION_Z(-2, 2, false),
        SPAWN_X(-10, 10, false), SPAWN_Y(-10, 10, false), SPAWN_Z(-10, 10, false);
        public final double min, max;
        public final boolean integer;
        Attribute(double min, double max, boolean integer) { this.min = min; this.max = max; this.integer = integer; }
    }
    public record Range(double base, double random) {
        public Range { if (!Double.isFinite(base) || !Double.isFinite(random) || random < 0) throw new IllegalArgumentException("Invalid particle range"); }
    }
    public static final ParticleSettings DEFAULT = new ParticleSettings(List.of(
            new Range(0,255), new Range(0,255), new Range(0,255), new Range(0,255),
            new Range(0,10), new Range(20,20), new Range(0,0), new Range(0,0),
            new Range(-.1,.2), new Range(-.1,.2), new Range(-.1,.2),
            new Range(-1,2), new Range(-1,2), new Range(-1,2)), 40, 0, false);
    public ParticleSettings {
        ranges = List.copyOf(ranges);
        if (ranges.size() != Attribute.values().length || delay < 1 || delay > 200 || type < 0 || type > 4) throw new IllegalArgumentException("Invalid particle settings");
        for (Attribute attribute : Attribute.values()) {
            Range range = ranges.get(attribute.ordinal());
            if (range.base < attribute.min || range.base + range.random > attribute.max
                    || attribute.integer && (range.base != Math.rint(range.base) || range.random != Math.rint(range.random))) {
                throw new IllegalArgumentException("Invalid particle attribute " + attribute);
            }
        }
    }
}
