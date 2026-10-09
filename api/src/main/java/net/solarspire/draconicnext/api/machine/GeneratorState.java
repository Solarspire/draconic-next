package net.solarspire.draconicnext.api.machine;

import net.solarspire.draconicnext.api.energy.EnergyState;
import java.util.Objects;

/** Schema 2 adds combustion heat; schema 1 saves are restored by the adapter with zero heat. */
public record GeneratorState(int schema, int fuelRemaining, int fuelDuration, int heat, EnergyState energy) {
    public static final int SCHEMA = 2;
    public GeneratorState {
        Objects.requireNonNull(energy);
        if (schema != SCHEMA || fuelRemaining < 0 || fuelDuration < fuelRemaining || heat < 0 || heat > GeneratorController.MAX_HEAT)
            throw new IllegalArgumentException("Invalid generator state");
    }
}
