package net.solarspire.draconicnext.api.guardian;

import java.util.List;

/** Stateless fight rules (docs/next/guardian.md): arena geometry, music, crystal wards, bolt, laser and attack sizing. */
public interface GuardianRules {
    /** Arena-relative block offset. */
    record Offset(int x, int y, int z) {}

    /** Arena-relative point. */
    record Point(double x, double y, double z) {}

    /** Guardian crystal positions relative to the arena origin, in raising order (sorted by angle). */
    List<Offset> crystalOffsets();

    /** Where the guardian is summoned. */
    Offset summonOffset();

    /** Launch point of the high charged attacks. */
    Offset launchOffset();

    /** Launch point of the nova (low over the arena). */
    Offset novaOffset();

    /** Whether a player at this offset from the arena origin starts the summoning. */
    boolean inSummonTrigger(double dx, double dy, double dz);

    /** Horizontal radius of the summoning trigger, for messages. */
    int summonTriggerRadius();

    /** Players within this distance of the arena origin are tracked by the fight. */
    double trackingRange();

    /** Planner targets must be within this distance of the arena origin. */
    double targetRange();

    /**
     * Patrol orbit point at {@code angle} (radians), relative to the arena origin.
     *
     * @param wave per-guardian phase of the altitude wave.
     * @param bare true once every crystal is gone (tighter, lower orbit).
     */
    Point orbitPoint(double angle, double wave, boolean bare);

    /** Bolt explosions this high above the origin may break blocks. */
    int boltGriefHeight();

    MusicStage musicStage(boolean killed, boolean dying, boolean devourerDeath, SpawnStage spawnStage, boolean guardianPresent, float shieldFraction,
            int aliveCrystals);

    CrystalHit crystalHit(GuardianSettings settings, CrystalHit.Source source, boolean fractured);

    /** Crystal ward capacity at a fight-size factor. */
    float crystalWardMax(GuardianSettings settings, float scale);

    /** Crystal ward after one tick of regeneration; {@code quietTicks} counts ticks since it was last hit. */
    float regenerateCrystalWard(float ward, float max, int quietTicks, boolean fractured);

    /**
     * Bolt splash damage at {@code distance} from the detonation, or zero outside {@code radius}; {@code power} is the
     * bolt's power (15 for the guardian's bolts) and {@code exposure} (0..1) how much of the target the blast can see.
     */
    float boltDamage(double distance, double radius, double power, double exposure);

    /** Laser heat (0..1) after it has fired for {@code beamTicks}. */
    float laserHeat(int beamTicks);

    /** Laser damage per tick at a heat. */
    float laserDamage(float heat);

    /** How fast the laser focus chases its target (blocks per tick). */
    double laserTrackSpeed(int beamTicks);

    /** Ticks the focus must stay on one player before it lances. */
    int laserLanceTicks();

    /** Lance damage as a fraction of the struck player's maximum health. */
    float laserLanceFraction();

    int stormVolleys(int fightSize);

    /** Charge ticks before volley {@code volley} (0 based). */
    int stormRecharge(int volley);

    int conclaveWithers(int fightSize);

    /** Radius of a nova ring {@code ticks} after it was released. */
    double novaRingRadius(float ticks);

    double novaMaxRadius();

    float novaDamage();
}
