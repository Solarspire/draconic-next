package net.solarspire.draconicnext.core.energy;

import net.solarspire.draconicnext.api.crystal.GridPosition;
import net.solarspire.draconicnext.api.energy.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Reference energy core (docs/next/energy-core.md). */
public final class EnergyCoreEngine implements EnergyCoreController {
    public static final long[] CAPACITY = {30_000_000L, 240_000_000L, 1_800_000_000L, 12_000_000_000L, 90_000_000_000L,
            640_000_000_000L, 4_800_000_000_000L, Long.MAX_VALUE};
    /** A core fills or drains in no less than this many ticks. */
    static final long BANDWIDTH_DIVISOR = 200;
    static final int PYLON_MARGIN = 14, STABILIZER_GAP = 2, STABILIZER_WINDOW = 8;

    private final boolean hardMode;
    private final long[] capacities;
    private final MeteredEnergyStore energy;
    private int tier;
    private Phase phase = Phase.IDLE;
    private int formingTicks;
    private List<Requirement> structure;
    private int extent;
    private double shellRadius;

    public EnergyCoreEngine(int tier, boolean hardMode, long[] capacities) {
        if (capacities.length != MAX_TIER) throw new IllegalArgumentException("Energy core capacities need one entry per tier");
        for (long capacity : capacities) if (capacity < 1) throw new IllegalArgumentException("Energy core capacities must be positive");
        this.capacities = capacities.clone();
        this.tier = checkedTier(tier);
        this.hardMode = hardMode;
        energy = new MeteredEnergyStore(limits(tier));
        layout();
    }
    private static int checkedTier(int tier) {
        if (tier < 1 || tier > MAX_TIER) throw new IllegalArgumentException("Invalid energy core tier");
        return tier;
    }
    private EnergyLimits limits(int tier) {
        long capacity = capacities[checkedTier(tier) - 1], bandwidth = capacity / BANDWIDTH_DIVISOR;
        return new EnergyLimits(capacity, bandwidth, bandwidth);
    }
    private void layout() {
        structure = EnergyCoreLayouts.layout(tier, hardMode);
        int maxExtent = 0, maxR2 = 0;
        for (Requirement requirement : structure) {
            GridPosition p = requirement.offset();
            maxExtent = Math.max(maxExtent, Math.max(Math.abs(p.x()), Math.max(Math.abs(p.y()), Math.abs(p.z()))));
            maxR2 = Math.max(maxR2, EnergyCoreLayouts.r2(p));
        }
        extent = maxExtent;
        shellRadius = Math.sqrt(maxR2);
    }

    @Override public int tier() { return tier; }
    @Override public Phase phase() { return phase; }
    @Override public double formingProgress() {
        return phase == Phase.ONLINE ? 1 : phase == Phase.FORMING ? formingTicks / (double) FORMING_TICKS : 0;
    }
    @Override public EnergyStore energy() { return energy; }
    @Override public long bandwidth() { return energy.limits().receive(); }
    @Override public List<Requirement> structure() { return structure; }
    @Override public int extent() { return extent; }
    @Override public double shellRadius() { return shellRadius; }
    @Override public int pylonReach() { return (int) Math.ceil(shellRadius) + PYLON_MARGIN; }
    @Override public StabilizerRule stabilizerRule() {
        int count = 4;
        int min = extent + STABILIZER_GAP;
        return new StabilizerRule(count, tier >= 6, min, min + STABILIZER_WINDOW);
    }

    @Override public List<StabilizerAnchor> locateStabilizers(StabilizerProbe probe) {
        Objects.requireNonNull(probe);
        StabilizerRule rule = stabilizerRule();
        Axis[][] options = switch (rule.count()) {
            case 2 -> new Axis[][]{{Axis.X}, {Axis.Z}, {Axis.Y}};
            case 4 -> new Axis[][]{{Axis.X, Axis.Z}, {Axis.X, Axis.Y}, {Axis.Z, Axis.Y}};
            default -> new Axis[][]{{Axis.X, Axis.Z, Axis.Y}};
        };
        for (Axis[] axes : options) {
            List<StabilizerAnchor> anchors = new ArrayList<>();
            int distance = -1;
            boolean valid = true;
            for (Axis axis : axes) for (int sign : new int[]{1, -1}) {
                if (!valid) continue;
                int found = nearest(probe, axis, sign, rule);
                if (found < 0 || distance >= 0 && found != distance) { valid = false; continue; }
                distance = found;
                anchors.add(new StabilizerAnchor(offset(axis, sign * found), axis));
            }
            if (valid) return List.copyOf(anchors);
        }
        return List.of();
    }
    /**
     * Distance of the nearest stabilizer on the ray within the window, or -1 when there is none or the nearest one is
     * the wrong kind: large tiers need a formed ring lying across this ray, the others a single block (a formed ring, or
     * a ring member, on the ray spoils it).
     */
    private static int nearest(StabilizerProbe probe, Axis axis, int sign, StabilizerRule rule) {
        StabilizerKind wanted = rule.large() ? StabilizerKind.large(axis) : StabilizerKind.SINGLE;
        for (int distance = rule.minDistance(); distance <= rule.maxDistance(); distance++) {
            StabilizerKind kind = probe.stabilizer(offset(axis, sign * distance));
            if (kind == StabilizerKind.NONE) continue;
            return kind == wanted ? distance : -1;
        }
        return -1;
    }
    private static GridPosition offset(Axis axis, int distance) {
        return switch (axis) {
            case X -> new GridPosition(distance, 0, 0);
            case Y -> new GridPosition(0, distance, 0);
            case Z -> new GridPosition(0, 0, distance);
        };
    }

    @Override public boolean selectTier(int tier) {
        EnergyLimits limits = limits(tier);
        if (phase != Phase.IDLE || energy.amount() > limits.capacity()) return false;
        energy.configure(limits);
        this.tier = tier;
        layout();
        return true;
    }
    @Override public boolean activate(boolean structureValid) {
        if (!structureValid || phase != Phase.IDLE) return false;
        phase = Phase.FORMING;
        formingTicks = 0;
        return true;
    }
    @Override public Event tick(boolean structureValid) {
        energy.refill();
        if (phase != Phase.FORMING) return Event.NONE;
        if (!structureValid) { phase = Phase.IDLE; formingTicks = 0; return Event.NONE; }
        if (++formingTicks < FORMING_TICKS) return Event.NONE;
        phase = Phase.ONLINE;
        formingTicks = FORMING_TICKS;
        return Event.FORMED;
    }
    @Override public void deactivate() { phase = Phase.IDLE; formingTicks = 0; }
    @Override public int signal() {
        long amount = energy.amount(), capacity = energy.limits().capacity();
        if (amount <= 0 || capacity <= 0) return 0;
        if (amount >= capacity) return 15;
        return 1 + Math.min(13, (int) Math.floor(14 * ((double) amount / capacity)));
    }

    @Override public EnergyCoreState snapshot() {
        return new EnergyCoreState(EnergyCoreState.SCHEMA, tier, phase, phase == Phase.IDLE ? 0 : formingTicks, energy.snapshot());
    }
    @Override public void restore(EnergyCoreState state) {
        Objects.requireNonNull(state);
        if (!state.energy().limits().equals(limits(state.tier()))) throw new IllegalArgumentException("Energy core limits do not match tier");
        energy.configure(state.energy().limits());
        energy.restore(state.energy());
        tier = state.tier();
        phase = state.phase();
        formingTicks = phase == Phase.ONLINE ? FORMING_TICKS : phase == Phase.FORMING ? state.formingTicks() : 0;
        layout();
    }
}
