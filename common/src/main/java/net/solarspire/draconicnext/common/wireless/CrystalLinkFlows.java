package net.solarspire.draconicnext.common.wireless;

import net.solarspire.draconicnext.api.crystal.CrystalController;
import net.solarspire.draconicnext.api.crystal.GridPosition;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Server-side flow meter of a crystal's links: an exponential moving average of the energy sent to each linked crystal
 * per tick, reduced to the 0..15 presentation level synced to clients (docs/next/energy-network.md section 5).
 */
public final class CrystalLinkFlows {
    private static final double WEIGHT = 1 / 8D;
    private final Map<GridPosition, Double> averages = new HashMap<>();
    private final Map<GridPosition, Long> pending = new HashMap<>();

    /** Energy sent to a link during the current tick. */
    public void record(GridPosition link, long moved) {
        if (moved > 0) pending.merge(link, moved, (a, b) -> a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b);
    }

    /** Closes the tick: folds this tick's transfers (zero for idle links) into the averages and forgets removed links. */
    public void endTick(List<GridPosition> links) {
        averages.keySet().retainAll(links);
        for (GridPosition link : links) {
            double moved = pending.getOrDefault(link, 0L);
            double average = averages.getOrDefault(link, 0D);
            average += (moved - average) * WEIGHT;
            if (average < 0.01) averages.remove(link); else averages.put(link, average);
        }
        pending.clear();
    }

    /** Average energy per tick sent to the link. */
    public long average(GridPosition link) { return (long) Math.floor(averages.getOrDefault(link, 0D) + 1e-9); }

    /** Flow levels 0..15 in link order, relative to {@code rate}. */
    public int[] levels(List<GridPosition> links, long rate) {
        int[] levels = new int[links.size()];
        for (int i = 0; i < levels.length; i++) levels[i] = CrystalController.flowLevel(averages.getOrDefault(links.get(i), 0D), rate);
        return levels;
    }
}
