package net.solarspire.draconicnext.api.machine;

public interface RedstoneRules {
    /** Potentiometer step: up by one, or down when {@code decrease}; clamps at 0 and 15. */
    int adjustPotentiometer(int power, boolean decrease);
    /** Rain sensor: rain falling on the sensor (open sky, raining biome) while the level is raining. */
    boolean rainSensor(boolean levelRaining, boolean rainFallingHere);
}
