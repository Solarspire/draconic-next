package net.solarspire.draconicnext.core.energy;

import net.solarspire.draconicnext.api.crystal.CrystalController;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ObjLongConsumer;

/**
 * The pour model (docs/next/energy-network.md section 3): a node pours half of its surplus into the linked nodes
 * below the common level it would share with them, in proportion to their need.
 */
final class CrystalBalancer {
    static final double RELAXATION = 0.5, DEAD_BAND = 0.0005;
    private CrystalBalancer() {}

    private record Vessel(CrystalController node, double need) {}

    static long pour(CrystalController self, List<CrystalController> neighbours, ObjLongConsumer<CrystalController> moved) {
        long capacity = self.energy().limits().capacity(), stored = self.energy().amount();
        if (capacity <= 0 || stored <= 0 || neighbours.isEmpty()) return 0;
        double own = self.pressure();
        List<CrystalController> lower = new ArrayList<>();
        for (CrystalController node : neighbours) {
            if (node.energy().limits().capacity() > 0 && node.pressure() < own - DEAD_BAND) lower.add(node);
        }
        if (lower.isEmpty()) return 0;
        lower.sort(Comparator.comparingDouble(CrystalController::pressure));
        // Water filling: add vessels from the lowest while they are below the running common level.
        double weighted = own * capacity, total = capacity, level = own;
        int used = 0;
        for (CrystalController node : lower) {
            if (node.pressure() >= level) break;
            double size = node.energy().limits().capacity();
            weighted += node.pressure() * size;
            total += size;
            level = weighted / total;
            used++;
        }
        double surplus = (own - level) * capacity;
        if (own - level < DEAD_BAND || surplus < 1) return 0;
        List<Vessel> vessels = new ArrayList<>(used);
        double totalNeed = 0;
        for (int i = 0; i < used; i++) {
            CrystalController node = lower.get(i);
            long room = node.energy().limits().capacity() - node.energy().amount();
            long rate = Math.min(self.linkRate(), node.linkRate());
            double need = Math.min((level - node.pressure()) * node.energy().limits().capacity(), Math.min(room, rate));
            if (need < 1) continue;
            vessels.add(new Vessel(node, need));
            totalNeed += need;
        }
        if (vessels.isEmpty()) return 0;
        double budget = Math.min(surplus * RELAXATION, Math.min((double) stored, totalNeed));
        long sent = 0;
        for (Vessel vessel : vessels) {
            long request = (long) Math.floor(budget * (vessel.need() / totalNeed));
            request = Math.max(0, Math.min(request, self.energy().amount()));
            if (request == 0) continue;
            long transferred = EnergyTransfer.move(self.energy(), vessel.node().energy(), request, false);
            if (transferred > 0) {
                moved.accept(vessel.node(), transferred);
                sent += Math.min(Long.MAX_VALUE - sent, transferred);
            }
        }
        return sent;
    }
}
