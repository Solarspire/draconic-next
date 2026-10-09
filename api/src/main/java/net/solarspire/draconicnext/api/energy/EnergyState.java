package net.solarspire.draconicnext.api.energy;

import java.util.Objects;

/** Persistence and transaction state, independent of the engine and save-file format. */
public record EnergyState(int schema, long amount, EnergyLimits limits) {
    public static final int SCHEMA = 1;

    public EnergyState {
        Objects.requireNonNull(limits, "limits");
        if (schema != SCHEMA) throw new IllegalArgumentException("Unsupported energy schema: " + schema);
        if (amount < 0 || amount > limits.capacity()) throw new IllegalArgumentException("Energy outside storage capacity");
    }

    public EnergyState(long amount, EnergyLimits limits) { this(SCHEMA, amount, limits); }
}
