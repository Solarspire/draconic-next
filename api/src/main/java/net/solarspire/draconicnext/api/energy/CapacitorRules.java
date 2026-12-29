package net.solarspire.draconicnext.api.energy;

/** Portable energy policy of the capacitors, independent of inventory and loader APIs (docs/next/gear.md). */
public interface CapacitorRules {
    /** Where an item sits relative to the capacitor's owner. */
    enum Slot { WORN, HELD, HOTBAR, INVENTORY }

    /** Store of a capacitor tier (0 wyvern, 1 draconic, 2 creative) with {@code capacityLevel} capacity upgrades. */
    EnergyStore create(int tier, int capacityLevel);
    /** The same for tiers 0 and 1, with another capacity before upgrades. */
    EnergyStore create(int tier, int capacityLevel, long baseCapacity);
    /** Highest capacity upgrade level of a tier (0 for creative). */
    int maxCapacityLevel(int tier);
    /** Number of charging modes; mode 0 is off. */
    int modes();
    int cycleMode(int mode);
    boolean shouldCharge(int mode, Slot slot);
    /**
     * Order in which candidate items are charged. {@code fill} is each candidate's charge fraction, or a negative value
     * when unknown; full items (fraction 1 or more) are left out, unknown ones go last, the rest emptiest first.
     */
    int[] chargeOrder(double[] fill);
}
