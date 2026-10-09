package net.solarspire.draconicnext.core.energy;

import net.solarspire.draconicnext.api.crystal.CrystalController;
import net.solarspire.draconicnext.api.crystal.CrystalState;
import net.solarspire.draconicnext.api.crystal.GridPosition;
import net.solarspire.draconicnext.api.energy.EnergyLimits;
import net.solarspire.draconicnext.api.energy.EnergyState;
import net.solarspire.draconicnext.api.energy.EnergyStore;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.ObjLongConsumer;

/** Shared link management, pressure and pour balancing of every crystal kind. */
abstract class NetworkCrystal implements CrystalController {
    private final GridPosition position;
    private final int tier;
    private final int maxLinks;
    final EnergyStore energy;
    final List<GridPosition> links = new ArrayList<>();
    private Role role = Role.RELAY;

    NetworkCrystal(GridPosition position, int tier, int maxLinks, long capacity) {
        this.position = Objects.requireNonNull(position);
        this.tier = CrystalNetwork.checkedTier(tier);
        this.maxLinks = maxLinks;
        if (capacity < 0) throw new IllegalArgumentException("Negative crystal capacity");
        long rate = CrystalNetwork.LINK_RATE[tier];
        energy = new LongEnergyStore(new EnergyLimits(capacity, rate, rate));
    }

    @Override public GridPosition position() { return position; }
    @Override public int tier() { return tier; }
    @Override public EnergyStore energy() { return energy; }
    @Override public List<GridPosition> links() { return List.copyOf(links); }
    @Override public int maxLinks() { return maxLinks; }
    @Override public int linkRange() { return CrystalNetwork.LINK_RANGE[tier]; }
    @Override public long linkRate() { return CrystalNetwork.LINK_RATE[tier]; }
    @Override public Role role() { return role; }
    @Override public void setRole(Role role) { this.role = Objects.requireNonNull(role); }
    @Override public double pressure() {
        long capacity = energy.limits().capacity();
        double fill = capacity <= 0 ? 0 : (double) energy.amount() / capacity;
        return fill + CrystalNetwork.head(role);
    }
    /** Extra exclusion used by wireless crystals (a receiver position cannot also be a crystal link). */
    boolean reserved(GridPosition target) { return false; }
    @Override public boolean canLink(GridPosition target) {
        if (target == null || target.equals(position) || reserved(target) || !position.within(target, CrystalNetwork.MAX_RANGE)) return false;
        return links.contains(target) || links.size() < maxLinks;
    }
    @Override public boolean addLink(GridPosition target) {
        if (!canLink(target)) return false;
        if (!links.contains(target)) links.add(target);
        return true;
    }
    @Override public boolean removeLink(GridPosition target) { return links.remove(target); }

    @Override public long tick(Function<GridPosition, CrystalController> resolver, ObjLongConsumer<GridPosition> flows) {
        Objects.requireNonNull(resolver);
        Objects.requireNonNull(flows);
        List<CrystalController> neighbours = new ArrayList<>(links.size());
        Map<CrystalController, GridPosition> positions = new IdentityHashMap<>();
        for (GridPosition link : links) {
            CrystalController node = resolver.apply(link);
            if (node == null || node == this || !node.position().equals(link) || !node.links().contains(position)) continue;
            if (positions.putIfAbsent(node, link) == null) neighbours.add(node);
        }
        return CrystalBalancer.pour(this, neighbours, (node, moved) -> flows.accept(positions.get(node), moved));
    }

    @Override public CrystalState snapshot() { return new CrystalState(CrystalState.SCHEMA, position, tier, energy.snapshot(), links); }

    /** Validates links for restore; throws without changing state when malformed. */
    List<GridPosition> checkedLinks(CrystalState state) {
        Objects.requireNonNull(state);
        if (!position.equals(state.position()) || tier != state.tier() || state.links().size() > maxLinks) {
            throw new IllegalArgumentException("Crystal state belongs to a different owner or exceeds the link limit");
        }
        List<GridPosition> restored = new ArrayList<>();
        for (GridPosition link : state.links()) {
            if (link.equals(position) || !position.within(link, CrystalNetwork.MAX_RANGE) || restored.contains(link) || reserved(link)) {
                throw new IllegalArgumentException("Invalid persisted crystal link");
            }
            restored.add(link);
        }
        EnergyState saved = state.energy();
        if (!saved.limits().equals(energy.limits())) throw new IllegalArgumentException("Crystal limits do not match the configured tier");
        return restored;
    }
    @Override public void restore(CrystalState state) {
        List<GridPosition> restored = checkedLinks(state);
        energy.restore(state.energy());
        links.clear();
        links.addAll(restored);
    }
}
