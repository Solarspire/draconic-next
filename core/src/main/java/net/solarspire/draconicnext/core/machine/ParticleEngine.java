package net.solarspire.draconicnext.core.machine;

import net.solarspire.draconicnext.api.machine.*;
import java.util.function.DoubleSupplier;

public final class ParticleEngine implements ParticleRules {
    @Override public boolean enabled(boolean inverted, boolean powered) { return inverted != powered; }
    @Override public Sample sample(ParticleSettings settings, DoubleSupplier random) {
        double[] values = new double[settings.ranges().size()];
        for (var attribute : ParticleSettings.Attribute.values()) {
            var range = settings.ranges().get(attribute.ordinal());
            double roll = random.getAsDouble();
            if (!Double.isFinite(roll) || roll < 0 || roll >= 1) throw new IllegalArgumentException("Random sample must be in [0,1)");
            values[attribute.ordinal()] = range.base() + (attribute.integer ? Math.floor(roll * (range.random() + 1)) : roll * range.random());
        }
        int argb = ((int) values[3] << 24) | ((int) values[0] << 16) | ((int) values[1] << 8) | (int) values[2];
        return new Sample(values[11], values[12], values[13], values[8], values[9], values[10], argb,
                (float) values[4], (int) values[5], (float) values[6], (int) values[7], settings.type(), settings.collision());
    }
}
