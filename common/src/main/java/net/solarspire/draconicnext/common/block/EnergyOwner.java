package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.minecraft.core.Direction;

/** Minecraft ownership boundary; the energy store itself remains independent of Minecraft. */
public interface EnergyOwner {
    EnergyStore energy();
    default boolean acceptsEnergy(Direction side) { return true; }
    void setChanged();
}
