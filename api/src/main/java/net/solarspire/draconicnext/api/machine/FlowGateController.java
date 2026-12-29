package net.solarspire.draconicnext.api.machine;

/**
 * Flux/fluid gate control law (docs/next/transport.md section 5). Rates are FE or millibuckets per tick; adapters supply
 * their native fluid unit scale. The effective limit follows the redstone target with a soft start and a hard stop.
 */
public interface FlowGateController {
    enum Response { SMOOTH, SWITCH, INVERTED }

    /** Transaction snapshot: the tick the budget belongs to, what was spent in it and the effective limit then. */
    record Budget(long tick, long spent, long limit) {
        public static final Budget IDLE = new Budget(Long.MIN_VALUE, 0, 0);
        public Budget { if (spent < 0 || limit < 0) throw new IllegalArgumentException("Negative gate usage"); }
    }

    long NO_OVERRIDE = -1;

    void configure(long low, long high, Response response);
    long low();
    long high();
    Response response();
    /** Fixes the steady-state limit whatever the redstone signal; {@link #NO_OVERRIDE} returns to the configured rates. */
    void override(long flow);
    /** Steady-state limit for a redstone signal (0-15). */
    long target(int redstoneSignal);
    /** Effective limit at {@code tick}, after soft start or hard stop. */
    long limit(long tick, int redstoneSignal);
    long available(long tick, int signal, long requested, int unitScale);
    void consume(long tick, int signal, long transferred, int unitScale);
    Budget snapshotBudget();
    void restoreBudget(Budget budget);
}
