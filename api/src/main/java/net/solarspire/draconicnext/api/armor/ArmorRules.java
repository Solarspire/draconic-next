package net.solarspire.draconicnext.api.armor;

/**
 * Wyvern/Draconic armor shields, movement abilities and bow formulas (docs/next/gear.md), following the 1.12.2 Draconic
 * Evolution gear. Armor pieces are indexed 0 boots, 1 leggings, 2 chestplate, 3 helmet; tiers are 0 Wyvern and 1 Draconic.
 */
public interface ArmorRules {
    /**
     * Result of a hit against the shield: new per-piece points, the damage the shield took, the damage that continues to
     * vanilla handling (what the shield could not hold) and the new entropy (0-1).
     */
    record ShieldHit(float[] points, float absorbed, float passed, float entropy) {}
    /** Configurable bow balance. */
    record BowStats(double baseDamage, double damagePerTier, double damagePerLevel) {
        public BowStats {
            if (!(baseDamage >= 0) || !(damagePerTier >= 0) || !(damagePerLevel >= 0)) throw new IllegalArgumentException("Invalid bow stats");
        }
    }

    /** Shield points of one piece; {@code setBase} is the full set's base capacity. */
    float pieceShieldCapacity(float setBase, int piece, int capacityLevel);
    /** Entropy recovery rating of one piece; {@code tierRecovery} is the tier's configured base. */
    float recoveryRate(double tierRecovery, int recoveryLevel);
    /**
     * Shield points the whole set regains this tick, before any are spread over the pieces: limited by the missing points,
     * slowed by {@code entropy} (0-1) and limited by the set's {@code energy}.
     */
    float rechargePoints(float maxPoints, float points, float entropy, long energy, long energyPerPoint);
    /** Entropy (0-1) the set sheds per tick for the pieces' mean recovery rating. */
    float entropyRecovery(float meanRecoveryRate);
    /**
     * Spread {@code damage} over the pieces in proportion to their points; each piece holds what it can. {@code piercing}
     * hits (another player's unblockable attack) count double and add extra entropy.
     */
    ShieldHit absorb(float[] points, float entropy, float damage, boolean piercing);
    /** Ticks after an absorbed hit during which further hits are ignored. */
    int shieldHitCooldown();
    /** A shield holding more than this many points keeps its wearer alive through a lethal hit. */
    float deathPreventionPoints();
    /** Energy capacity of a piece after capacity upgrades. */
    long energyCapacity(long base, int capacityLevel);
    /** Share of fire immunity one piece gives; a summed share of 1 or more is immunity. */
    float fireProtection(int tier, int piece);
    int maxSpeedPercent(int tier, int moveSpeedLevel);
    int maxJumpPercent(int tier, int jumpLevel);
    /** Upper bound of the flight speed slider; {@code limit} below zero means the default. */
    int maxFlightPercent(int limit);
    /** Movement speed attribute multiplier (ADD_MULTIPLIED_BASE) for a speed setting. */
    double speedModifier(float percent);
    /** Jump strength attribute multiplier (ADD_MULTIPLIED_BASE) for a jump setting. */
    double jumpModifier(float percent);
    /** Whether the boots cancel a fall dealing {@code damage}. */
    boolean negatesFall(float damage, float jumpPercent);
    /** Step height of the draconic boots' hill step. */
    float hillStepHeight();
    /** Creative fly speed for a flight speed setting. */
    float flySpeed(float percent, double flightSpeedMultiplier);
    /** Energy drained per piece by the last stand, or null when the set lacks {@code requirement} energy. */
    long[] emergencyDrain(long[] energy, long requirement);

    /** Ticks from nocking to a full draw. */
    int bowDrawTicks(int tier, int drawLevel);
    double bowMaxDamage(BowStats stats, int tier, int damageLevel);
    int bowMaxSpeed(int tier, int speedLevel);
    float bowInaccuracy(int tier);
    /** Launch speed for a draw of {@code charge} ticks, or zero when the draw is too short to fire. */
    float arrowVelocity(int speedPercent, int charge, int drawTicks);
    /** Damage of an arrow hitting at {@code velocity} blocks per tick. */
    float arrowDamage(double velocity, float baseDamage, boolean energyArrow);
    /** Energy per shot; paid in full whatever the draw. */
    long bowEnergyCost(float baseDamage, int speedPercent, float explosion, float shock, boolean energyArrow);
    double shockRadius(float power);
    /** Shock wave damage at {@code distance} blocks from the impact; zero outside the radius. */
    float shockDamage(float power, double distance);
    /** Field of view modifier while drawing with {@code zoomPercent} magnification, given the unzoomed modifier. */
    float zoomFov(float fov, int zoomPercent);
}
