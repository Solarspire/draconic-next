package net.solarspire.draconicnext.core.guardian;

import net.solarspire.draconicnext.api.guardian.AttackDecision;
import net.solarspire.draconicnext.api.guardian.GuardianController;
import net.solarspire.draconicnext.api.guardian.GuardianMemory;
import net.solarspire.draconicnext.api.guardian.GuardianPhase;
import net.solarspire.draconicnext.api.guardian.GuardianSettings;
import net.solarspire.draconicnext.api.guardian.PlanningContext;
import net.solarspire.draconicnext.api.guardian.ShieldHit;
import java.util.SplittableRandom;

/**
 * Reference guardian controller: the tempo planner and the aegis pipeline of docs/next/guardian.md (sections 1.2, 1.5
 * and 1.6).
 */
public final class GuardianBrain implements GuardianController {
    // Aegis.
    static final float WARD_SHARE = 0.65F;
    static final float SHIELD_HIT_CAP = 0.025F;
    static final float HEALTH_HIT_CAP = 0.05F;
    static final float BODY_FACTOR = 0.4F;
    static final float BUCKET_SIZE = 4F;
    static final float BUCKET_DRAIN = 0.16F;
    static final int REGEN_DELAY = 80;
    static final float REGEN_TICKS = 360F;
    static final float BACKLASH = 0.5F;
    static final int EXPOSED_TICKS = 100;
    static final float EXPOSED_SHIELD = 1.25F;
    static final float EXPOSED_HEALTH = 1.5F;
    // Tempo.
    static final float IDLE_CALM = 80F;
    static final float IDLE_FURIOUS = 30F;
    static final int CHARGED_LOCKOUT = 300;
    static final float FURY_PER_FULL_HIT = 0.03F;
    static final float FURY_PER_CRYSTAL = 0.2F;
    static final float FURY_DRAIN = 1F / 1500F;
    static final int FIGHT_SIZE_HOLD = 1200;
    static final int MAX_FIGHT_SIZE = 8;
    static final int VENDETTA_DELAY = 20;
    static final int FAILURES_BEFORE_CHARGED = 3;
    // Milestone bits.
    static final int CRYSTALS_THIRD = 1, CRYSTALS_TWO_THIRDS = 2, CRYSTALS_ALL = 4, SHIELD_BROKEN = 8, HEALTH_HALF = 16, HEALTH_FIFTH = 32;

    private static final GuardianPhase[] ATTACKS = {GuardianPhase.STRAFE, GuardianPhase.DIVE, GuardianPhase.BARRAGE, GuardianPhase.SIPHON_LASER,
            GuardianPhase.STORM, GuardianPhase.CONCLAVE, GuardianPhase.NOVA};

    private final GuardianSettings settings;
    private final SplittableRandom random;
    private final int[] cooldowns = new int[GuardianPhase.values().length];
    private int fightSize = 1;
    private int sizeHold;
    private float fury;
    private int milestones;
    private int chargedLockout;
    private int idle = 60;
    private float bucket;
    private int sinceShieldHit = REGEN_DELAY;
    private int exposedTicks;
    private int failures;
    /** -1 none; counts down to 0, then the next plan tick acts on it. */
    private int vendetta = -1;
    private GuardianPhase lastCharged;

    public GuardianBrain(GuardianSettings settings, long seed) {
        this.settings = settings;
        this.random = new SplittableRandom(seed);
    }

    static int cooldownFor(GuardianPhase phase) {
        return switch (phase) {
            case STRAFE -> 200;
            case DIVE -> 140;
            case BARRAGE -> 120;
            case SIPHON_LASER -> 700;
            case STORM -> 700;
            case CONCLAVE -> 2400;
            case NOVA -> 600;
            default -> 0;
        };
    }

    @Override public GuardianSettings settings() { return settings; }
    @Override public int fightSize() { return fightSize; }
    @Override public float scale() { return 1F + settings.playerScaling() * (fightSize - 1); }
    @Override public float maxShield() { return settings.shield() * scale(); }
    @Override public float fury() { return fury; }
    @Override public boolean exposed() { return exposedTicks > 0; }

    @Override
    public float wardFloor(int alive, int total) {
        if (alive <= 0 || total <= 0) return 0F;
        return WARD_SHARE * maxShield() * Math.min(alive, total) / total;
    }

    @Override
    public void observe(int engaged) {
        int seen = Math.min(MAX_FIGHT_SIZE, Math.max(0, engaged));
        if (seen >= fightSize) {
            fightSize = Math.max(fightSize, seen);
            sizeHold = 0;
        } else if (++sizeHold >= FIGHT_SIZE_HOLD) {
            fightSize = Math.max(1, fightSize - 1);
            sizeHold = 0;
        }
        fury = Math.max(0F, fury - FURY_DRAIN);
        bucket = Math.max(0F, bucket - BUCKET_DRAIN);
        for (int i = 0; i < cooldowns.length; i++) if (cooldowns[i] > 0) cooldowns[i]--;
        if (chargedLockout > 0) chargedLockout--;
        if (exposedTicks > 0) exposedTicks--;
        if (sinceShieldHit < REGEN_DELAY) sinceShieldHit++;
        if (vendetta > 0) vendetta--;
    }

    // region planner

    @Override
    public AttackDecision plan(PlanningContext context) {
        if (context.hasArena() && context.hasTargets()) {
            int crossed = crossedMilestones(context) & ~milestones;
            if (crossed != 0) {
                int bit = Integer.lowestOneBit(crossed);
                milestones |= bit;
                return AttackDecision.of(bit == CRYSTALS_ALL ? GuardianPhase.CONCLAVE : pickCharged(context, true));
            }
        }
        if (vendetta == 0) {
            vendetta = -1;
            if (context.vendettaDistance() >= 0) {
                GuardianPhase phase = context.vendettaDistance() < 50 ? GuardianPhase.DIVE : GuardianPhase.BARRAGE;
                return new AttackDecision(phase, AttackDecision.Target.VENDETTA);
            }
        }
        if (idle > 0) {
            idle--;
            return AttackDecision.NONE;
        }
        if (!context.hasArena() || !context.hasTargets()) return AttackDecision.NONE;
        GuardianPhase pick = failures >= FAILURES_BEFORE_CHARGED ? pickCharged(context, false) : pickAny(context);
        if (pick == null) {
            idle = 20;
            return AttackDecision.NONE;
        }
        return AttackDecision.of(pick);
    }

    private static int crossedMilestones(PlanningContext context) {
        int bits = 0;
        int total = context.totalCrystals();
        if (total > 0) {
            int destroyed = context.destroyedCrystals();
            if (destroyed * 3 >= total) bits |= CRYSTALS_THIRD;
            if (destroyed * 3 >= total * 2) bits |= CRYSTALS_TWO_THIRDS;
            if (context.aliveCrystals() <= 0) bits |= CRYSTALS_ALL;
            if (context.aliveCrystals() <= 0 && context.shieldFraction() <= 0F) bits |= SHIELD_BROKEN;
        }
        if (context.healthFraction() <= 0.5F) bits |= HEALTH_HALF;
        if (context.healthFraction() <= 0.2F) bits |= HEALTH_FIFTH;
        return bits;
    }

    private float weight(GuardianPhase phase, PlanningContext context, boolean ignoreConditions) {
        float chargedBoost = 1F + 2F * fury;
        boolean targets = context.hasTargets();
        double near = context.nearestTargetDistance();
        return switch (phase) {
            case DIVE -> targets ? 30F * (near < 40 ? 1.5F : 1F) : 0F;
            case BARRAGE -> targets ? 40F * (near >= 40 ? 1.5F : 1F) : 0F;
            case STRAFE -> 20F * context.playersNearGuardian();
            case SIPHON_LASER, STORM -> 14F * chargedBoost;
            case CONCLAVE -> ignoreConditions || conclaveUnlocked(context) ? 6F * chargedBoost : 0F;
            case NOVA -> 18F * context.playersOnArenaFloor() * chargedBoost;
            default -> 0F;
        };
    }

    private static boolean conclaveUnlocked(PlanningContext context) {
        return context.totalCrystals() > 0 && context.destroyedCrystals() * 3 >= context.totalCrystals();
    }

    private GuardianPhase pickAny(PlanningContext context) {
        float[] weights = new float[ATTACKS.length];
        float total = 0;
        for (int i = 0; i < ATTACKS.length; i++) {
            GuardianPhase phase = ATTACKS[i];
            if (cooldowns[phase.ordinal()] > 0 || (phase.charged() && chargedLockout > 0)) continue;
            weights[i] = weight(phase, context, false);
            total += weights[i];
        }
        return roll(weights, total);
    }

    /** Forced (milestone) picks ignore cooldowns and avoid repeating the previous charged attack. */
    private GuardianPhase pickCharged(PlanningContext context, boolean forced) {
        float[] weights = new float[ATTACKS.length];
        float total = 0;
        for (int i = 0; i < ATTACKS.length; i++) {
            GuardianPhase phase = ATTACKS[i];
            if (!phase.charged()) continue;
            if (!forced && (cooldowns[phase.ordinal()] > 0 || chargedLockout > 0)) continue;
            if (forced && phase == lastCharged) continue;
            weights[i] = weight(phase, context, false);
            total += weights[i];
        }
        GuardianPhase pick = roll(weights, total);
        if (pick == null && forced) return lastCharged == GuardianPhase.SIPHON_LASER ? GuardianPhase.STORM : GuardianPhase.SIPHON_LASER;
        return pick;
    }

    private GuardianPhase roll(float[] weights, float total) {
        if (total <= 0F) return null;
        double value = random.nextDouble() * total;
        for (int i = 0; i < weights.length; i++) {
            value -= weights[i];
            if (weights[i] > 0 && value < 0) return ATTACKS[i];
        }
        for (int i = weights.length - 1; i >= 0; i--) if (weights[i] > 0) return ATTACKS[i];
        return null;
    }

    @Override
    public void attackStarted(GuardianPhase attack) {
        if (!attack.attack()) return;
        cooldowns[attack.ordinal()] = cooldownFor(attack);
        if (attack.charged()) {
            chargedLockout = CHARGED_LOCKOUT;
            lastCharged = attack;
        }
    }

    @Override
    public void attackFinished(GuardianPhase attack, boolean success) {
        if (success) {
            failures = 0;
            if (attack.charged()) exposedTicks = EXPOSED_TICKS;
        } else {
            failures++;
            cooldowns[attack.ordinal()] /= 2;
        }
        idle = Math.round(rollIdle() * (success ? 1F : 0.35F));
    }

    private float rollIdle() {
        float base = IDLE_CALM + (IDLE_FURIOUS - IDLE_CALM) * fury;
        base /= 1F + 0.12F * (fightSize - 1);
        return base * (0.75F + 0.5F * (float) random.nextDouble());
    }

    @Override
    public void crystalDestroyed(boolean marked) {
        fury = Math.min(1F, fury + FURY_PER_CRYSTAL);
        if (marked) vendetta = VENDETTA_DELAY;
    }

    @Override public int rollLaserDuration() { return 160 + random.nextInt(101); }

    // endregion

    // region aegis

    @Override
    public ShieldHit absorb(float damage, float shield, int alive, int total, boolean weakSpot) {
        if (!(damage > 0F)) return new ShieldHit(shield, 0F, ShieldHit.Outcome.DEFLECTED);
        float dealt = damage * (weakSpot ? 1F : BODY_FACTOR);
        if (shield > 0F) {
            float room = shield - wardFloor(alive, total);
            if (room <= 0.001F) {
                fury = Math.min(1F, fury + FURY_PER_FULL_HIT * 0.25F);
                return new ShieldHit(shield, 0F, ShieldHit.Outcome.DEFLECTED);
            }
            float cap = Math.max(1F, maxShield() * SHIELD_HIT_CAP);
            float hit = limit(Math.min(dealt * (exposed() ? EXPOSED_SHIELD : 1F), cap), cap);
            hit = Math.min(hit, room);
            if (hit <= 0F) return new ShieldHit(shield, 0F, ShieldHit.Outcome.DEFLECTED);
            sinceShieldHit = 0;
            fury = Math.min(1F, fury + FURY_PER_FULL_HIT * hit / cap);
            return new ShieldHit(Math.max(0F, shield - hit), 0F, ShieldHit.Outcome.SHIELD);
        }
        float cap = Math.max(1F, settings.health() * HEALTH_HIT_CAP);
        float scaled = dealt * (exposed() ? EXPOSED_HEALTH : 1F) / (float) Math.sqrt(scale());
        float hit = limit(Math.min(scaled, cap), cap);
        if (hit < 0.01F) return new ShieldHit(0F, 0F, ShieldHit.Outcome.DEFLECTED);
        fury = Math.min(1F, fury + FURY_PER_FULL_HIT * hit / cap);
        return new ShieldHit(0F, hit, ShieldHit.Outcome.HEALTH);
    }

    /** Leaky bucket of {@link #BUCKET_SIZE} full-cap hits: a hit is cut to the room left. */
    private float limit(float hit, float cap) {
        float room = BUCKET_SIZE - bucket;
        if (room <= 0F) return 0F;
        float units = hit / cap;
        if (units > room) {
            units = room;
            hit = room * cap;
        }
        bucket += units;
        return hit;
    }

    @Override
    public float regenerate(float shield, int alive, int total) {
        float max = maxShield();
        if (alive <= 0 || total <= 0 || shield >= max || sinceShieldHit < REGEN_DELAY) return Math.min(shield, max);
        return Math.min(max, shield + max * Math.min(alive, total) / total / REGEN_TICKS);
    }

    @Override
    public float backlash(float shield, int total) {
        if (total <= 0) return shield;
        return Math.max(0F, shield - maxShield() * BACKLASH / total);
    }

    // endregion

    @Override public GuardianMemory memory() { return new GuardianMemory(GuardianMemory.SCHEMA, milestones, fury, fightSize); }

    @Override
    public void restore(GuardianMemory memory) {
        GuardianMemory clean = (memory == null ? GuardianMemory.FRESH : memory).sanitized();
        milestones = clean.milestones();
        fury = clean.fury();
        fightSize = clean.fightSize();
        sizeHold = 0;
    }
}
