package net.solarspire.draconicnext.api.guardian;

/**
 * How a guardian crystal's ward reacts to a hit.
 *
 * @param modifier fraction of the damage applied to the ward.
 * @param fracture whether the hit fractures the ward (opening it to full player damage for a while).
 */
public record CrystalHit(float modifier, boolean fracture) {
    /** Who dealt the damage. */
    public enum Source {
        /** The guardian itself or one of its bolts/laser. */
        GUARDIAN,
        /** Chaotic-tier weapons. */
        CHAOTIC,
        OTHER
    }
}
