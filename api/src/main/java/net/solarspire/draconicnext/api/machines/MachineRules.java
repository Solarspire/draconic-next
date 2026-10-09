package net.solarspire.draconicnext.api.machines;

import java.util.List;
import java.util.function.DoubleSupplier;
import java.util.function.IntUnaryOperator;

/**
 * Stateless rules for the Draconium chest smelter, energy infuser, disenchanter, stabilized spawner, mob souls, entity
 * detector and celestial manipulator (docs/next/machines.md). Minecraft adapters own world access and all mutable state.
 */
public interface MachineRules {
    // ---- Draconium chest smelter (section 5) ----
    int MAX_SMELTER_HEAT = 1000;
    /** Per core tier: cycle length at full heat, energy charged per smelted item, upkeep per working tick, heat gain. */
    record SmelterProfile(int cycleTicks, long energyPerItem, long upkeepPerTick, int heatGain) {}
    /** Core tier: 0 none, 1 wyvern, 2 awakened, 3 chaotic. */
    SmelterProfile smelterProfile(int coreTier);
    /** Heat after one tick; rises by the profile's gain while working, cools otherwise. */
    int smelterHeat(int heat, boolean working, int heatGain);
    /** Cycle ticks of progress gained per tick at the given heat. */
    double smelterSpeed(int heat);
    /** Output count for a doubling-eligible ore; {@code random.applyAsInt(bound)} returns a value in [0, bound). */
    int oreYield(int coreTier, int baseCount, IntUnaryOperator random);
    /** Ticks between auto feed passes. */
    int smelterFeedInterval();
    long chestCapacity();
    long chestReceive();

    // ---- Energy infuser (section 3) ----
    long infuserCapacity();
    long infuserReceive();
    int infuserMaxSpin();
    /** Charge rate per tick at the given spin. */
    long infuserRate(int spin);
    /** Spin after one tick. */
    int infuserSpin(int spin, boolean charged);

    // ---- Disenchanter (section 4) ----
    /** Experience levels for extracting {@code level} of an enchantment with the given anvil cost. */
    int disenchantCost(int level, int anvilCost, double multiplier);
    /** Repair cost of the stripped item. */
    int strippedRepairCost(int repairCost, int remainingEnchantments);

    // ---- Stabilized spawner (section 6) ----
    /** {@code playerRange} 0 means no player is needed. */
    record SpawnerTier(int batch, int interval, int playerRange, boolean ignoreSpawnRules, int localCap, int spawnRadius) {
        public boolean requiresPlayer() { return playerRange > 0; }
    }
    /** Tier: 0 basic, 1 wyvern, 2 draconic, 3 chaotic. */
    SpawnerTier spawnerTier(int tier);
    /** Delay until the next batch; {@code intervals} are configured base intervals (four values, may be empty). */
    int spawnDelay(int tier, List<Integer> intervals, IntUnaryOperator random);
    /** Positions tried per batch. */
    int spawnAttempts(int tier);
    /** Delay after a batch that was capped or could not place a mob. */
    int spawnerRetryDelay();
    /** Ticks a mob spawned without a nearby player is kept from despawning. */
    int spawnedMobAnchorTicks();

    // ---- Mob souls (section 6) ----
    double soulChance(boolean passive, int reaperLevel, int soulDropChance, int passiveSoulDropChance);
    /** {@code random} returns a value in [0, 1). */
    boolean dropSoul(boolean passive, int reaperLevel, int soulDropChance, int passiveSoulDropChance, DoubleSupplier random);

    // ---- Entity detector (section 7) ----
    record DetectorConfig(int scanInterval, int range, int threshold, int fullAt, boolean pulseMode) {
        public static final DetectorConfig DEFAULT = new DetectorConfig(40, 8, 1, 4, false);
    }
    enum DetectorAdjustment { INTERVAL_DOWN, INTERVAL_UP, RANGE_DOWN, RANGE_UP, THRESHOLD_DOWN, THRESHOLD_UP, FULL_DOWN, FULL_UP, TOGGLE_PULSE_MODE }
    DetectorConfig adjustDetector(DetectorConfig config, boolean advanced, DetectorAdjustment adjustment, boolean largeStep);
    /** Clamps restored or item-provided settings to the tier's limits. */
    DetectorConfig validateDetector(DetectorConfig config, boolean advanced);
    long detectorScanCost(int range, double powerModifier);
    int detectorSignal(int detected, int threshold, int fullAt);
    /** Length of the output pulse in pulse mode. */
    int detectorPulseTicks();
    /** Retry delay when a scan cannot be paid for. */
    int detectorRetryTicks();
    long detectorCapacity();
    long detectorReceive();

    // ---- Celestial manipulator (section 8) ----
    enum CelestialAction {
        STOP_RAIN, START_RAIN, START_STORM, SUN_RISE, MID_DAY, SUN_SET, MOON_RISE, MIDNIGHT, MOON_SET, SKIP_24;
        public boolean weather() { return ordinal() <= START_STORM.ordinal(); }
    }
    /** Total energy of a weather ritual; zero for time actions. */
    long weatherCost(CelestialAction action);
    int ritualTicks();
    /** Ticks the new weather lasts. */
    int weatherDuration(CelestialAction action, IntUnaryOperator random);
    /** Absolute clock target for a time action. */
    long celestialTarget(CelestialAction action, long currentTime);
    int warpSpinUpTicks();
    int warpWindDownTicks();
    /** Clock ticks to advance on warp tick {@code warpTicks} with {@code remaining} clock ticks to the target. */
    int warpStep(int warpTicks, long remaining);
    long warpCostPerClockTick();
    long celestialCapacity();
    long celestialReceive();
}
