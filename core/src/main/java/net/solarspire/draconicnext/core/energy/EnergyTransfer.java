package net.solarspire.draconicnext.core.energy;

import net.solarspire.draconicnext.api.energy.EnergyStore;
import java.util.Objects;

/** Atomic DE-to-DE transfer. Foreign handlers must participate through their loader transaction. */
public final class EnergyTransfer {
    private EnergyTransfer() {}

    public static long move(EnergyStore source, EnergyStore target, long requested, boolean simulate) {
        Objects.requireNonNull(source);
        Objects.requireNonNull(target);
        if (requested < 0) throw new IllegalArgumentException("Energy request must be non-negative");
        if (source == target || requested == 0) return 0;
        long transferable = target.insert(source.extract(requested, true), true);
        if (simulate || transferable == 0) return transferable;
        Runnable sourceBefore = source.rollbackPoint();
        Runnable targetBefore = target.rollbackPoint();
        boolean committed = false;
        try {
            long extracted = source.extract(transferable, false);
            long inserted = target.insert(extracted, false);
            if (extracted != transferable || inserted != extracted) {
                throw new IllegalStateException("Energy endpoint violated its simulated transfer contract");
            }
            committed = true;
            return inserted;
        } finally {
            if (!committed) {
                sourceBefore.run();
                targetBefore.run();
            }
        }
    }
}
