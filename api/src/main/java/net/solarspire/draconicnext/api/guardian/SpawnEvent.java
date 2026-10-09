package net.solarspire.draconicnext.api.guardian;

/**
 * World effect requested by a {@link GuardianSpawnSequence} tick.
 *
 * @param type         event kind.
 * @param crystalIndex index into {@link GuardianRules#crystalOffsets()} for {@link Type#RAISE_CRYSTAL}, otherwise -1.
 */
public record SpawnEvent(Type type, int crystalIndex) {
    public enum Type {
        /** Growl high above the island. */
        GROWL_SKY,
        /** Growl at the summoning point. */
        GROWL_SUMMON,
        /** Raise the obelisk and place a protected crystal beaming at the summoning point. */
        RAISE_CRYSTAL,
        /** Spawn the guardian; the sequence is finished. */
        SUMMON_GUARDIAN,
        /** Make crystals vulnerable and stop their beams. */
        RELEASE_CRYSTALS
    }

    public static SpawnEvent of(Type type) { return new SpawnEvent(type, -1); }
}
