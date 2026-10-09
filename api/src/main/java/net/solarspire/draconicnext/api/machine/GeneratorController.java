package net.solarspire.draconicnext.api.machine;

import net.solarspire.draconicnext.api.energy.EnergyStore;

/**
 * Fuel generator (docs/next/machines.md section 1): heat-dependent yield, a burn rate that follows how full the buffer
 * is, and a redstone pause. Fuel is measured in vanilla furnace burn ticks.
 */
public interface GeneratorController {
    int MAX_HEAT = 1000;
    /** Extract-only buffer; {@code limits().extract()} is the outward push budget per tick. */
    EnergyStore energy();
    /** True when a new fuel item should be consumed now. */
    boolean needsFuel(boolean redstonePowered);
    void refuel(int furnaceBurnTicks);
    /** Advances one tick and returns the energy generated. */
    long tick(boolean redstonePowered);
    /** Combustion heat, 0..{@link #MAX_HEAT}. */
    int heat();
    GeneratorState snapshot();
    void restore(GeneratorState state);
}
