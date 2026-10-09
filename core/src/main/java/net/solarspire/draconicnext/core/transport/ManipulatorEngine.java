package net.solarspire.draconicnext.core.transport;

import net.solarspire.draconicnext.api.transport.ManipulatorRitual;

/** Ender Energy Manipulator ritual: ascend, bind crystals, harvest souls, summon the dragon, release the egg. */
final class ManipulatorEngine implements ManipulatorRitual {
    static final int ASCEND_TICKS = 60, BIND_INTERVAL = 8;
    static final int BASE_SOULS = 48, SOULS_PER_MISSING_CRYSTAL = 12;
    static final int SPAWN_INTERVAL = 20, SPAWN_BATCH = 3, CROWD = 10, HARVEST_INTERVAL = 10, HARVEST_BATCH = 2, HARVEST_LIMIT = 12_000;
    static final int DRAIN_TARGET = 640, DRAIN_CLOSE = 4, DRAIN_FAR = 1, RELEASE_TICKS = 40;
    private static final Orders IDLE = new Orders(1, false, 0, 0, false, false, false, false);
    private Stage stage;
    private int stageTicks, souls, soulTarget, drain;

    ManipulatorEngine(State saved) {
        State state = saved == null ? State.START : saved;
        stage = state.stage(); stageTicks = state.stageTicks(); souls = state.souls(); soulTarget = state.soulTarget(); drain = state.drain();
        // A ritual cannot resume in a terminal stage or in harvest without a target.
        if (stage == Stage.FINISHED || stage == Stage.FAILED || stage == Stage.HARVEST && soulTarget == 0) restart();
    }
    private void restart() { stage = Stage.ASCEND; stageTicks = souls = soulTarget = drain = 0; }
    private void enter(Stage next) { stage = next; stageTicks = 0; }

    private Orders fail() {
        enter(Stage.FAILED);
        return new Orders(1, false, 0, 0, false, false, true, true);
    }
    @Override public State state() { return new State(stage, stageTicks, souls, soulTarget, drain); }

    @Override public Orders tick(Sight sight) {
        if (stage == Stage.FINISHED || stage == Stage.FAILED) return new Orders(1, false, 0, 0, false, false, false, true);
        if (stage.ordinal() < Stage.RELEASE.ordinal() && !sight.dragonAlive()) return fail();
        int ticks = stageTicks++;
        return switch (stage) {
            case ASCEND -> {
                double ascent = Math.min(1, stageTicks / (double) ASCEND_TICKS);
                if (stageTicks >= ASCEND_TICKS) enter(Stage.BIND);
                yield new Orders(ascent, false, 0, 0, false, false, false, false);
            }
            case BIND -> {
                if (sight.unshieldedCrystals() <= 0) {
                    soulTarget = BASE_SOULS + SOULS_PER_MISSING_CRYSTAL * Math.max(0, sight.missingCrystals());
                    enter(Stage.HARVEST);
                    yield IDLE;
                }
                yield new Orders(1, ticks % BIND_INTERVAL == 0, 0, 0, false, false, false, false);
            }
            case HARVEST -> {
                souls += Math.max(0, sight.harvested());
                if (souls >= soulTarget) { enter(Stage.SUMMON); yield IDLE; }
                if (ticks >= HARVEST_LIMIT) yield fail();
                int spawn = ticks % SPAWN_INTERVAL == 0 && sight.endermenAround() < CROWD ? SPAWN_BATCH : 0;
                int harvest = ticks % HARVEST_INTERVAL == 0 ? Math.min(HARVEST_BATCH, Math.max(0, sight.endermenInReach())) : 0;
                yield new Orders(1, false, spawn, harvest, false, false, false, false);
            }
            case SUMMON -> {
                drain += sight.dragonClose() ? DRAIN_CLOSE : DRAIN_FAR;
                if (drain >= DRAIN_TARGET) {
                    enter(Stage.RELEASE);
                    stageTicks = 1;
                    yield new Orders(1, false, 0, 0, false, true, false, false);
                }
                yield new Orders(1, false, 0, 0, true, false, false, false);
            }
            case RELEASE -> {
                if (stageTicks >= RELEASE_TICKS) { enter(Stage.FINISHED); yield new Orders(1, false, 0, 0, false, false, false, true); }
                yield IDLE;
            }
            default -> IDLE;
        };
    }
}
