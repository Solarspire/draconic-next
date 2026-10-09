package net.solarspire.draconicnext.api.tools;

/**
 * Configured base statistics of one tool item. Tier 0 is wyvern, 1 draconic, 2 the Staff of Power. Energy values are
 * FE; the attack speed is the attribute modifier added to the player's base of 4; {@code operationCost} is the energy
 * unit every action cost is derived from.
 */
public record ToolStats(ToolType type, int tier, double miningSpeed, double attackDamage, double attackSpeed,
        long baseCapacity, long maxReceive, long operationCost) {
    public ToolStats {
        if (type == null || tier < 0 || tier > 2 || !Double.isFinite(miningSpeed) || miningSpeed < 0 || !Double.isFinite(attackDamage)
                || !Double.isFinite(attackSpeed) || baseCapacity < 0 || maxReceive < 0 || operationCost < 1) throw new IllegalArgumentException("Invalid tool stats");
    }
}
