package net.solarspire.draconicnext.core.fusion;

import net.solarspire.draconicnext.api.fusion.FusionController;
import net.solarspire.draconicnext.api.fusion.FusionPlan;
import net.solarspire.draconicnext.api.fusion.FusionRules;
import net.solarspire.draconicnext.api.fusion.FusionState;
import java.util.Objects;

/**
 * Reference fusion state machine (docs/next/fusion.md section 5): charging until every injector holds its share, then a
 * fixed fusing time during which each injector's share drains linearly, then ready for the adapter's atomic commit.
 */
public final class FusionEngine implements FusionController {
    private final FusionRules rules;
    private FusionPlan plan;
    private Phase phase = Phase.IDLE;
    private int ticks;

    public FusionEngine(FusionRules rules) { this.rules = Objects.requireNonNull(rules); }

    @Override public void start(FusionPlan plan) {
        Objects.requireNonNull(plan, "plan");
        if (phase != Phase.IDLE) throw new IllegalStateException("Fusion is already active");
        this.plan = plan;
        phase = Phase.CHARGING;
        ticks = 0;
    }

    @Override public long share(int index) {
        if (plan == null) throw new IllegalStateException("No active fusion");
        return rules.share(plan.energy(), plan.injectors(), index);
    }

    @Override public int fusingTicks() { return plan == null ? 0 : rules.fusingTicks(plan.recipeTier(), plan.injectorTier()); }

    @Override public Step tick(long[] charges) {
        if (phase == Phase.IDLE) return new Step(Phase.IDLE, new long[0]);
        check(charges);
        long[] drain = new long[charges.length];
        switch (phase) {
            case CHARGING -> {
                boolean full = true;
                for (int i = 0; i < charges.length && full; i++) full = charges[i] >= share(i);
                if (full) { phase = Phase.FUSING; ticks = 0; }
            }
            case FUSING -> {
                int total = fusingTicks();
                int next = ticks + 1;
                for (int i = 0; i < charges.length; i++) {
                    long share = share(i);
                    drain[i] = Math.min(charges[i], drained(share, next, total) - drained(share, ticks, total));
                }
                ticks = next;
                if (ticks >= total) phase = Phase.READY;
            }
            default -> { }
        }
        return new Step(phase, drain);
    }

    /** {@code floor(share * t / total)} without overflow for any non-negative long share. */
    private static long drained(long share, int t, int total) {
        return (share / total) * t + (share % total) * t / total;
    }

    @Override public double progress(long[] charges) {
        return switch (phase) {
            case IDLE -> 0;
            case READY -> 1;
            case FUSING -> Math.min(1, ticks / (double) fusingTicks());
            case CHARGING -> {
                check(charges);
                long charged = 0;
                for (int i = 0; i < charges.length; i++) charged += Math.min(charges[i], share(i));
                yield Math.min(1, charged / (double) plan.energy());
            }
        };
    }

    private void check(long[] charges) {
        Objects.requireNonNull(charges, "charges");
        if (charges.length != plan.injectors()) throw new IllegalArgumentException("Expected " + plan.injectors() + " injector charges");
        for (long charge : charges) if (charge < 0) throw new IllegalArgumentException("Injector charge must be non-negative");
    }

    @Override public void abort() { plan = null; phase = Phase.IDLE; ticks = 0; }

    @Override public void complete() {
        if (phase != Phase.READY) throw new IllegalStateException("Fusion is not ready to commit");
        abort();
    }

    @Override public Phase phase() { return phase; }
    @Override public FusionPlan plan() { return plan; }
    @Override public FusionState snapshot() { return new FusionState(plan, phase, ticks); }

    @Override public void restore(FusionState state) {
        Objects.requireNonNull(state, "state");
        if (state.plan() != null) {
            int total = rules.fusingTicks(state.plan().recipeTier(), state.plan().injectorTier());
            if (state.ticks() > total || (state.phase() == Phase.READY && state.ticks() != total)) {
                throw new IllegalArgumentException("Fusion progress outside the fusing time");
            }
        }
        plan = state.plan();
        phase = state.phase();
        ticks = state.ticks();
    }
}
