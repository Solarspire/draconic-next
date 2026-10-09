package net.solarspire.draconicnext.core.armor;

import net.solarspire.draconicnext.api.armor.ArmorRules;
import net.solarspire.draconicnext.core.tools.ToolEngine;
import java.math.BigInteger;

/**
 * Reference armor shield, movement and bow rules (docs/next/gear.md sections 4-5). Shield, movement and bow numbers follow
 * the 1.12.2 Draconic Evolution gear.
 */
public final class ArmorEngine implements ArmorRules {
    /** Share of the set's shield and of wyvern fire immunity per piece: boots, leggings, chestplate, helmet. */
    private static final float[] SHARE = {0.15F, 0.30F, 0.40F, 0.15F};
    /** Both bows shoot nearly true: a tenth of a vanilla bow's spread. */
    private static final float INACCURACY = 0.1F;
    private static final int DEFAULT_FLIGHT_LIMIT = 600, MAX_FLIGHT_LIMIT = 1200;
    /** A full recharge takes at least this many ticks (3 seconds). */
    private static final float RECHARGE_TICKS = 60;
    /** The jump boost adds {@code 0.135} jump velocity per 100 %; the player's base jump strength is 0.42. */
    private static final double JUMP_PER_PERCENT = 0.135 / 0.42 / 100;

    @Override public float pieceShieldCapacity(float setBase, int piece, int level) {
        if (piece < 0 || piece > 3 || !(setBase >= 0)) throw new IllegalArgumentException("Invalid shield piece");
        return setBase * SHARE[piece] * (Math.max(0, level) + 1);
    }
    @Override public float recoveryRate(double tierRecovery, int level) { return (float) (Math.max(0, tierRecovery) * (1 + Math.max(0, level))); }
    @Override public float rechargePoints(float maxPoints, float points, float entropy, long energy, long energyPerPoint) {
        float add = Math.min(maxPoints - points, maxPoints / RECHARGE_TICKS) * (1 - Math.clamp(entropy, 0F, 1F));
        if (energyPerPoint > 0) add = Math.min(add, Math.max(0, energy) / energyPerPoint);
        return Math.max(0, add);
    }
    /** The recovery rating is entropy percent per 100 ticks. */
    @Override public float entropyRecovery(float meanRecoveryRate) { return Math.max(0, meanRecoveryRate) / 10_000F; }
    @Override public ShieldHit absorb(float[] points, float entropy, float damage, boolean piercing) {
        if (!(damage >= 0) || !(entropy >= 0)) throw new IllegalArgumentException("Invalid shield hit");
        float newEntropy = Math.min(entropy, 1F);
        if (piercing) {
            damage *= 2;
            newEntropy = Math.min(1F, newEntropy + 0.03F);
        }
        newEntropy = Math.min(1F, newEntropy + (1 + damage / 20) / 100);
        float total = 0;
        for (float value : points) total += Math.max(0, value);
        float absorbed = 0;
        float[] result = new float[points.length];
        for (int i = 0; i < points.length; i++) {
            float value = Math.max(0, points[i]);
            float taken = total <= 0 ? 0 : Math.min(value, damage * value / total);
            result[i] = value - taken;
            absorbed += taken;
        }
        return new ShieldHit(result, absorbed, Math.max(0, damage - absorbed), newEntropy);
    }
    @Override public int shieldHitCooldown() { return 4; }
    @Override public float deathPreventionPoints() { return 500; }
    @Override public long energyCapacity(long base, int level) { return ToolEngine.gearCapacity(base, level); }
    /** Every draconic piece is fire proof on its own; wyvern pieces add up to immunity only as a full set. */
    @Override public float fireProtection(int tier, int piece) {
        if (piece < 0 || piece > 3) throw new IllegalArgumentException("Invalid armor piece");
        return checkTier(tier) >= 1 ? 1F : SHARE[piece];
    }
    @Override public int maxSpeedPercent(int tier, int level) { return maxBoost(tier, level); }
    @Override public int maxJumpPercent(int tier, int level) { return maxBoost(tier, level); }
    /** Wyvern 100 / 200 / 350 %, draconic 200 / 300 / 500 / 800 % by upgrade level. */
    private static int maxBoost(int tier, int level) {
        int l = Math.max(0, level);
        return checkTier(tier) == 0 ? 100 + 100 * l + 50 * Math.max(l - 1, 0)
                : 200 + 100 * l + 100 * Math.max(l - 1, 0) + 100 * Math.max(l - 2, 0);
    }
    @Override public int maxFlightPercent(int limit) { return Math.clamp(limit >= 0 ? limit : DEFAULT_FLIGHT_LIMIT, 0, MAX_FLIGHT_LIMIT); }
    @Override public double speedModifier(float percent) { return Math.max(0, percent) / 100D; }
    @Override public double jumpModifier(float percent) { return Math.max(0, percent) * JUMP_PER_PERCENT; }
    @Override public boolean negatesFall(float damage, float jumpPercent) { return jumpPercent > 0 && damage < 5 * jumpPercent / 100F; }
    @Override public float hillStepHeight() { return 1.0625F; }
    @Override public float flySpeed(float percent, double multiplier) {
        return (float) (0.05 + 0.05 * Math.max(0, percent) / 100D * Math.max(0, multiplier));
    }
    @Override public long[] emergencyDrain(long[] energy, long requirement) {
        if (requirement < 0) throw new IllegalArgumentException("Negative requirement");
        BigInteger total = BigInteger.ZERO;
        for (long value : energy) total = total.add(BigInteger.valueOf(Math.max(0, value)));
        if (total.signum() == 0 || total.compareTo(BigInteger.valueOf(requirement)) < 0) return null;
        long[] drain = new long[energy.length];
        long remaining = requirement;
        for (int i = 0; i < energy.length; i++) {
            long share = BigInteger.valueOf(Math.max(0, energy[i])).multiply(BigInteger.valueOf(requirement)).divide(total).longValue();
            drain[i] = Math.min(share, Math.max(0, energy[i]));
            remaining -= drain[i];
        }
        // Rounding leftovers come from whichever pieces still hold energy.
        for (int i = 0; i < energy.length && remaining > 0; i++) {
            long extra = Math.min(remaining, Math.max(0, energy[i]) - drain[i]);
            drain[i] += extra;
            remaining -= extra;
        }
        return drain;
    }

    /**
     * Base draw by tier (Wyvern 14, Draconic 10 ticks) shortened by draw speed, {@code base / (1 + L^3 / 4)}, at least one
     * tick: Wyvern 14 / 11 / 4 / 1, Draconic 10 / 8 / 3 / 1 for draw speed 0-3.
     */
    @Override public int bowDrawTicks(int tier, int level) {
        int base = checkTier(tier) == 0 ? 14 : 10;
        int l = Math.clamp(level, 0, 4);
        return Math.max(1, (int) (base / (1 + l * l * l * 0.25)));
    }
    @Override public double bowMaxDamage(BowStats stats, int tier, int level) {
        return stats.baseDamage() + stats.damagePerTier() * checkTier(tier) + stats.damagePerLevel() * Math.max(0, level);
    }
    @Override public int bowMaxSpeed(int tier, int level) { return 100 * (1 + checkTier(tier) + Math.max(0, level)); }
    @Override public float bowInaccuracy(int tier) { checkTier(tier); return INACCURACY; }
    @Override public float arrowVelocity(int speedPercent, int charge, int drawTicks) {
        float draw = Math.min((float) Math.max(0, charge) / Math.max(1, drawTicks), 1F);
        return draw < 0.1F ? 0F : (float) (3 * (1 + Math.max(0, speedPercent) / 100D) * draw);
    }
    @Override public float arrowDamage(double velocity, float baseDamage, boolean energyArrow) {
        int damage = (int) Math.ceil(Math.max(0, velocity) * Math.max(0, baseDamage) - 1e-4);
        // Energy arrows add 10 %, rounded down to whole points.
        return energyArrow ? (int) (damage * 1.1F) : damage;
    }
    @Override public long bowEnergyCost(float baseDamage, int speedPercent, float explosion, float shock, boolean energyArrow) {
        double speed = 2 + Math.max(0, speedPercent) / 100D;
        double cost = 80 * (1 + Math.max(0, baseDamage)) * speed * speed * speed;
        cost *= 1 + 20 * Math.max(0, explosion);
        cost *= 1 + 10 * Math.max(0, shock);
        if (energyArrow) cost *= 30;
        return cost >= Long.MAX_VALUE ? Long.MAX_VALUE : (long) cost;
    }
    @Override public double shockRadius(float power) { return 1.5 * (5 + Math.max(0, power)); }
    @Override public float shockDamage(float power, double distance) {
        double ratio = distance / shockRadius(power);
        return power <= 0 || ratio >= 1 ? 0 : (float) (40 * power * (1 - ratio));
    }
    @Override public float zoomFov(float fov, int zoomPercent) {
        return Math.max(0.1F, Math.min(fov, 1.5F) - (10 + Math.max(0, zoomPercent)) / 605F);
    }
    private static int checkTier(int tier) {
        if (tier < 0 || tier > 1) throw new IllegalArgumentException("Invalid armor tier");
        return tier;
    }
}
