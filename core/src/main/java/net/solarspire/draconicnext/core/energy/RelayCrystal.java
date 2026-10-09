package net.solarspire.draconicnext.core.energy;

import net.solarspire.draconicnext.api.crystal.GridPosition;

/** Relay crystal (standing hub) or direct I/O crystal (fewer links; role set from its input/output mode). */
public final class RelayCrystal extends NetworkCrystal {
    public RelayCrystal(GridPosition position, int tier, boolean direct) {
        super(position, tier, (direct ? CrystalNetwork.DIRECT_LINKS : CrystalNetwork.RELAY_LINKS)[CrystalNetwork.checkedTier(tier)],
                CrystalNetwork.CAPACITY[tier]);
    }
}
