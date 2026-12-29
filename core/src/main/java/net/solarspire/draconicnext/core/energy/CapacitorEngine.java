package net.solarspire.draconicnext.core.energy;

import net.solarspire.draconicnext.api.energy.*;
import net.solarspire.draconicnext.core.tools.ToolEngine;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Capacitor sizes, charging modes and the emptiest-first charge order (docs/next/gear.md section 6). */
public final class CapacitorEngine implements CapacitorRules {
    private static final long[] CAPACITY = {40_000_000L, 200_000_000L}, TRANSFER = {5_000_000L, 25_000_000L};
    private static final int[] MAX_LEVEL = {2, 3, 0};

    @Override public EnergyStore create(int tier, int capacityLevel) { return create(tier, capacityLevel, tier >= 0 && tier < CAPACITY.length ? CAPACITY[tier] : 1); }
    @Override public EnergyStore create(int tier, int capacityLevel, long baseCapacity) {
        if (baseCapacity < 1) throw new IllegalArgumentException("Capacitor capacity must be positive");
        if (tier < 0 || tier > 2 || capacityLevel < 0 || capacityLevel > MAX_LEVEL[tier]) {
            throw new IllegalArgumentException("Invalid capacitor tier or capacity level");
        }
        if (tier == 2) return new CreativeStore();
        return new LongEnergyStore(new EnergyLimits(ToolEngine.upgradedCapacity(baseCapacity, capacityLevel), TRANSFER[tier], TRANSFER[tier]));
    }
    @Override public int maxCapacityLevel(int tier) {
        if (tier < 0 || tier > 2) throw new IllegalArgumentException("Invalid capacitor tier");
        return MAX_LEVEL[tier];
    }
    @Override public int modes() { return 4; }
    @Override public int cycleMode(int mode) { validateMode(mode); return (mode + 1) % modes(); }
    @Override public boolean shouldCharge(int mode, Slot slot) {
        validateMode(mode);
        return switch (slot) {
            case WORN, HELD -> mode >= 1;
            case HOTBAR -> mode >= 2;
            case INVENTORY -> mode == 3;
        };
    }
    @Override public int[] chargeOrder(double[] fill) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < fill.length; i++) {
            if (Double.isNaN(fill[i])) throw new IllegalArgumentException("Charge fraction must be a number");
            if (fill[i] < 1) order.add(i);
        }
        order.sort(Comparator.comparingDouble((Integer i) -> fill[i] < 0 ? 2 : fill[i]).thenComparingInt(i -> i));
        return order.stream().mapToInt(Integer::intValue).toArray();
    }
    private void validateMode(int mode) {
        if (mode < 0 || mode >= modes()) throw new IllegalArgumentException("Invalid capacitor charging mode");
    }
    private static final class CreativeStore implements EnergyStore {
        private static final EnergyLimits LIMITS = new EnergyLimits(Long.MAX_VALUE);
        @Override public long amount() { return Long.MAX_VALUE / 2; }
        @Override public EnergyLimits limits() { return LIMITS; }
        @Override public long insert(long amount, boolean simulate) { return checked(amount); }
        @Override public long extract(long amount, boolean simulate) { return checked(amount); }
        @Override public EnergyState snapshot() { return new EnergyState(amount(), LIMITS); }
        @Override public void restore(EnergyState state) {
            if (!snapshot().equals(state)) throw new IllegalArgumentException("Creative capacitor state is immutable");
        }
        @Override public void configure(EnergyLimits limits) {
            if (!LIMITS.equals(limits)) throw new IllegalArgumentException("Creative capacitor limits are immutable");
        }
        private static long checked(long amount) {
            if (amount < 0) throw new IllegalArgumentException("Negative energy request");
            return amount;
        }
    }
}
