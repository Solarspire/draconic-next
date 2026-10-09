package net.solarspire.draconicnext.api.fusion;

import java.util.Objects;

/**
 * Persisted fusion core state. {@code ticks} counts elapsed fusing ticks and is zero outside {@code FUSING}/{@code READY}.
 * A null plan means idle.
 */
public record FusionState(int schema, FusionPlan plan, FusionController.Phase phase, int ticks) {
    public static final int SCHEMA = 2;
    public static final FusionState IDLE = new FusionState(null, FusionController.Phase.IDLE, 0);

    public FusionState {
        Objects.requireNonNull(phase, "phase");
        if (schema != SCHEMA) throw new IllegalArgumentException("Unsupported fusion schema: " + schema);
        boolean idle = phase == FusionController.Phase.IDLE;
        boolean timed = phase == FusionController.Phase.FUSING || phase == FusionController.Phase.READY;
        if ((plan == null) != idle || ticks < 0 || (!timed && ticks != 0)) throw new IllegalArgumentException("Invalid fusion state");
    }

    public FusionState(FusionPlan plan, FusionController.Phase phase, int ticks) { this(SCHEMA, plan, phase, ticks); }
}
