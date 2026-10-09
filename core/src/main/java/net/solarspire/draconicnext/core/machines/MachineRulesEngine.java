package net.solarspire.draconicnext.core.machines;

import net.solarspire.draconicnext.api.machines.MachineRules;
import java.util.List;
import java.util.function.DoubleSupplier;
import java.util.function.IntUnaryOperator;

/** Reference rules for docs/next/machines.md sections 3 to 8. */
public final class MachineRulesEngine implements MachineRules {
    private static final int DAY = 24_000;

    // ---- Smelter ----
    private static final SmelterProfile[] SMELTER = {
            new SmelterProfile(120, 1_000, 10, 5), new SmelterProfile(60, 1_800, 40, 10),
            new SmelterProfile(24, 3_200, 120, 20), new SmelterProfile(6, 6_000, 400, 50)};
    private static final int SMELTER_COOLING = 10;

    @Override public SmelterProfile smelterProfile(int coreTier) { return SMELTER[Math.clamp(coreTier, 0, SMELTER.length - 1)]; }
    @Override public int smelterHeat(int heat, boolean working, int heatGain) {
        if (heatGain < 0) throw new IllegalArgumentException("Negative smelter heat gain");
        int clamped = Math.clamp(heat, 0, MAX_SMELTER_HEAT);
        return working ? Math.min(MAX_SMELTER_HEAT, clamped + heatGain) : Math.max(0, clamped - SMELTER_COOLING);
    }
    @Override public double smelterSpeed(int heat) { return .25 + .75 * Math.clamp(heat, 0, MAX_SMELTER_HEAT) / MAX_SMELTER_HEAT; }
    @Override public int oreYield(int coreTier, int baseCount, IntUnaryOperator random) {
        if (baseCount < 0) throw new IllegalArgumentException("Negative smelting result");
        return switch (Math.clamp(coreTier, 0, 3)) {
            case 0 -> baseCount;
            case 1 -> baseCount * 2;
            case 2 -> baseCount * 2 + (random.applyAsInt(2) == 0 ? baseCount : 0);
            default -> baseCount * 3;
        };
    }
    @Override public int smelterFeedInterval() { return 10; }
    @Override public long chestCapacity() { return 2_000_000; }
    @Override public long chestReceive() { return 40_000; }

    // ---- Infuser ----
    private static final int INFUSER_SPIN = 40, INFUSER_SPIN_DOWN = 4;
    private static final long INFUSER_MIN_RATE = 100_000, INFUSER_MAX_RATE = 1_000_000;

    @Override public long infuserCapacity() { return 4_000_000; }
    @Override public long infuserReceive() { return 400_000; }
    @Override public int infuserMaxSpin() { return INFUSER_SPIN; }
    @Override public long infuserRate(int spin) {
        return INFUSER_MIN_RATE + (INFUSER_MAX_RATE - INFUSER_MIN_RATE) * Math.clamp(spin, 0, INFUSER_SPIN) / INFUSER_SPIN;
    }
    @Override public int infuserSpin(int spin, boolean charged) {
        int clamped = Math.clamp(spin, 0, INFUSER_SPIN);
        return charged ? Math.min(INFUSER_SPIN, clamped + 1) : Math.max(0, clamped - INFUSER_SPIN_DOWN);
    }

    // ---- Disenchanter ----
    @Override public int disenchantCost(int level, int anvilCost, double multiplier) {
        if (level < 1 || anvilCost < 0 || !Double.isFinite(multiplier) || multiplier < 0) throw new IllegalArgumentException("Invalid disenchantment cost parameters");
        double cost = Math.ceil(multiplier * (2 + level * (2 + anvilCost) / 2D));
        return (int) Math.min(Integer.MAX_VALUE, cost);
    }
    @Override public int strippedRepairCost(int repairCost, int remainingEnchantments) {
        if (repairCost < 0 || remainingEnchantments < 0) throw new IllegalArgumentException("Invalid enchantment repair state");
        return remainingEnchantments == 0 ? 0 : repairCost;
    }

    // ---- Spawner ----
    private static final SpawnerTier[] SPAWNER = {
            new SpawnerTier(2, 300, 16, false, 6, 3), new SpawnerTier(3, 200, 32, false, 10, 3),
            new SpawnerTier(4, 120, 0, true, 14, 4), new SpawnerTier(6, 60, 0, true, 20, 5)};

    @Override public SpawnerTier spawnerTier(int tier) { return SPAWNER[Math.clamp(tier, 0, SPAWNER.length - 1)]; }
    @Override public int spawnDelay(int tier, List<Integer> intervals, IntUnaryOperator random) {
        int index = Math.clamp(tier, 0, SPAWNER.length - 1);
        int base = intervals.size() == SPAWNER.length ? Math.max(1, intervals.get(index)) : SPAWNER[index].interval();
        return Math.max(1, (int) ((long) base * (80 + random.applyAsInt(41)) / 100));
    }
    @Override public int spawnAttempts(int tier) { return spawnerTier(tier).batch() * 3; }
    @Override public int spawnerRetryDelay() { return 40; }
    @Override public int spawnedMobAnchorTicks() { return 900; }

    // ---- Souls ----
    @Override public double soulChance(boolean passive, int reaperLevel, int soulDropChance, int passiveSoulDropChance) {
        int odds = passive ? passiveSoulDropChance : soulDropChance;
        if (odds < 1) throw new IllegalArgumentException("Soul odds must be at least one");
        if (reaperLevel <= 0) return 0;
        return 1 - Math.pow(1 - 1D / odds, reaperLevel);
    }
    @Override public boolean dropSoul(boolean passive, int reaperLevel, int soulDropChance, int passiveSoulDropChance, DoubleSupplier random) {
        double chance = soulChance(passive, reaperLevel, soulDropChance, passiveSoulDropChance);
        return chance > 0 && random.getAsDouble() < chance;
    }

    // ---- Detector ----
    private static final int MAX_COUNT = 64, MAX_INTERVAL = 1200, MIN_RANGE = 2;
    private static int minInterval(boolean advanced) { return advanced ? 4 : 20; }
    private static int maxRange(boolean advanced) { return advanced ? 48 : 12; }

    @Override public DetectorConfig adjustDetector(DetectorConfig config, boolean advanced, DetectorAdjustment adjustment, boolean largeStep) {
        var current = validateDetector(config, advanced);
        int interval = current.scanInterval(), range = current.range(), threshold = current.threshold(), full = current.fullAt();
        boolean pulse = current.pulseMode();
        int sign = adjustment.ordinal() % 2 == 0 ? -1 : 1;
        switch (adjustment) {
            case INTERVAL_DOWN, INTERVAL_UP -> interval += sign * (advanced ? (largeStep ? 40 : 2) : (largeStep ? 100 : 5));
            case RANGE_DOWN, RANGE_UP -> range += sign * (largeStep ? 4 : 1);
            case THRESHOLD_DOWN, THRESHOLD_UP -> threshold = Math.clamp(threshold + sign * (largeStep ? 8 : 1), 0, full);
            case FULL_DOWN, FULL_UP -> full = Math.clamp(full + sign * (largeStep ? 8 : 1), threshold, MAX_COUNT);
            case TOGGLE_PULSE_MODE -> pulse = !pulse;
        }
        return validateDetector(new DetectorConfig(interval, range, threshold, full, pulse), advanced);
    }
    @Override public DetectorConfig validateDetector(DetectorConfig config, boolean advanced) {
        int full = Math.clamp(config.fullAt(), 0, MAX_COUNT);
        return new DetectorConfig(Math.clamp(config.scanInterval(), minInterval(advanced), MAX_INTERVAL),
                Math.clamp(config.range(), MIN_RANGE, maxRange(advanced)), Math.clamp(config.threshold(), 0, full), full, config.pulseMode());
    }
    @Override public long detectorScanCost(int range, double powerModifier) {
        if (range < 0 || !Double.isFinite(powerModifier) || powerModifier < 0) throw new IllegalArgumentException("Invalid detector scan parameters");
        return Math.round((40 + 5D * range * range) * powerModifier);
    }
    @Override public int detectorSignal(int detected, int threshold, int fullAt) {
        if (detected < threshold) return 0;
        if (fullAt <= threshold) return 15;
        return (int) Math.min(15, 1 + 14L * (detected - threshold) / (fullAt - threshold));
    }
    @Override public int detectorPulseTicks() { return 4; }
    @Override public int detectorRetryTicks() { return 20; }
    @Override public long detectorCapacity() { return 250_000; }
    @Override public long detectorReceive() { return 10_000; }

    // ---- Celestial ----
    @Override public long weatherCost(CelestialAction action) {
        return switch (action) {
            case STOP_RAIN -> 300_000;
            case START_RAIN -> 200_000;
            case START_STORM -> 500_000;
            default -> 0;
        };
    }
    @Override public int ritualTicks() { return 160; }
    @Override public int weatherDuration(CelestialAction action, IntUnaryOperator random) {
        int minutes = switch (action) {
            case STOP_RAIN -> 12;
            case START_RAIN -> 6;
            case START_STORM -> 4;
            default -> throw new IllegalArgumentException("Not a weather action: " + action);
        };
        int base = minutes * 60 * 20;
        return base + random.applyAsInt(base + 1);
    }
    @Override public long celestialTarget(CelestialAction action, long currentTime) {
        if (action == CelestialAction.SKIP_24) return currentTime + DAY;
        int timeOfDay = switch (action) {
            case SUN_RISE -> 23_500; case MID_DAY -> 6_000; case SUN_SET -> 12_500;
            case MOON_RISE -> 13_500; case MIDNIGHT -> 18_000; case MOON_SET -> 22_800;
            default -> throw new IllegalArgumentException("Not a time action: " + action);
        };
        long ahead = Math.floorMod(timeOfDay - currentTime, (long) DAY);
        return currentTime + (ahead == 0 ? DAY : ahead);
    }
    @Override public int warpSpinUpTicks() { return 60; }
    @Override public int warpWindDownTicks() { return 60; }
    @Override public int warpStep(int warpTicks, long remaining) {
        if (remaining <= 0) return 0;
        long ramp = Math.min(120, 10 + 110L * Math.max(0, warpTicks) / 100);
        long ease = Math.max(10, remaining / 8);
        return (int) Math.min(remaining, Math.min(ramp, ease));
    }
    @Override public long warpCostPerClockTick() { return 150; }
    @Override public long celestialCapacity() { return 6_000_000; }
    @Override public long celestialReceive() { return 100_000; }
}
