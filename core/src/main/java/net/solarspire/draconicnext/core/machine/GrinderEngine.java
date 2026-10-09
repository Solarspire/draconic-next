package net.solarspire.draconicnext.core.machine;

import net.solarspire.draconicnext.api.energy.*;
import net.solarspire.draconicnext.api.machine.GrinderController;
import net.solarspire.draconicnext.core.energy.LongEnergyStore;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/** docs/next/machines.md section 2. */
public final class GrinderEngine implements GrinderController {
    private static final EnergyLimits LIMITS = new EnergyLimits(400_000, 25_000, 400_000);
    private static final EnergyLimits INPUT = new EnergyLimits(LIMITS.capacity(), LIMITS.receive(), 0);
    private static final int STRIKES_PER_SWEEP = 4, REST_AFTER_KILL = 30, REST_WHEN_EMPTY = 80;
    private static final long STRIKE_BASE = 200;
    private final EnergyStore energy = new LongEnergyStore(LIMITS);
    private final int energyPerHeart;
    private int rest;
    private final EnergyStore input = new EnergyStore() {
        public long amount() { return energy.amount(); }
        public EnergyLimits limits() { return INPUT; }
        public long insert(long amount, boolean simulate) { return energy.insert(amount, simulate); }
        public long extract(long amount, boolean simulate) {
            if (amount < 0) throw new IllegalArgumentException("Negative energy request");
            return 0;
        }
        public EnergyState snapshot() { return energy.snapshot(); }
        public void restore(EnergyState state) { energy.restore(state); }
        public void configure(EnergyLimits limits) { throw new UnsupportedOperationException("Grinder input limits are fixed"); }
    };

    public GrinderEngine(int energyPerHeart) {
        if (energyPerHeart < 1 || energyPerHeart > 100_000) throw new IllegalArgumentException("Invalid grinder energy cost");
        this.energyPerHeart = energyPerHeart;
    }
    @Override public EnergyStore energy() { return energy; }
    @Override public EnergyStore inputEnergy() { return input; }
    @Override public boolean active(boolean powered) { return !powered && energy.amount() > 0; }
    @Override public boolean sweepDue(boolean powered) {
        if (powered) return false;
        if (rest > 0) { rest--; return false; }
        return energy.amount() > 0;
    }
    @Override public long strikeCost(float health) {
        if (!Float.isFinite(health) || health <= 0) throw new IllegalArgumentException("Invalid target health");
        return STRIKE_BASE + energyPerHeart * (long) Math.ceil(health / 2D);
    }
    @Override public List<Strike> planSweep(float[] health, float[] absorption) {
        if (health.length != absorption.length) throw new IllegalArgumentException("Mismatched grinder candidates");
        for (float shield : absorption) if (!Float.isFinite(shield) || shield < 0) throw new IllegalArgumentException("Invalid target absorption");
        var order = IntStream.range(0, health.length).boxed()
                .sorted(Comparator.<Integer>comparingDouble(index -> health[index] + absorption[index]).thenComparingInt(index -> index)).toList();
        List<Strike> plan = new ArrayList<>(STRIKES_PER_SWEEP);
        long budget = energy.amount();
        for (int index : order) {
            if (plan.size() == STRIKES_PER_SWEEP) break;
            long cost = strikeCost(health[index]);
            if (cost > budget) continue;
            budget -= cost;
            plan.add(new Strike(index, cost, 4 * (health[index] + absorption[index]) + 20));
        }
        return List.copyOf(plan);
    }
    @Override public void commit(Strike strike) {
        if (strike.energy() < 0 || strike.energy() > energy.amount()) throw new IllegalArgumentException("Invalid grinder strike");
        energy.extract(strike.energy(), false);
    }
    @Override public void endSweep(int kills) {
        if (kills < 0) throw new IllegalArgumentException("Negative kill count");
        rest = kills > 0 ? REST_AFTER_KILL : REST_WHEN_EMPTY;
    }
}
