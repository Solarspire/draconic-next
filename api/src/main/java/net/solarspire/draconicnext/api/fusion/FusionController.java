package net.solarspire.draconicnext.api.fusion;

/**
 * One fusion core's craft state machine (docs/next/fusion.md section 5). Owns no world references: the Minecraft adapter
 * reports the participating injectors' charges each tick and applies the returned drains.
 */
public interface FusionController {
    enum Phase { IDLE, CHARGING, FUSING, READY }

    /**
     * Result of one tick: the phase afterwards and the energy to remove from each injector this tick (same order as the
     * charges passed in; empty while idle).
     */
    record Step(Phase phase, long[] drain) {}

    /** Starts charging. Only valid while idle. */
    void start(FusionPlan plan);
    /** Energy injector {@code index} must hold before fusing can start. */
    long share(int index);
    /** Fusing duration in ticks of the active plan; 0 while idle. */
    int fusingTicks();
    /** Advances one server tick. {@code charges} holds each participating injector's current charge, in plan order. */
    Step tick(long[] charges);
    /** Progress of the current phase from 0 to 1: charged share while charging, elapsed time while fusing. */
    double progress(long[] charges);
    /** Cancels the craft in any phase. Energy already drained while fusing stays spent. */
    void abort();
    /** Called once after the adapter has atomically consumed the inputs and produced the output. Only valid when ready. */
    void complete();
    Phase phase();
    FusionPlan plan();
    FusionState snapshot();
    /** Restores a saved state; rejects states inconsistent with the rules (for example ticks past the fusing time). */
    void restore(FusionState state);
}
