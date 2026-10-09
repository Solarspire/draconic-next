package net.solarspire.draconicnext.api.energy;

import java.util.Objects;

/** Persistent energy core state (schema 2). */
public record EnergyCoreState(int schema, int tier, EnergyCoreController.Phase phase, int formingTicks, EnergyState energy) {
    public static final int SCHEMA = 2;
    public EnergyCoreState {
        Objects.requireNonNull(energy);
        Objects.requireNonNull(phase);
        if (schema != SCHEMA) throw new IllegalArgumentException("Unsupported energy core schema " + schema);
        if (tier < 1 || tier > EnergyCoreController.MAX_TIER) throw new IllegalArgumentException("Invalid energy core tier " + tier);
        if (formingTicks < 0 || formingTicks > EnergyCoreController.FORMING_TICKS) throw new IllegalArgumentException("Invalid forming progress");
    }
}
