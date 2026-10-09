package net.solarspire.draconicnext.common.item;

import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.minecraft.world.item.ItemStack;

/**
 * Items holding DE energy in the {@code portable_energy} component. Loaders expose every registered item implementing
 * this through their native item energy APIs, so new tools and armor need no loader changes.
 */
public interface EnergyItem {
    /** A detached store computed from the stack's components; mutating it does not change the stack. */
    EnergyStore detachedEnergy(ItemStack stack);
    /** A live view that writes energy changes back into the stack. */
    EnergyStore energy(ItemStack stack);
}
