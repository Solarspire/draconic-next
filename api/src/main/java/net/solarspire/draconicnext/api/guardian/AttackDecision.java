package net.solarspire.draconicnext.api.guardian;

/**
 * Result of one planning tick.
 *
 * @param phase  the attack to start, or null to keep circling.
 * @param target how the world adapter should pick the attack's player target.
 */
public record AttackDecision(GuardianPhase phase, Target target) {
    public enum Target {
        /** The attack needs no player target. */
        NONE,
        /** Any valid target (the adapter prefers recent attackers). */
        ANY,
        /** The player who last destroyed a crystal near the guardian. */
        VENDETTA
    }

    public static final AttackDecision NONE = new AttackDecision(null, Target.NONE);

    public static AttackDecision of(GuardianPhase phase) {
        return new AttackDecision(phase, phase.targeted() ? Target.ANY : Target.NONE);
    }

    public boolean attacks() { return phase != null; }
}
