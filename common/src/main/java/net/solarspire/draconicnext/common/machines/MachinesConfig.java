package net.solarspire.draconicnext.common.machines;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import java.util.List;

/**
 * Machine settings stored flat inside the {@code tweaks} object of {@code draconicnext.json}. Item and entity
 * entries are registry ids; item entries may name a tag with a leading {@code #}. See docs/next/machines.md.
 */
public record MachinesConfig(int soulDropChance, int passiveSoulDropChance, List<String> spawnerList, boolean spawnerListWhiteList,
        boolean allowBossSouls, List<Integer> spawnerIntervals, List<String> oreDoublingBlacklist, List<String> chestBlackList,
        double entityDetectorPowerModifier, boolean disableLoudCelestialManipulator) {
    public MachinesConfig {
        if (soulDropChance < 1 || passiveSoulDropChance < 1) throw new IllegalArgumentException("Soul drop chances must be at least 1");
        if (spawnerIntervals.size() != 4) throw new IllegalArgumentException("spawnerIntervals needs four values: basic, wyvern, draconic and chaotic");
        for (int interval : spawnerIntervals) if (interval < 10 || interval > Short.MAX_VALUE) throw new IllegalArgumentException("spawnerIntervals must be between 10 and 32767");
        if (!Double.isFinite(entityDetectorPowerModifier) || entityDetectorPowerModifier < 0) throw new IllegalArgumentException("entityDetectorPowerModifier must be finite and non-negative");
        for (String id : spawnerList) if (Identifier.tryParse(id) == null) throw new IllegalArgumentException("Invalid spawnerList entity id: " + id);
        for (String id : oreDoublingBlacklist) if (Identifier.tryParse(id.startsWith("#") ? id.substring(1) : id) == null) throw new IllegalArgumentException("Invalid oreDoublingBlacklist entry: " + id);
        for (String id : chestBlackList) if (Identifier.tryParse(id.startsWith("#") ? id.substring(1) : id) == null) throw new IllegalArgumentException("Invalid chestBlackList entry: " + id);
        spawnerList = List.copyOf(spawnerList); spawnerIntervals = List.copyOf(spawnerIntervals);
        oreDoublingBlacklist = List.copyOf(oreDoublingBlacklist); chestBlackList = List.copyOf(chestBlackList);
    }
    public static final MachinesConfig DEFAULTS = new MachinesConfig(600, 900, List.of(), false, false,
            List.of(300, 200, 120, 60), List.of(), List.of(), 1, false);
    public static final MapCodec<MachinesConfig> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.intRange(1, Integer.MAX_VALUE).optionalFieldOf("soulDropChance").xmap(value -> value.orElse(DEFAULTS.soulDropChance), java.util.Optional::of).forGetter(MachinesConfig::soulDropChance),
            Codec.intRange(1, Integer.MAX_VALUE).optionalFieldOf("passiveSoulDropChance").xmap(value -> value.orElse(DEFAULTS.passiveSoulDropChance), java.util.Optional::of).forGetter(MachinesConfig::passiveSoulDropChance),
            Codec.STRING.listOf().optionalFieldOf("spawnerList").xmap(value -> value.orElse(DEFAULTS.spawnerList), java.util.Optional::of).forGetter(MachinesConfig::spawnerList),
            Codec.BOOL.optionalFieldOf("spawnerListWhiteList").xmap(value -> value.orElse(DEFAULTS.spawnerListWhiteList), java.util.Optional::of).forGetter(MachinesConfig::spawnerListWhiteList),
            Codec.BOOL.optionalFieldOf("allowBossSouls").xmap(value -> value.orElse(DEFAULTS.allowBossSouls), java.util.Optional::of).forGetter(MachinesConfig::allowBossSouls),
            Codec.INT.listOf().optionalFieldOf("spawnerIntervals").xmap(value -> value.orElse(DEFAULTS.spawnerIntervals), java.util.Optional::of).forGetter(MachinesConfig::spawnerIntervals),
            Codec.STRING.listOf().optionalFieldOf("oreDoublingBlacklist").xmap(value -> value.orElse(DEFAULTS.oreDoublingBlacklist), java.util.Optional::of).forGetter(MachinesConfig::oreDoublingBlacklist),
            Codec.STRING.listOf().optionalFieldOf("chestBlackList").xmap(value -> value.orElse(DEFAULTS.chestBlackList), java.util.Optional::of).forGetter(MachinesConfig::chestBlackList),
            Codec.doubleRange(0, 1_000_000).optionalFieldOf("entityDetectorPowerModifier").xmap(value -> value.orElse(DEFAULTS.entityDetectorPowerModifier), java.util.Optional::of).forGetter(MachinesConfig::entityDetectorPowerModifier),
            Codec.BOOL.optionalFieldOf("disableLoudCelestialManipulator").xmap(value -> value.orElse(DEFAULTS.disableLoudCelestialManipulator), java.util.Optional::of).forGetter(MachinesConfig::disableLoudCelestialManipulator)
    ).apply(instance, MachinesConfig::new));
    public static final String[] COMMENTS = {
            "soulDropChance / passiveSoulDropChance: each Reaper level rolls once with a 1 in {value} chance for mobs (animals) to drop a soul.",
            "spawnerList: entity ids (e.g. minecraft:wither) that never drop souls and are not spawned by the Stabilized Spawner.",
            "spawnerListWhiteList: treat spawnerList as a whitelist instead of a blacklist.",
            "allowBossSouls: allow boss souls to drop. Use with caution!",
            "spawnerIntervals: base ticks between batches for Basic, Wyvern, Draconic and Chaotic spawners (each delay varies by 20%).",
            "oreDoublingBlacklist: item ids or #tags that never get the Draconium Chest's bonus ore yield.",
            "chestBlackList: item ids or #tags that cannot be stored in the Draconium Chest.",
            "entityDetectorPowerModifier: multiplies the entity detector scan energy cost; 0 disables the cost.",
            "disableLoudCelestialManipulator: greatly reduce the range of the Celestial Manipulator's sound effects."};

    /** spawnerList black/whitelist shared by soul drops and the spawner. */
    public boolean allowsEntity(EntityType<?> type) {
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
        return spawnerList.contains(id) == spawnerListWhiteList;
    }
    public boolean doublingBlocked(ItemStack stack) { return matches(oreDoublingBlacklist, stack); }
    public boolean chestBlocked(ItemStack stack) { return matches(chestBlackList, stack); }
    private static boolean matches(List<String> entries, ItemStack stack) {
        if (entries.isEmpty() || stack.isEmpty()) return false;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        for (String entry : entries) {
            if (entry.startsWith("#")) {
                Identifier tag = Identifier.tryParse(entry.substring(1));
                if (tag != null && stack.is(TagKey.create(Registries.ITEM, tag))) return true;
            } else if (entry.equals(id)) return true;
        }
        return false;
    }
}
