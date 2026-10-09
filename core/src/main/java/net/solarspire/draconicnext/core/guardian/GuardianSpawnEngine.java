package net.solarspire.draconicnext.core.guardian;

import net.solarspire.draconicnext.api.guardian.GuardianSpawnSequence;
import net.solarspire.draconicnext.api.guardian.SpawnEvent;
import net.solarspire.draconicnext.api.guardian.SpawnStage;
import java.util.List;

/**
 * Summoning (docs/next/guardian.md section 1.1): dormant until a player enters the trigger, 100 ticks of awakening
 * growls, crystals raised on an accelerating schedule, then 60 ticks of converging beams before the guardian appears.
 */
public final class GuardianSpawnEngine implements GuardianSpawnSequence {
    static final int TRIGGER_CHECK = 10;
    static final int AWAKENING = 100;
    static final int[] AWAKENING_GROWLS = {0, 35, 60, 80};
    static final int CONVERGING = 60;
    static final int[] CONVERGING_GROWLS = {0, 45};

    private SpawnStage stage = SpawnStage.DORMANT;
    private int ticks;

    @Override public SpawnStage stage() { return stage; }
    @Override public int ticks() { return ticks; }

    @Override
    public void restore(SpawnStage stage, int ticks) {
        this.stage = stage;
        this.ticks = Math.max(0, ticks);
    }

    /** Ticks between raising crystal {@code index} and the next one: 14, shrinking by one every two crystals, at least 4. */
    static int raiseGap(int index) {
        return Math.max(4, 14 - index / 2);
    }

    /** Raising tick of crystal {@code index}. */
    static int raiseTick(int index) {
        int tick = 0;
        for (int i = 0; i < index; i++) tick += raiseGap(i);
        return tick;
    }

    private void advance(SpawnStage next) {
        stage = next;
        ticks = 0;
    }

    private static boolean contains(int[] values, int value) {
        for (int v : values) if (v == value) return true;
        return false;
    }

    @Override
    public List<SpawnEvent> tick(boolean playerInTrigger, int crystalCount) {
        if (stage == null) return List.of();
        int now = ticks++;
        switch (stage) {
            case DORMANT -> {
                if (now % TRIGGER_CHECK == 0 && playerInTrigger) advance(SpawnStage.AWAKENING);
                return List.of();
            }
            case AWAKENING -> {
                if (now >= AWAKENING) {
                    advance(SpawnStage.RAISING);
                    return List.of();
                }
                return contains(AWAKENING_GROWLS, now) ? List.of(SpawnEvent.of(SpawnEvent.Type.GROWL_SKY)) : List.of();
            }
            case RAISING -> {
                for (int index = 0; index < crystalCount; index++) {
                    int at = raiseTick(index);
                    if (at == now) return List.of(new SpawnEvent(SpawnEvent.Type.RAISE_CRYSTAL, index));
                    if (at > now) return List.of();
                }
                // Every crystal is up once the schedule has passed the last one.
                advance(SpawnStage.CONVERGING);
                return List.of();
            }
            case CONVERGING -> {
                if (now >= CONVERGING) {
                    stage = null;
                    ticks = 0;
                    return List.of(SpawnEvent.of(SpawnEvent.Type.SUMMON_GUARDIAN), SpawnEvent.of(SpawnEvent.Type.RELEASE_CRYSTALS));
                }
                return contains(CONVERGING_GROWLS, now) ? List.of(SpawnEvent.of(SpawnEvent.Type.GROWL_SUMMON)) : List.of();
            }
        }
        return List.of();
    }
}
