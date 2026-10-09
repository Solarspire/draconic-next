package net.solarspire.draconicnext.api.machine;

import net.solarspire.draconicnext.api.energy.EnergyStore;
import java.util.List;

/**
 * Mob grinder sweeps (docs/next/machines.md section 2). Target search, damage delivery and loot belong to the
 * Minecraft adapter; the controller decides when to sweep, whom to strike and what each strike costs.
 */
public interface GrinderController {
    /** One planned kill: index into the candidate arrays, energy charged if it lands, damage to deal. */
    record Strike(int target, long energy, float damage) {}
    EnergyStore energy();
    /** Receive-only view for cables and the item slot. */
    EnergyStore inputEnergy();
    /** Not redstone-disabled and holding any charge. */
    boolean active(boolean redstonePowered);
    /** Advances the sweep timer; true when a sweep should run this tick. */
    boolean sweepDue(boolean redstonePowered);
    /** Energy needed to kill a mob with the given current health. */
    long strikeCost(float health);
    /** Weakest-first, all-or-nothing plan for one sweep; does not change state. */
    List<Strike> planSweep(float[] health, float[] absorption);
    /** Charges a strike that landed. */
    void commit(Strike strike);
    /** Ends a sweep and schedules the next one. */
    void endSweep(int kills);
}
