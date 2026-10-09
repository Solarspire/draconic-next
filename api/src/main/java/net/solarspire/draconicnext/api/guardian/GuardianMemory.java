package net.solarspire.draconicnext.api.guardian;

/**
 * The part of a {@link GuardianController} that survives a reload.
 *
 * @param schema     {@link #SCHEMA}.
 * @param milestones bit set of milestones already fired.
 * @param fury       0..1.
 * @param fightSize  1..8.
 */
public record GuardianMemory(int schema, int milestones, float fury, int fightSize) {
    public static final int SCHEMA = 1;
    public static final GuardianMemory FRESH = new GuardianMemory(SCHEMA, 0, 0F, 1);

    /** Clamps malformed values instead of failing: old or edited saves must still load. */
    public GuardianMemory sanitized() {
        float f = Float.isFinite(fury) ? Math.max(0F, Math.min(1F, fury)) : 0F;
        return new GuardianMemory(SCHEMA, milestones & 0xFF, f, Math.max(1, Math.min(8, fightSize)));
    }
}
