package net.solarspire.draconicnext.api.guardian;

/**
 * Per-guardian decision and damage state (docs/next/guardian.md sections 1.2, 1.5, 1.6): fight size, fury, milestones,
 * attack cooldowns, the idle timer, the burst limiter, exposure and the aegis pipeline. Owns no world references.
 */
public interface GuardianController {
    GuardianSettings settings();

    /** Once per server tick with the number of engaged players; advances every timer. */
    void observe(int engagedPlayers);

    /** Largest recent number of engaged players (1..8). */
    int fightSize();

    /** Fight-size factor {@code 1 + playerScaling * (fightSize - 1)}. */
    float scale();

    /** Maximum aegis at the current fight size. */
    float maxShield();

    /** The aegis the living crystals lock in place: damage can't strip it below this. */
    float wardFloor(int aliveCrystals, int totalCrystals);

    /** 0..1: how aggressive the planner is. */
    float fury();

    /** True for a while after a charged attack: the guardian takes extra damage. */
    boolean exposed();

    /** One planning tick while circling. */
    AttackDecision plan(PlanningContext context);

    /** The world adapter actually started {@code attack} (cooldowns begin here). */
    void attackStarted(GuardianPhase attack);

    /** {@code attack} ended; {@code success} false when it lost its target or timed out. */
    void attackFinished(GuardianPhase attack, boolean success);

    /** A guardian crystal was destroyed; {@code vendetta} marks the responsible player as the next target. */
    void crystalDestroyed(boolean vendetta);

    /** Applies a hit to the aegis, then health. {@code weakSpot} is a head or neck hit. */
    ShieldHit absorb(float damage, float shield, int aliveCrystals, int totalCrystals, boolean weakSpot);

    /** Aegis after one tick of crystal-fed regeneration. */
    float regenerate(float shield, int aliveCrystals, int totalCrystals);

    /** Aegis after the backlash of one destroyed crystal. */
    float backlash(float shield, int totalCrystals);

    /** Rolled when the siphon laser starts firing: how long the beam lasts, in ticks. */
    int rollLaserDuration();

    GuardianMemory memory();

    void restore(GuardianMemory memory);
}
