package net.solarspire.draconicnext.core.guardian;

import net.solarspire.draconicnext.api.guardian.CrystalHit;
import net.solarspire.draconicnext.api.guardian.GuardianRules;
import net.solarspire.draconicnext.api.guardian.GuardianSettings;
import net.solarspire.draconicnext.api.guardian.MusicStage;
import net.solarspire.draconicnext.api.guardian.SpawnStage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Reference fight rules of docs/next/guardian.md. */
public final class GuardianRulesEngine implements GuardianRules {
    static final int INNER_COUNT = 6, INNER_RADIUS = 38, INNER_HEIGHT = 28;
    static final int OUTER_COUNT = 12, OUTER_RADIUS = 86, OUTER_HEIGHT = 40;
    static final int TRIGGER_RADIUS = 28, TRIGGER_HEIGHT = 24;

    private final List<Offset> crystals;

    public GuardianRulesEngine() {
        List<Offset> list = new ArrayList<>();
        ring(list, INNER_COUNT, INNER_RADIUS, INNER_HEIGHT, 0D);
        ring(list, OUTER_COUNT, OUTER_RADIUS, OUTER_HEIGHT, 0.5D);
        // Raised in angular order so the summoning sweeps round the island; inner before outer on equal angles.
        list.sort(Comparator.comparingDouble((Offset o) -> angle(o)).thenComparingInt(o -> o.x() * o.x() + o.z() * o.z()));
        crystals = Collections.unmodifiableList(list);
    }

    private static void ring(List<Offset> list, int count, int radius, int height, double offsetSteps) {
        for (int i = 0; i < count; i++) {
            double angle = (i + offsetSteps) * Math.PI * 2D / count;
            list.add(new Offset((int) Math.round(Math.cos(angle) * radius), height, (int) Math.round(Math.sin(angle) * radius)));
        }
    }

    private static double angle(Offset offset) {
        double angle = Math.atan2(offset.z(), offset.x());
        return angle < 0 ? angle + Math.PI * 2D : angle;
    }

    @Override public List<Offset> crystalOffsets() { return crystals; }
    @Override public Offset summonOffset() { return new Offset(0, 64, 0); }
    @Override public Offset launchOffset() { return new Offset(0, 46, 0); }
    @Override public Offset novaOffset() { return new Offset(0, 18, 0); }
    @Override public int summonTriggerRadius() { return TRIGGER_RADIUS; }
    @Override public double trackingRange() { return 224; }
    @Override public double targetRange() { return 176; }
    @Override public int boltGriefHeight() { return 28; }

    @Override
    public boolean inSummonTrigger(double dx, double dy, double dz) {
        return dx * dx + dz * dz <= TRIGGER_RADIUS * TRIGGER_RADIUS && Math.abs(dy) <= TRIGGER_HEIGHT;
    }

    /**
     * The patrol ring sits inside the outer crystals (radius 86) so that, even with its centre drawn up to 28 blocks
     * toward the nearest player, it never leaves the arena. Its altitude only swells gently once per lap.
     */
    @Override
    public Point orbitPoint(double angle, double wave, boolean bare) {
        double radius = bare ? 46D + 6D * Math.sin(angle * 1.5D) : 62D + 6D * Math.sin(angle * 1.5D);
        double height = bare ? 30D + 3D * Math.sin(angle + wave) : 36D + 4D * Math.sin(angle + wave);
        return new Point(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
    }

    @Override
    public MusicStage musicStage(boolean killed, boolean dying, boolean devourerDeath, SpawnStage spawnStage, boolean guardianPresent, float shieldFraction,
            int aliveCrystals) {
        if (killed) return MusicStage.NONE;
        if (dying) return devourerDeath ? MusicStage.DYING_DEVOURER : MusicStage.DYING;
        if (spawnStage != null) return spawnStage == SpawnStage.DORMANT ? MusicStage.NONE : MusicStage.SPAWNING;
        if (!guardianPresent) return MusicStage.NONE;
        return aliveCrystals <= 0 && shieldFraction < 0.25F ? MusicStage.UNSHIELDED : MusicStage.SHIELDED;
    }

    @Override
    public CrystalHit crystalHit(GuardianSettings settings, CrystalHit.Source source, boolean fractured) {
        return switch (source) {
            case GUARDIAN -> new CrystalHit(0.25F, true);
            case CHAOTIC -> new CrystalHit(fractured ? 1F : settings.chaoticBypassCrystalShield() ? 0.6F : 0.15F, false);
            case OTHER -> new CrystalHit(fractured ? 1F : 0.15F, false);
        };
    }

    @Override
    public float crystalWardMax(GuardianSettings settings, float scale) {
        return settings.crystalWard() * (1F + 0.5F * Math.max(0F, scale - 1F));
    }

    @Override
    public float regenerateCrystalWard(float ward, float max, int quietTicks, boolean fractured) {
        if (fractured || quietTicks < 100 || ward >= max) return Math.min(ward, max);
        return Math.min(max, ward + max / 400F);
    }

    /**
     * The 1.12.2 bolt splash: {@code df = (1 - d / radius) * exposure}, damage {@code (df^2 + df) / 2 * 6 * power + 1}.
     * At the original power and reach (15, 15) that is 91 at the burst, about 51 five blocks out and 21 at ten.
     */
    @Override
    public float boltDamage(double distance, double radius, double power, double exposure) {
        if (radius <= 0 || distance >= radius) return 0F;
        double df = (1D - distance / radius) * Math.max(0D, Math.min(1D, exposure));
        return (float) Math.floor((df * df + df) / 2D * 6D * power + 1D);
    }

    // Laser: ramps from nothing to 50 damage a tick over 1.5 s and holds there, every tick, so it shreds armour shields;
    // the focus keeps up with a flying player.
    @Override public float laserHeat(int beamTicks) { return Math.min(1F, Math.max(0, beamTicks) / 30F); }
    @Override public float laserDamage(float heat) { return 50F * Math.max(0F, Math.min(1F, heat)); }
    @Override public double laserTrackSpeed(int beamTicks) { return Math.min(4.0D, 1.6D + 0.04D * Math.max(0, beamTicks)); }
    @Override public int laserLanceTicks() { return 50; }
    @Override public float laserLanceFraction() { return 0.45F; }

    // Storm keeps its six-bolt fans (far fewer bolts than 1.12.2's 15-19 shot streams) but recharges at the old pace.
    @Override public int stormVolleys(int fightSize) { return 3 + Math.min(Math.max(fightSize, 1), 5); }
    @Override public int stormRecharge(int volley) { return volley <= 0 ? 60 : Math.max(14, 36 - 5 * volley); }
    // Deliberately fewer withers than 1.12.2's 8-13.
    @Override public int conclaveWithers(int fightSize) { return Math.max(4, Math.min(12, 2 + 2 * fightSize)); }

    @Override public double novaRingRadius(float ticks) { return Math.max(0F, ticks) * 1.8D; }
    @Override public double novaMaxRadius() { return 70D; }
    @Override public float novaDamage() { return 32F; }
}
