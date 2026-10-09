package net.solarspire.draconicnext.api.crystal;

import net.solarspire.draconicnext.api.energy.EnergyState;
import java.util.List;
import java.util.Objects;

/** Persistent crystal state (schema 2: pour-model network). Role is derived from the block and not stored. */
public record CrystalState(int schema, GridPosition position, int tier, EnergyState energy, List<GridPosition> links) {
    public static final int SCHEMA = 2;
    public CrystalState {
        if (schema != SCHEMA) throw new IllegalArgumentException("Unsupported crystal schema " + schema);
        if (tier < 0 || tier > 3) throw new IllegalArgumentException("Invalid crystal tier " + tier);
        Objects.requireNonNull(position);
        Objects.requireNonNull(energy);
        links = List.copyOf(links);
    }
}
