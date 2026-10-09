package net.solarspire.draconicnext.api.guardian;

/**
 * World observations the planner needs for one tick.
 *
 * @param playersNearGuardian   valid targets within 36 blocks of the guardian (strafe trigger).
 * @param playersOnArenaFloor   valid targets standing within 28 blocks of the arena centre (nova trigger).
 * @param nearestTargetDistance distance to the nearest valid target, or a negative value when there is none.
 * @param vendettaDistance      distance to the marked vendetta player, or a negative value when there is none.
 * @param hasArena              the guardian belongs to a fight with a known arena origin.
 * @param shieldFraction        current aegis over its maximum.
 * @param healthFraction        current health over its maximum.
 * @param aliveCrystals         living guardian crystals.
 * @param totalCrystals         crystals the fight started with, or 0 while not yet counted.
 */
public record PlanningContext(int playersNearGuardian, int playersOnArenaFloor, double nearestTargetDistance, double vendettaDistance,
        boolean hasArena, float shieldFraction, float healthFraction, int aliveCrystals, int totalCrystals) {
    public boolean hasTargets() { return nearestTargetDistance >= 0; }

    public int destroyedCrystals() { return Math.max(0, totalCrystals - aliveCrystals); }
}
