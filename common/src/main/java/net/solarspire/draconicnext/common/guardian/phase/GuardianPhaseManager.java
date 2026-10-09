package net.solarspire.draconicnext.common.guardian.phase;

import net.solarspire.draconicnext.api.guardian.GuardianPhase;
import net.solarspire.draconicnext.common.guardian.DraconicGuardian;

/** Lazily creates one instance per phase for a single guardian and runs the transitions. */
public final class GuardianPhaseManager {
    private final DraconicGuardian guardian;
    private final GuardianPhaseInstance[] phases = new GuardianPhaseInstance[GuardianPhase.values().length];
    private GuardianPhaseInstance current;

    public GuardianPhaseManager(DraconicGuardian guardian) {
        this.guardian = guardian;
        set(GuardianPhase.IDLE);
    }

    public GuardianPhaseInstance current() { return current; }

    public GuardianPhase currentType() { return current.type(); }

    /** Switches phase (no-op when already in it). Attacks start their planner cooldown here, server side. */
    @SuppressWarnings("unchecked")
    public <T extends GuardianPhaseInstance> T set(GuardianPhase type) {
        if (current != null && current.type() == type) return (T) current;
        if (current != null) current.end();
        current = get(type);
        guardian.onPhaseChanged(type);
        if (type.attack() && !guardian.level().isClientSide()) guardian.controller().attackStarted(type);
        current.init();
        return (T) current;
    }

    @SuppressWarnings("unchecked")
    public <T extends GuardianPhaseInstance> T get(GuardianPhase type) {
        int id = type.ordinal();
        if (phases[id] == null) phases[id] = create(type);
        return (T) phases[id];
    }

    public void globalServerTick() {
        for (GuardianPhaseInstance phase : phases) if (phase != null) phase.globalServerTick();
    }

    private GuardianPhaseInstance create(GuardianPhase type) {
        return switch (type) {
            case IDLE -> new IdlePhase(guardian);
            case CIRCLE -> new CirclePhase(guardian);
            case STRAFE -> new StrafePhase(guardian);
            case DIVE -> new DivePhase(guardian);
            case BARRAGE -> new BarragePhase(guardian);
            case ASCEND -> new AscendPhase(guardian);
            case SIPHON_LASER -> new SiphonLaserPhase(guardian);
            case STORM -> new StormPhase(guardian);
            case CONCLAVE -> new ConclavePhase(guardian);
            case NOVA -> new NovaPhase(guardian);
            case DYING -> new DyingPhase(guardian);
        };
    }
}
