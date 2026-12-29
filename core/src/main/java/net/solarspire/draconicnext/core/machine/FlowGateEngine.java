package net.solarspire.draconicnext.core.machine;

import net.solarspire.draconicnext.api.machine.FlowGateController;
import java.util.Objects;

/**
 * Gate limit = curve(signal) between low and high, reached with a soft start (rise of {@code target / 10 + 1} per tick)
 * and a hard stop (drops apply at once). The ramp is evaluated lazily whenever the gate is queried.
 */
public final class FlowGateEngine implements FlowGateController {
    private static final int SIGNALS = 15, SQUARE = SIGNALS * SIGNALS, RAMP_TICKS = 10;
    private long low, high, override = NO_OVERRIDE;
    private Response response = Response.SMOOTH;
    private Budget budget = Budget.IDLE;

    @Override public void configure(long low, long high, Response response) {
        if (low < 0 || high < 0) throw new IllegalArgumentException("Negative gate rate");
        this.low = low; this.high = high; this.response = Objects.requireNonNull(response);
        budget = Budget.IDLE; // new settings apply at once
    }
    @Override public void override(long flow) {
        if (flow < 0 && flow != NO_OVERRIDE) throw new IllegalArgumentException("Negative gate rate");
        override = flow;
    }
    @Override public long low() { return low; }
    @Override public long high() { return high; }
    @Override public Response response() { return response; }

    @Override public long target(int signal) {
        if (signal < 0 || signal > SIGNALS) throw new IllegalArgumentException("Invalid redstone signal");
        if (override != NO_OVERRIDE) return override;
        return switch (response) {
            case SWITCH -> signal >= 1 ? high : low;
            case SMOOTH -> blend(signal * signal);
            case INVERTED -> blend((SIGNALS - signal) * (SIGNALS - signal));
        };
    }
    /** {@code low + (high - low) * weight / 225}, exact and rounded towards {@code low}. */
    private long blend(int weight) {
        long span = Math.abs(high - low); // both are non-negative, so this cannot overflow
        long step = span / SQUARE * weight + span % SQUARE * weight / SQUARE;
        return high >= low ? low + step : low - step;
    }

    @Override public long limit(long tick, int signal) { return advance(tick, signal).limit(); }
    /** The budget for {@code tick}: same-tick budgets keep their spending, a new tick ramps the limit forward. */
    private Budget advance(long tick, int signal) {
        long target = target(signal);
        if (budget.tick() == tick) return new Budget(tick, budget.spent(), Math.min(budget.limit(), target));
        long elapsed = budget.tick() == Long.MIN_VALUE || tick < budget.tick() ? Long.MAX_VALUE : tick - budget.tick();
        long limit = budget.limit();
        if (target <= limit || elapsed > RAMP_TICKS) limit = target;
        else {
            long step = target / RAMP_TICKS + 1;
            long rise = elapsed > Long.MAX_VALUE / step ? Long.MAX_VALUE : step * elapsed;
            limit = rise >= target - limit ? target : limit + rise;
        }
        return new Budget(tick, 0, limit);
    }
    @Override public long available(long tick, int signal, long requested, int scale) {
        if (requested < 0 || scale < 1) throw new IllegalArgumentException("Invalid flow request");
        Budget current = advance(tick, signal);
        long allowance = current.limit() > Long.MAX_VALUE / scale ? Long.MAX_VALUE : current.limit() * scale;
        return Math.min(requested, Math.max(0, allowance - current.spent()));
    }
    @Override public void consume(long tick, int signal, long transferred, int scale) {
        if (transferred != available(tick, signal, transferred, scale)) throw new IllegalArgumentException("Gate budget exceeded");
        Budget current = advance(tick, signal);
        budget = new Budget(tick, current.spent() + transferred, current.limit());
    }
    @Override public Budget snapshotBudget() { return budget; }
    @Override public void restoreBudget(Budget budget) { this.budget = Objects.requireNonNull(budget); }
}
