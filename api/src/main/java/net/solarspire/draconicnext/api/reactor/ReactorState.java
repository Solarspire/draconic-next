package net.solarspire.draconicnext.api.reactor;

import java.util.Objects;

/**
 * Reactor physics state (schema 2, see {@code docs/next/reactor.md}). Structure discovery, explosion work, visuals and
 * chunk tickets belong to adapters.
 *
 * @param fuel           fresh fuel units (1296 per block, 144 per ingot, 16 per nugget)
 * @param chaos          spent fuel units
 * @param temperature    core heat in degrees C
 * @param flux           achieved reaction level, 1 = 100 %
 * @param drive          player throttle, 0 to {@link #MAX_DRIVE}
 * @param stress         containment stress, 0 to 1 (1 = failure)
 * @param containment    containment field energy, fed by injectors
 * @param reservoir      generated energy waiting to be pushed out by stabilizers
 */
public record ReactorState(int schema, ReactorPhase phase, boolean structureValid, boolean failSafe,
        double fuel, double chaos, double temperature, double flux, double drive, double stress,
        double containment, double maxContainment, long reservoir, long maxReservoir) {
    public static final int SCHEMA = 2;
    /** Schema of saves written before the Draconic Next reactor model. */
    public static final int LEGACY_SCHEMA = 1;
    public static final double MAX_DRIVE = 2, DEFAULT_DRIVE = 0.6, AMBIENT = 20;
    public ReactorState {
        Objects.requireNonNull(phase);
        if (schema != SCHEMA) throw new IllegalArgumentException("Unsupported reactor schema: " + schema);
        for (double value : new double[]{fuel, chaos, temperature, flux, drive, stress, containment, maxContainment}) {
            if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Invalid reactor numeric state");
        }
        if (!Double.isFinite(fuel + chaos) || drive > MAX_DRIVE || stress > 1 || containment > maxContainment
                || reservoir < 0 || maxReservoir < reservoir) {
            throw new IllegalArgumentException("Reactor storage outside bounds");
        }
        if ((phase == ReactorPhase.RUNNING || phase == ReactorPhase.STOPPING) && (maxContainment == 0 || maxReservoir == 0)) {
            // Zero mass is legal: chaos can be piped out of a burnt-out core before it has finished shutting down.
            throw new IllegalArgumentException("Online reactor requires containment and reservoir");
        }
    }
    /** An offline reactor holding the given fuel, at ambient heat with empty buffers. */
    public static ReactorState offline(boolean structureValid, boolean failSafe, double fuel, double chaos) {
        return new ReactorState(SCHEMA, structureValid ? ReactorPhase.COLD : ReactorPhase.INVALID, structureValid, failSafe,
                fuel, chaos, AMBIENT, 0, DEFAULT_DRIVE, 0, 0, 0, 0, 0);
    }
    /**
     * Converts a schema 1 save: the old model's dynamic values have no meaning here, so the reactor comes back offline
     * and cold with its fuel. Non-finite or negative fuel amounts are dropped rather than failing the load.
     */
    public static ReactorState migrateLegacy(boolean structureValid, boolean failSafe, double reactableFuel, double convertedFuel) {
        return offline(structureValid, failSafe, sanitize(reactableFuel), sanitize(convertedFuel));
    }
    private static double sanitize(double value) { return Double.isFinite(value) && value > 0 ? value : 0; }
}
