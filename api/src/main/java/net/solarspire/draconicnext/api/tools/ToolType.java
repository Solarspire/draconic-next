package net.solarspire.draconicnext.api.tools;

/** Behaviour families of the wyvern/draconic tools, weapons and the Staff of Power. */
public enum ToolType {
    PICKAXE(true, false, false), SHOVEL(true, false, false), AXE(true, false, false), SWORD(false, true, true), HOE(false, false, false),
    STAFF(true, true, true), SPEAR(false, true, false), MACE(false, true, false);

    private final boolean mining, weapon, sweeps;
    ToolType(boolean mining, boolean weapon, boolean sweeps) { this.mining = mining; this.weapon = weapon; this.sweeps = sweeps; }
    /** Mining tools have dig speed, the dig area and the junk filter. */
    public boolean mining() { return mining; }
    /** Weapons take attack damage upgrades and have a reaper level. */
    public boolean weapon() { return weapon; }
    /** Weapons with an attack area (sweep). Spears pierce and maces smash instead. */
    public boolean sweeps() { return sweeps; }
}
