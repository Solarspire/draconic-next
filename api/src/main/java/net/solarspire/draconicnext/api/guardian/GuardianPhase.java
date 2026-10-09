package net.solarspire.draconicnext.api.guardian;

/**
 * Guardian behaviour phases (docs/next/guardian.md section 1.4). Synchronised to clients by {@link #id()} and saved by
 * {@link #name()}; unknown saved names fall back to {@link #CIRCLE}.
 */
public enum GuardianPhase {
    /** Holds position until the fight takes control of a freshly loaded guardian. */
    IDLE(true, false, false, false),
    /** Orbits the arena between attacks while the planner waits. */
    CIRCLE(false, false, false, false),
    /** High speed pass across the arena spraying bolts. */
    STRAFE(false, false, false, true),
    /** Climbs over a player and dives at them. */
    DIVE(false, false, true, true),
    /** Holds range on a pursuit arc and fires leading salvos. */
    BARRAGE(false, false, true, true),
    /** Flies to the launch point of the queued charged attack. */
    ASCEND(false, false, false, false),
    /** Charged: chasing laser that lances a player it stays on. */
    SIPHON_LASER(true, true, false, true),
    /** Charged: volleys of bolt fans. */
    STORM(true, true, false, true),
    /** Charged: summons withers, then a spiralling maelstrom and a bolt rain. */
    CONCLAVE(true, true, false, true),
    /** Charged, launched low: shock rings along the arena floor. */
    NOVA(true, true, false, true),
    /** Scripted death ({@link GuardianTimeline}). */
    DYING(true, false, false, false);

    private static final GuardianPhase[] VALUES = values();
    private final boolean hovering;
    private final boolean charged;
    private final boolean targeted;
    private final boolean attack;

    GuardianPhase(boolean hovering, boolean charged, boolean targeted, boolean attack) {
        this.hovering = hovering;
        this.charged = charged;
        this.targeted = targeted;
        this.attack = attack;
    }

    /** The guardian holds its position (no flight steering) during this phase. */
    public boolean hovering() { return hovering; }

    /** Charged attacks fly to a launch point through {@link #ASCEND} and draw the siphon while they build up. */
    public boolean charged() { return charged; }

    /** Needs a player target when it starts. */
    public boolean targeted() { return targeted; }

    /** One of the attacks the planner can choose. */
    public boolean attack() { return attack; }

    public int id() { return ordinal(); }

    public static GuardianPhase byId(int id) {
        return id >= 0 && id < VALUES.length ? VALUES[id] : CIRCLE;
    }

    public static GuardianPhase byName(String name, GuardianPhase fallback) {
        for (GuardianPhase phase : VALUES) if (phase.name().equals(name)) return phase;
        return fallback;
    }
}
