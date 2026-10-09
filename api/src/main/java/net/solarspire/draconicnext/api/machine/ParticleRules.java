package net.solarspire.draconicnext.api.machine;

import java.util.function.DoubleSupplier;

public interface ParticleRules {
    record Sample(double x, double y, double z, double motionX, double motionY, double motionZ,
                  int argb, float scale, int life, float gravity, int fade, int type, boolean collision) {}
    Sample sample(ParticleSettings settings, DoubleSupplier random);
    boolean enabled(boolean inverted, boolean powered);
}
