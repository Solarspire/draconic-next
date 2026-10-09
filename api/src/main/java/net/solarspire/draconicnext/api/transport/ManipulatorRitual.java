package net.solarspire.draconicnext.api.transport;

/**
 * Deterministic Ender Energy Manipulator ritual (docs/next/transport.md section 4). The adapter reports what it sees
 * once per tick and carries out the returned orders.
 */
public interface ManipulatorRitual {
    int SCHEMA = 1;

    enum Stage { ASCEND, BIND, HARVEST, SUMMON, RELEASE, FINISHED, FAILED }

    record State(Stage stage, int stageTicks, int souls, int soulTarget, int drain) {
        public static final State START = new State(Stage.ASCEND, 0, 0, 0, 0);
        public State {
            java.util.Objects.requireNonNull(stage);
            if (stageTicks < 0 || souls < 0 || soulTarget < 0 || drain < 0) throw new IllegalArgumentException("Invalid ritual state");
        }
    }

    /**
     * One tick of observation. {@code harvested} is the number of souls actually taken since the previous tick;
     * {@code endermenAround} counts endermen near the island centre, {@code endermenInReach} those close enough to harvest.
     */
    record Sight(boolean dragonAlive, int unshieldedCrystals, int missingCrystals, int endermenAround, int endermenInReach,
                 boolean dragonClose, int harvested) {}

    /**
     * Orders for this tick. {@code ascent} is the 0-1 progress of the opening glide; {@code harvest} the maximum souls to
     * take now; {@code extract} fires once on entering release; {@code abort} once on failure; {@code finished} when the
     * device should disappear.
     */
    record Orders(double ascent, boolean shieldCrystal, int spawnEndermen, int harvest, boolean callDragon, boolean extract,
                  boolean abort, boolean finished) {}

    Orders tick(Sight sight);
    State state();
}
