package net.solarspire.draconicnext.api.guardian;

/** Soundtrack stage pushed to players tracking a fight (docs/next/guardian.md section 1.7). Sent by ordinal. */
public enum MusicStage {
    NONE(null, 0),
    SPAWNING("incantation", 8661),
    SHIELDED("eyes_in_the_void", 5282),
    UNSHIELDED("goliath", 7631),
    DYING("unraveling", 8881),
    DYING_DEVOURER("balefire", 6799);

    private static final MusicStage[] VALUES = values();
    private final String track;
    private final int durationTicks;

    MusicStage(String track, int durationTicks) {
        this.track = track;
        this.durationTicks = durationTicks;
    }

    /** Guardian track name ({@code guardian_<track>} sound event), or null for silence. */
    public String track() { return track; }

    /** OGG duration rounded up to ticks. */
    public int durationTicks() { return durationTicks; }

    public boolean dying() { return this == DYING || this == DYING_DEVOURER; }

    public static MusicStage byId(int id) {
        return id >= 0 && id < VALUES.length ? VALUES[id] : NONE;
    }
}
