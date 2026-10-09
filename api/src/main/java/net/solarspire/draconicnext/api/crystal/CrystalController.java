package net.solarspire.draconicnext.api.crystal;

import net.solarspire.draconicnext.api.energy.EnergyStore;
import java.util.List;
import java.util.function.Function;
import java.util.function.ObjLongConsumer;

/**
 * A node of the crystal energy network (docs/next/energy-network.md). Each node only pushes energy toward linked
 * nodes of lower pressure during its own tick; links are reciprocal and are managed through
 * {@code CoreFactory#linkRelays}.
 */
public interface CrystalController {
    /** Balancing role: sources shed their charge early, sinks fill first. */
    enum Role { RELAY, SOURCE, SINK }
    /** Absolute limit of any link, including saved ones. */
    int MAX_LINK_RANGE = 128;

    GridPosition position();
    int tier();
    EnergyStore energy();
    List<GridPosition> links();
    int maxLinks();
    /** Link range of this node; a link may span the larger range of its two ends. */
    int linkRange();
    /** Maximum energy per tick through one link of this tier (a link uses the lower tier of its ends). */
    long linkRate();
    Role role();
    void setRole(Role role);
    /** Fill fraction plus the role's head. */
    double pressure();
    /** Count, self-link and absolute-range check for one side of a link; the pair range is checked by the factory. */
    boolean canLink(GridPosition target);
    boolean addLink(GridPosition target);
    boolean removeLink(GridPosition target);
    /**
     * Pushes energy downhill to linked nodes. The resolver returns null for unloaded or absent nodes and must never
     * force a load. {@code flows} receives the energy moved to each link this tick.
     */
    long tick(Function<GridPosition, CrystalController> resolver, ObjLongConsumer<GridPosition> flows);
    default long tick(Function<GridPosition, CrystalController> resolver) { return tick(resolver, (target, moved) -> {}); }
    /** Presentation level 0..15 of an average flow (energy per tick) relative to {@code rate}. */
    static int flowLevel(double average, long rate) {
        if (!(average >= 1) || rate <= 0) return 0;
        double level = Math.ceil(15 * Math.log1p(average) / Math.log1p((double) rate));
        return (int) Math.max(1, Math.min(15, level));
    }
    CrystalState snapshot();
    /** Restores validated state; malformed state is rejected without partial changes. */
    void restore(CrystalState state);
}
