package net.solarspire.draconicnext.api.tools;

import java.util.Set;

/**
 * Pure gameplay rules of the wyvern/draconic tools, the Staff of Power and the shared upgrade system
 * (docs/next/gear.md). Tiers: 0 wyvern, 1 draconic, 2 staff.
 */
public interface ToolRules {
    enum UpgradeCheck { OK, NOT_APPLICABLE, LEVEL_TOO_HIGH, ALREADY_APPLIED, PREVIOUS_REQUIRED, NO_CAPACITY }

    Set<ToolUpgrade> validUpgrades(ToolType type);
    /** Highest level of any upgrade on gear of this tier. */
    int maxUpgradeLevel(int tier);
    /** Total upgrade points an item of this tier can hold; negative means unlimited. */
    int upgradeBudget(int tier);
    /** Points used by one upgrade at {@code level} (cumulative over its levels). */
    int upgradePoints(int level);
    /**
     * Fusion validation of raising one upgrade from {@code currentLevel} to {@code targetLevel}. {@code pointsUsed} is
     * the item's total before the change; a negative {@code budget} means unlimited.
     */
    UpgradeCheck checkUpgrade(boolean valid, int maxLevel, int currentLevel, int targetLevel, int pointsUsed, int budget);
    /** Energy capacity of a tool, bow or armor piece after capacity upgrades, saturating at {@code Long.MAX_VALUE}. */
    long capacity(long baseCapacity, int capacityLevel);

    /** Dig speed on an effective block; {@code speedPercent} is the 1-100 slider. Unpowered tools dig like a bare hand. */
    float miningSpeed(double baseSpeed, int digSpeedLevel, int speedPercent, boolean powered);
    /** Highest dig radius setting ({@code (2r+1)x(2r+1)}). */
    int maxDigRadius(int tier, int digAreaLevel);
    /** Highest dig depth setting in layers (at least 1). */
    int maxDigDepth(int tier, int digAreaLevel);
    /**
     * Area box offsets {minX, minY, minZ, maxX, maxY, maxZ} relative to the hit block for vanilla face indices (0 down, 1
     * up, 2 north, 3 south, 4 west, 5 east). {@code depth} counts layers (at least 1).
     */
    int[] miningArea(int face, int radius, int depth);
    /** The largest {radius, depth} not above the request whose dig the stored energy pays for; {0, 1} when none. */
    int[] affordableArea(long stored, int radius, int depth, long costPerBlock);
    /** Area digs skip unbreakable blocks and blocks much harder than the target. */
    boolean skipAreaBlock(float targetHardness, float blockHardness);

    double attackDamage(double baseDamage, int attackDamageLevel, boolean powered);
    double maxAttackRadius(ToolType type, int tier, int attackAreaLevel);
    /** Minimum attack charge (0-1) for a sweep. */
    float sweepCharge();
    /** Damage dealt to a swept entity {@code distance} blocks from the target. */
    double sweepDamage(double damage, double distance, double radius);
    /** Next attack radius when cycling by key, in quarters of the maximum. */
    double cycleAttackRadius(double value, double max, boolean reverse);
    /** Next value of an integer setting cycled by key, wrapping from the maximum to {@code min}. */
    int cycle(int value, int min, int max);

    int enchantability(int tier);
    int treeHarvestLimit(int tier);
    /** Logs cut per tick while felling. */
    int treeFellRate(int tier);
    int treeConnectionRadius();
    /** Mob soul harvesting level of a weapon; zero for non-weapons. */
    int reaperLevel(ToolType type, int tier, int attackDamageLevel);

    // Spears (docs/next/gear.md section 3.5). Lunge levels: 0 off, 1-3, and 4 for an awakened draconic spear.
    /** Highest lunge setting of a spear: wyvern 1, draconic 3, or 4 once its lunge is awakened; 0 for other tiers. */
    int maxLungeLevel(int tier, boolean awakened);
    /** Food exhaustion one lunge costs. */
    float lungeExhaustion(int tier, int level);
    /** Lowest food level that still allows a lunge (creative players ignore it). */
    int lungeMinFood(int tier, int level);
    /** Horizontal push of a lunge along the look direction, blocks per tick. */
    double lungeImpulse(int level);
    /** Upward push added to a lunge, blocks per tick. */
    double lungeLift(int level);

    // Maces (docs/next/gear.md section 3.6).
    /** Fall distance above which a mace hit is a smash. */
    double smashThreshold();
    /** Bonus damage of a mace smash after a fall of {@code fallDistance} blocks; zero at or below the threshold. */
    double smashDamage(double fallDistance);
    /** Upward speed (blocks per tick) that lifts an entity {@code height} blocks under vanilla gravity and drag. */
    double launchSpeed(double height);
    /** Shock radius of a meteor slam after a dive of {@code fallDistance} blocks. */
    double meteorRadius(double fallDistance);
    /** Shock damage {@code distance} blocks from the impact of a meteor slam; zero beyond {@code radius}. */
    double meteorDamage(double fallDistance, double distance, double radius);
    /** Plasma orbs a meteor slam throws at nearby foes. */
    int meteorOrbs(double fallDistance);
    /** Burst damage of one meteor orb. */
    double orbDamage(double fallDistance);
}
