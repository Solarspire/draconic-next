package net.solarspire.draconicnext.api.guardian;

/** Guardian summoning stages (docs/next/guardian.md section 1.1). Saved by name. */
public enum SpawnStage {
    DORMANT,
    AWAKENING,
    RAISING,
    CONVERGING;

    /** Null for unknown names (callers restart such sequences at {@link #DORMANT}). */
    public static SpawnStage byName(String name) {
        for (SpawnStage stage : values()) if (stage.name().equals(name)) return stage;
        return null;
    }
}
