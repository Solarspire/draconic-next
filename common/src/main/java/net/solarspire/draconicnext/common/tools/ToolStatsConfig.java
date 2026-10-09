package net.solarspire.draconicnext.common.tools;

import net.solarspire.draconicnext.api.tools.ToolStats;
import net.solarspire.draconicnext.api.tools.ToolType;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The {@code toolStats} configuration section (docs/next/gear.md): per tier {@code <tier>BaseCapacity},
 * {@code <tier>MaxReceive} and {@code <tier>EnergyPerOperation} for {@code wyvern}, {@code draconic} and {@code staff},
 * and per tool {@code <tool>MineSpeed}, {@code <tool>Damage} and {@code <tool>AttackSpeed}. Missing keys use the defaults;
 * unknown keys (including older ones such as {@code <tool>DigSpeed}) are ignored.
 */
public record ToolStatsConfig(Map<String, Double> values) {
    private static final Map<String, Double> DEFAULT_VALUES = defaults();
    public static final ToolStatsConfig DEFAULTS = new ToolStatsConfig(DEFAULT_VALUES);
    public static final Codec<ToolStatsConfig> CODEC = Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).comapFlatMap(map -> {
        Map<String, Double> merged = new LinkedHashMap<>(DEFAULT_VALUES);
        for (var entry : map.entrySet()) {
            if (!DEFAULT_VALUES.containsKey(entry.getKey())) continue;
            double value = entry.getValue();
            String key = entry.getKey();
            if (!Double.isFinite(value)) return DataResult.error(() -> key + " must be finite");
            if ((key.endsWith("Capacity") || key.endsWith("Receive")) && (value < 0 || value > 9.0E18)
                    || key.endsWith("EnergyPerOperation") && (value < 1 || value > 1.0E12)
                    || (key.endsWith("MineSpeed") || key.endsWith("Damage")) && (value < 0 || value > 10_000)
                    || key.endsWith("AttackSpeed") && (value < -4 || value > 20)) return DataResult.error(() -> key + " is out of range");
            merged.put(key, value);
        }
        return DataResult.success(new ToolStatsConfig(merged));
    }, ToolStatsConfig::values);

    public ToolStatsConfig { values = Collections.unmodifiableMap(new LinkedHashMap<>(values)); }
    public double get(String key) { return values.getOrDefault(key, DEFAULT_VALUES.getOrDefault(key, 0D)); }
    /** Tier energy settings: {@code wyvern}, {@code draconic} or {@code staff}. */
    public long capacity(String tier) { return (long) get(tier + "BaseCapacity"); }
    public long receive(String tier) { return (long) get(tier + "MaxReceive"); }
    public long operationCost(String tier) { return Math.max(1, (long) get(tier + "EnergyPerOperation")); }

    /** Base statistics for a registered tool name such as {@code wyvern_pick} or {@code draconic_staff_of_power}. */
    public ToolStats stats(String name) {
        return switch (name) {
            case "wyvern_pick" -> tool(ToolType.PICKAXE, 0, "wyvernPick");
            case "wyvern_shovel" -> tool(ToolType.SHOVEL, 0, "wyvernShovel");
            case "wyvern_axe" -> tool(ToolType.AXE, 0, "wyvernAxe");
            case "wyvern_sword" -> tool(ToolType.SWORD, 0, "wyvernSword");
            case "draconic_pick" -> tool(ToolType.PICKAXE, 1, "draconicPick");
            case "draconic_shovel" -> tool(ToolType.SHOVEL, 1, "draconicShovel");
            case "draconic_axe" -> tool(ToolType.AXE, 1, "draconicAxe");
            case "draconic_sword" -> tool(ToolType.SWORD, 1, "draconicSword");
            case "draconic_hoe" -> tool(ToolType.HOE, 1, "draconicHoe");
            case "draconic_staff_of_power" -> tool(ToolType.STAFF, 2, "staff");
            case "wyvern_spear" -> tool(ToolType.SPEAR, 0, "wyvernSpear");
            case "draconic_spear" -> tool(ToolType.SPEAR, 1, "draconicSpear");
            case "draconic_mace" -> tool(ToolType.MACE, 1, "draconicMace");
            default -> throw new IllegalArgumentException("Unknown tool " + name);
        };
    }
    private static final String[] TIERS = {"wyvern", "draconic", "staff"};
    private ToolStats tool(ToolType type, int tier, String prefix) {
        String energy = TIERS[tier];
        return new ToolStats(type, tier, get(prefix + "MineSpeed"), get(prefix + "Damage"), get(prefix + "AttackSpeed"),
                capacity(energy), receive(energy), operationCost(energy));
    }
    private static Map<String, Double> defaults() {
        Map<String, Double> map = new LinkedHashMap<>();
        // Energy and mine speeds of the 1.12.2 tools: 1024 per block or hit at every tier.
        tier(map, "wyvern", 4_000_000, 512_000, 1024);
        tier(map, "draconic", 16_000_000, 8_000_000, 1024);
        tier(map, "staff", 48_000_000, 16_000_000, 1024);
        put(map, "wyvernPick", 12, 7, -2.8);
        put(map, "wyvernShovel", 12, 6.5, -3.0);
        put(map, "wyvernAxe", 12, 13, -3.1);
        put(map, "wyvernSword", 20, 12, -2.3);
        put(map, "draconicPick", 18, 11, -2.7);
        put(map, "draconicShovel", 18, 10, -2.9);
        put(map, "draconicAxe", 18, 20, -3.0);
        put(map, "draconicSword", 20, 22, -2.1);
        put(map, "draconicHoe", 18, 8, -1.0);
        put(map, "staff", 60, 34, -2.8);
        // Spears and the mace mine nothing; the attack speed of a spear sets its jab interval (1 / (4 + speed) s).
        put(map, "wyvernSpear", 0, 10, -3.05);
        put(map, "draconicSpear", 0, 18, -2.95);
        put(map, "draconicMace", 0, 16, -3.2);
        return Collections.unmodifiableMap(map);
    }
    private static void tier(Map<String, Double> map, String tier, double capacity, double receive, double cost) {
        map.put(tier + "BaseCapacity", capacity); map.put(tier + "MaxReceive", receive); map.put(tier + "EnergyPerOperation", cost);
    }
    private static void put(Map<String, Double> map, String prefix, double digSpeed, double damage, double speed) {
        map.put(prefix + "MineSpeed", digSpeed); map.put(prefix + "Damage", damage); map.put(prefix + "AttackSpeed", speed);
    }
}
