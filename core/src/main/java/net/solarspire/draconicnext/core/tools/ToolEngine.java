package net.solarspire.draconicnext.core.tools;

import net.solarspire.draconicnext.api.tools.*;
import java.math.BigInteger;
import java.util.EnumSet;
import java.util.Set;

/**
 * Reference tool and upgrade rules (docs/next/gear.md sections 1-3). Upgrade levels, capacity, dig speed, dig area and
 * the area hardness rule follow the 1.12.2 Draconic Evolution tools.
 */
public final class ToolEngine implements ToolRules {
    private static final int[] MAX_LEVEL = {2, 3, 3}, ENCHANTABILITY = {18, 22, 26};
    private static final int[] BASE_DIG_RADIUS = {0, 1, 2}, TREE_LIMIT = {256, 2048, 2048}, FELL_RATE = {6, 16, 24};
    private static final double[] BASE_SWEEP = {1.0, 1.5, 2.5};
    private static final BigInteger LONG_MAX = BigInteger.valueOf(Long.MAX_VALUE);

    /** {@code base * (1 + L(L+3)/4)}, saturating. The capacitors' capacity key. */
    public static long upgradedCapacity(long base, int level) {
        if (base < 0 || level < 0) throw new IllegalArgumentException("Invalid capacity");
        BigInteger value = BigInteger.valueOf(base).multiply(BigInteger.valueOf(4L + (long) level * (level + 3))).shiftRight(2);
        return value.compareTo(LONG_MAX) >= 0 ? Long.MAX_VALUE : value.longValue();
    }
    /** Tools, bows and armor: level {@code L > 0} multiplies the base by {@code 2^(L+1)} (x4, x8, x16, x32), saturating. */
    public static long gearCapacity(long base, int level) {
        if (base < 0 || level < 0) throw new IllegalArgumentException("Invalid capacity");
        if (level == 0) return base;
        BigInteger value = BigInteger.valueOf(base).shiftLeft(Math.min(level, 62) + 1);
        return value.compareTo(LONG_MAX) >= 0 ? Long.MAX_VALUE : value.longValue();
    }

    @Override public Set<ToolUpgrade> validUpgrades(ToolType type) {
        Set<ToolUpgrade> upgrades = EnumSet.of(ToolUpgrade.RF_CAPACITY);
        if (type.mining()) { upgrades.add(ToolUpgrade.DIG_SPEED); upgrades.add(ToolUpgrade.DIG_AOE); }
        if (type.weapon()) upgrades.add(ToolUpgrade.ATTACK_DAMAGE);
        if (type.sweeps()) upgrades.add(ToolUpgrade.ATTACK_AOE);
        if (type == ToolType.HOE) upgrades.add(ToolUpgrade.DIG_AOE);
        return upgrades;
    }
    @Override public int maxUpgradeLevel(int tier) { return MAX_LEVEL[checkTier(tier)]; }
    /** Like the original gear, every valid upgrade can reach the tier cap: there is no shared budget. */
    @Override public int upgradeBudget(int tier) { checkTier(tier); return -1; }
    @Override public int upgradePoints(int level) {
        if (level < 0) throw new IllegalArgumentException("Negative upgrade level");
        return level * (level + 1) / 2;
    }
    @Override public UpgradeCheck checkUpgrade(boolean valid, int maxLevel, int currentLevel, int targetLevel, int pointsUsed, int budget) {
        if (!valid) return UpgradeCheck.NOT_APPLICABLE;
        if (targetLevel > maxLevel) return UpgradeCheck.LEVEL_TOO_HIGH;
        if (currentLevel >= targetLevel) return UpgradeCheck.ALREADY_APPLIED;
        if (currentLevel != targetLevel - 1) return UpgradeCheck.PREVIOUS_REQUIRED;
        if (budget >= 0 && pointsUsed - upgradePoints(currentLevel) + upgradePoints(targetLevel) > budget) return UpgradeCheck.NO_CAPACITY;
        return UpgradeCheck.OK;
    }
    @Override public long capacity(long baseCapacity, int level) { return gearCapacity(baseCapacity, level); }

    /** {@code base * (L + 1) * slider}; an unpowered tool is no better than a hand. */
    @Override public float miningSpeed(double baseSpeed, int level, int speedPercent, boolean powered) {
        if (!powered) return 1F;
        return (float) (baseSpeed * (Math.max(0, level) + 1) * Math.clamp(speedPercent, 1, 100) / 100D);
    }
    @Override public int maxDigRadius(int tier, int level) { return BASE_DIG_RADIUS[checkTier(tier)] + Math.max(0, level); }
    /** Wyvern tools dig one layer; higher tiers reach {@code 2r + 1} layers behind the face ({@code r} the radius limit). */
    @Override public int maxDigDepth(int tier, int level) { return checkTier(tier) == 0 ? 1 : 2 * maxDigRadius(tier, level) + 2; }
    @Override public int[] miningArea(int face, int radius, int depth) {
        if (face < 0 || face > 5 || radius < 0 || depth < 1) throw new IllegalArgumentException("Invalid mining area");
        int back = depth - 1;
        // Side faces raise the box so it reaches one block below the target and the rest above it.
        int lift = face >= 2 && radius > 0 ? radius - 1 : 0;
        return switch (face) {
            case 0 -> new int[]{-radius, 0, -radius, radius, back, radius};
            case 1 -> new int[]{-radius, -back, -radius, radius, 0, radius};
            case 2 -> new int[]{-radius, lift - radius, 0, radius, lift + radius, back};
            case 3 -> new int[]{-radius, lift - radius, -back, radius, lift + radius, 0};
            case 4 -> new int[]{0, lift - radius, -radius, back, lift + radius, radius};
            default -> new int[]{-back, lift - radius, -radius, 0, lift + radius, radius};
        };
    }
    @Override public int[] affordableArea(long stored, int radius, int depth, long costPerBlock) {
        if (radius < 0 || depth < 1 || costPerBlock < 0) throw new IllegalArgumentException("Invalid area request");
        for (int r = radius; r >= 0; r--) if (affordable(stored, r, depth, costPerBlock)) return new int[]{r, depth};
        for (int d = depth - 1; d >= 1; d--) if (affordable(stored, 0, d, costPerBlock)) return new int[]{0, d};
        return new int[]{0, 1};
    }
    private static boolean affordable(long stored, int radius, int depth, long costPerBlock) {
        long side = 2L * radius + 1;
        return BigInteger.valueOf(side * side * depth).multiply(BigInteger.valueOf(costPerBlock)).compareTo(BigInteger.valueOf(stored)) <= 0;
    }
    /** Skips unbreakable blocks and blocks more than ten times harder than the target. */
    @Override public boolean skipAreaBlock(float targetHardness, float blockHardness) {
        return blockHardness < 0 || blockHardness > Math.max(0, targetHardness) * 10;
    }

    @Override public double attackDamage(double baseDamage, int level, boolean powered) {
        if (!powered) return baseDamage * 0.25;
        int l = Math.max(0, level);
        return baseDamage * (1 + 0.15 * l) + 2 * l;
    }
    @Override public double maxAttackRadius(ToolType type, int tier, int level) {
        checkTier(tier);
        return type.sweeps() ? BASE_SWEEP[tier] + 1.25 * Math.max(0, level) : 0;
    }
    @Override public float sweepCharge() { return 0.9F; }
    @Override public double sweepDamage(double damage, double distance, double radius) {
        if (radius <= 0) return 0;
        return damage * (1 - 0.5 * Math.clamp(distance / radius, 0, 1));
    }
    @Override public double cycleAttackRadius(double value, double max, boolean reverse) {
        if (max <= 0) return 0;
        double step = max / 4, epsilon = step / 100;
        if (reverse) return value - step < -epsilon ? max : Math.max(0, value - step);
        return value + step > max + epsilon ? 0 : Math.min(max, value + step);
    }
    @Override public int cycle(int value, int min, int max) { return value < min || value >= max ? min : value + 1; }

    @Override public int enchantability(int tier) { return ENCHANTABILITY[checkTier(tier)]; }
    @Override public int treeHarvestLimit(int tier) { return TREE_LIMIT[checkTier(tier)]; }
    @Override public int treeFellRate(int tier) { return FELL_RATE[checkTier(tier)]; }
    @Override public int treeConnectionRadius() { return 1; }
    @Override public int reaperLevel(ToolType type, int tier, int level) {
        checkTier(tier);
        return type.weapon() ? tier + 1 + (level >= 3 ? 1 : 0) : 0;
    }

    // Lunge: wyvern spears lunge once per jab at vanilla's full hunger; draconic spears pick I-III for a seventh of it,
    // and an awakened one reaches IV, a far leap that costs the full price again.
    @Override public int maxLungeLevel(int tier, boolean awakened) {
        return switch (checkTier(tier)) { case 0 -> 1; case 1 -> awakened ? 4 : 3; default -> 0; };
    }
    @Override public float lungeExhaustion(int tier, int level) {
        checkTier(tier);
        if (level <= 0) return 0;
        return tier == 0 || level >= 4 ? 4F * level : 0.6F * level;
    }
    @Override public int lungeMinFood(int tier, int level) { checkTier(tier); return tier == 0 || level >= 4 ? 7 : 1; }
    @Override public double lungeImpulse(int level) {
        if (level <= 0) return 0;
        return level >= 4 ? 2.4 : 0.05 + 0.45 * level;
    }
    @Override public double lungeLift(int level) { return level >= 4 ? 0.32 : 0; }

    // Smash: 5 per block to 4 blocks, 2.5 per block to 12, then 1.25 per block, capped at 160.
    @Override public double smashThreshold() { return 1.5; }
    @Override public double smashDamage(double fall) {
        if (!(fall > smashThreshold())) return 0;
        double damage = fall <= 4 ? 5 * fall : fall <= 12 ? 20 + 2.5 * (fall - 4) : 40 + 1.25 * (fall - 12);
        return Math.min(160, damage);
    }
    /** Smallest speed whose simulated rise ({@code v = (v - 0.08) * 0.98} a tick) reaches {@code height}. */
    @Override public double launchSpeed(double height) {
        if (!(height > 0)) return 0;
        double low = 0, high = 6;
        for (int i = 0; i < 40; i++) {
            double mid = (low + high) / 2;
            if (rise(mid) >= height) high = mid; else low = mid;
        }
        return high;
    }
    private static double rise(double speed) {
        double y = 0;
        for (double v = speed; v > 0; v = (v - 0.08) * 0.98) y += v;
        return y;
    }
    @Override public double meteorRadius(double fall) { return Math.clamp(3 + Math.max(0, fall) / 5, 3, 12); }
    /** {@code 8 + 0.6 * smash(fall)} at the impact, falling to 40 % at the edge. */
    @Override public double meteorDamage(double fall, double distance, double radius) {
        if (radius <= 0 || distance > radius) return 0;
        return (8 + 0.6 * smashDamage(fall)) * (1 - 0.6 * Math.clamp(distance / radius, 0, 1));
    }
    @Override public int meteorOrbs(double fall) { return Math.clamp(3 + (int) (Math.max(0, fall) / 4), 3, 12); }
    @Override public double orbDamage(double fall) { return Math.min(30, 6 + Math.max(0, fall) / 2); }

    private static int checkTier(int tier) {
        if (tier < 0 || tier > 2) throw new IllegalArgumentException("Invalid tool tier");
        return tier;
    }
}
