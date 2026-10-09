package net.solarspire.draconicnext.core.machine;

import net.solarspire.draconicnext.api.machine.RedstoneRules;

public final class RedstoneEngine implements RedstoneRules {
    @Override public int adjustPotentiometer(int power, boolean decrease) {
        if (power < 0 || power > 15) throw new IllegalArgumentException("Power must be between 0 and 15");
        return Math.clamp(power + (decrease ? -1 : 1), 0, 15);
    }
    @Override public boolean rainSensor(boolean levelRaining, boolean rainFallingHere) { return levelRaining && rainFallingHere; }
}
