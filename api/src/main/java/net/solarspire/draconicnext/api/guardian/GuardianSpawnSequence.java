package net.solarspire.draconicnext.api.guardian;

import java.util.List;

/** The summoning sequence for one fight. Restorable from {@link #stage()} and {@link #ticks()}. */
public interface GuardianSpawnSequence {
    /** Current stage, or null once the guardian has been summoned. */
    SpawnStage stage();

    int ticks();

    void restore(SpawnStage stage, int ticks);

    /**
     * Advances one tick.
     *
     * @param playerInTrigger a tracked player is inside the summoning trigger ({@link GuardianRules#inSummonTrigger}).
     * @param crystalCount    number of crystal positions to raise.
     */
    List<SpawnEvent> tick(boolean playerInTrigger, int crystalCount);

    default boolean finished() { return stage() == null; }
}
