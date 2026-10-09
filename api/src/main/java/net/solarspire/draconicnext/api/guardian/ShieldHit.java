package net.solarspire.draconicnext.api.guardian;

/**
 * Outcome of {@link GuardianController#absorb}.
 *
 * @param shield       the new aegis value.
 * @param healthDamage damage to apply to health; zero unless the aegis was already down.
 * @param outcome      what the hit did.
 */
public record ShieldHit(float shield, float healthDamage, Outcome outcome) {
    public enum Outcome {
        /** No effect: the crystal ward held, the burst limiter was full or the hit was worthless. */
        DEFLECTED,
        /** The aegis absorbed it. */
        SHIELD,
        /** It reached health. */
        HEALTH
    }

    public boolean accepted() { return outcome != Outcome.DEFLECTED; }
}
