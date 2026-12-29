package net.solarspire.draconicnext.common.config;

import com.google.gson.*;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/**
 * Validated server gameplay settings, published once as an immutable snapshot. Missing keys take their defaults and
 * unknown keys are ignored, so files written by older builds still load.
 */
public record DEConfig(Tweaks tweaks, EnergyNet energyNet, World world,
        net.solarspire.draconicnext.common.tools.ToolStatsConfig toolStats,
        net.solarspire.draconicnext.common.armor.ArmorSettings armor) {
    public static final String FILE_NAME = "draconicnext.json";
    public record Tweaks(int grinderEnergyPerHeart, double disenchanterCostMultiplier, double reactorOutputMultiplier,
            double reactorFuelUsageMultiplier, boolean disableLargeReactorBoom, double reactorExplosionScale, int reactorCollapseSkyRadius,
            net.solarspire.draconicnext.common.machines.MachinesConfig machines,
            net.solarspire.draconicnext.common.transport.TransportConfig transport,
            net.solarspire.draconicnext.common.guardian.GuardianConfig guardian, PackConfig pack) {
        public Tweaks {
            if (grinderEnergyPerHeart < 0) throw new IllegalArgumentException("grinderEnergyPerHeart must not be negative");
            if (reactorCollapseSkyRadius < 0 || reactorCollapseSkyRadius > 1_000_000) throw new IllegalArgumentException("reactorCollapseSkyRadius must be 0..1000000");
            for (double value : new double[]{disenchanterCostMultiplier, reactorOutputMultiplier, reactorFuelUsageMultiplier, reactorExplosionScale}) {
                if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Multipliers must be finite and non-negative");
            }
        }
        static final Tweaks DEFAULTS = new Tweaks(150, 1, 1, 1, false, 1, 10_000, net.solarspire.draconicnext.common.machines.MachinesConfig.DEFAULTS,
                net.solarspire.draconicnext.common.transport.TransportConfig.DEFAULTS, net.solarspire.draconicnext.common.guardian.GuardianConfig.DEFAULTS, PackConfig.DEFAULTS);
        static final Codec<Tweaks> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("grinderEnergyPerHeart").xmap(value -> value.orElse(DEFAULTS.grinderEnergyPerHeart), java.util.Optional::of).forGetter(Tweaks::grinderEnergyPerHeart),
                Codec.doubleRange(0, 1_000_000).optionalFieldOf("dissenchnaterCostMultiplier").xmap(value -> value.orElse(DEFAULTS.disenchanterCostMultiplier), java.util.Optional::of).forGetter(Tweaks::disenchanterCostMultiplier),
                Codec.doubleRange(0, 1_000_000).optionalFieldOf("reactorOutputMultiplier").xmap(value -> value.orElse(DEFAULTS.reactorOutputMultiplier), java.util.Optional::of).forGetter(Tweaks::reactorOutputMultiplier),
                Codec.doubleRange(0, 1_000_000).optionalFieldOf("reactorFuelUsageMultiplier").xmap(value -> value.orElse(DEFAULTS.reactorFuelUsageMultiplier), java.util.Optional::of).forGetter(Tweaks::reactorFuelUsageMultiplier),
                Codec.BOOL.optionalFieldOf("disableLargeReactorBoom").xmap(value -> value.orElse(DEFAULTS.disableLargeReactorBoom), java.util.Optional::of).forGetter(Tweaks::disableLargeReactorBoom),
                Codec.doubleRange(0, 10).optionalFieldOf("reactorExplosionScale").xmap(value -> value.orElse(DEFAULTS.reactorExplosionScale), java.util.Optional::of).forGetter(Tweaks::reactorExplosionScale),
                Codec.intRange(0, 1_000_000).optionalFieldOf("reactorCollapseSkyRadius").xmap(value -> value.orElse(DEFAULTS.reactorCollapseSkyRadius), java.util.Optional::of).forGetter(Tweaks::reactorCollapseSkyRadius),
                // Machine, transport, guardian and pack keys live flat in "tweaks".
                net.solarspire.draconicnext.common.machines.MachinesConfig.MAP_CODEC.forGetter(Tweaks::machines),
                net.solarspire.draconicnext.common.transport.TransportConfig.MAP_CODEC.forGetter(Tweaks::transport),
                net.solarspire.draconicnext.common.guardian.GuardianConfig.MAP_CODEC.forGetter(Tweaks::guardian),
                PackConfig.MAP_CODEC.forGetter(Tweaks::pack)
        ).apply(instance, Tweaks::new));
    }
    /** Energy network settings (docs/next/energy-network.md): wireless per-receiver rates and crystal capacities (basic, wyvern, draconic, chaotic). */
    public record EnergyNet(long basicWirelessMaxTransfer, long wyvernWirelessMaxTransfer, long draconicWirelessMaxTransfer,
            long chaoticWirelessMaxTransfer, java.util.List<Long> crystalCapacities) {
        public EnergyNet {
            for (long value : new long[]{basicWirelessMaxTransfer, wyvernWirelessMaxTransfer, draconicWirelessMaxTransfer, chaoticWirelessMaxTransfer}) {
                if (value < 0) throw new IllegalArgumentException("Wireless transfer rates must not be negative");
            }
            crystalCapacities = java.util.List.copyOf(crystalCapacities);
            if (crystalCapacities.size() != 4) throw new IllegalArgumentException("crystalCapacities requires 4 entries");
            for (long value : crystalCapacities) if (value < 0) throw new IllegalArgumentException("Crystal capacities must not be negative");
        }
        public long wirelessMaxTransfer(int tier) {
            return switch (tier) { case 0 -> basicWirelessMaxTransfer; case 1 -> wyvernWirelessMaxTransfer; case 3 -> chaoticWirelessMaxTransfer; default -> draconicWirelessMaxTransfer; };
        }
        public long crystalCapacity(int tier) { return crystalCapacities.get(tier); }
        static final EnergyNet DEFAULTS = new EnergyNet(40_000, 300_000, 2_000_000, 12_000_000,
                java.util.List.of(5_000_000L, 30_000_000L, 180_000_000L, 1_000_000_000L));
        static final Codec<EnergyNet> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.optionalFieldOf("basicWirelessMaxTransfer").xmap(value -> value.orElse(DEFAULTS.basicWirelessMaxTransfer), java.util.Optional::of).forGetter(EnergyNet::basicWirelessMaxTransfer),
                Codec.LONG.optionalFieldOf("wyvernWirelessMaxTransfer").xmap(value -> value.orElse(DEFAULTS.wyvernWirelessMaxTransfer), java.util.Optional::of).forGetter(EnergyNet::wyvernWirelessMaxTransfer),
                Codec.LONG.optionalFieldOf("draconicWirelessMaxTransfer").xmap(value -> value.orElse(DEFAULTS.draconicWirelessMaxTransfer), java.util.Optional::of).forGetter(EnergyNet::draconicWirelessMaxTransfer),
                Codec.LONG.optionalFieldOf("chaoticWirelessMaxTransfer").xmap(value -> value.orElse(DEFAULTS.chaoticWirelessMaxTransfer), java.util.Optional::of).forGetter(EnergyNet::chaoticWirelessMaxTransfer),
                Codec.LONG.listOf().optionalFieldOf("crystalCapacities").xmap(value -> value.orElse(DEFAULTS.crystalCapacities), java.util.Optional::of).forGetter(EnergyNet::crystalCapacities)
        ).apply(instance, EnergyNet::new));
    }
    /** World generation switches, chaos island and comet placement, and the Ender Dragon extras. */
    public record World(boolean worldGenEnabled, boolean disableOreSpawnOverworld, boolean disableOreSpawnEnd,
            boolean disableOreSpawnNether, boolean generateEnderComets, boolean generateChaosIslands, boolean chaosIslandVoidMode,
            int cometRarity, int chaosIslandSeparation, int chaosIslandYOffset, int chaosIslandSize,
            boolean disableChaosIslandExplosion, boolean dragonEggSpawnOverride, int dragonDustDrop,
            net.solarspire.draconicnext.common.world.scar.BlastScarConfig blastScar, OreGenConfig oreGen) {
        public World {
            if (cometRarity < 500 || cometRarity > 1_000_000) throw new IllegalArgumentException("cometRarity must be 500..1000000");
            if (chaosIslandSeparation < 500 || chaosIslandSeparation > 1_000_000) throw new IllegalArgumentException("chaosIslandSeparation must be 500..1000000");
            if (chaosIslandYOffset < -50 || chaosIslandYOffset > 150) throw new IllegalArgumentException("chaosIslandYOffset must be -50..150");
            if (chaosIslandSize < 40 || chaosIslandSize > 320) throw new IllegalArgumentException("chaosIslandSize must be 40..320");
            if (dragonDustDrop < 0) throw new IllegalArgumentException("dragonDustDrop must not be negative");
        }
        static final World DEFAULTS = new World(true, false, false, false, true, true, false, 4000, 10000, 0, 200, false, true, 24,
                net.solarspire.draconicnext.common.world.scar.BlastScarConfig.DEFAULTS, OreGenConfig.DEFAULTS);
        static final Codec<World> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.BOOL.optionalFieldOf("worldGenEnabled").xmap(value -> value.orElse(DEFAULTS.worldGenEnabled), java.util.Optional::of).forGetter(World::worldGenEnabled),
                Codec.BOOL.optionalFieldOf("disableOreSpawnOverworld").xmap(value -> value.orElse(DEFAULTS.disableOreSpawnOverworld), java.util.Optional::of).forGetter(World::disableOreSpawnOverworld),
                Codec.BOOL.optionalFieldOf("disableOreSpawnEnd").xmap(value -> value.orElse(DEFAULTS.disableOreSpawnEnd), java.util.Optional::of).forGetter(World::disableOreSpawnEnd),
                Codec.BOOL.optionalFieldOf("disableOreSpawnNether").xmap(value -> value.orElse(DEFAULTS.disableOreSpawnNether), java.util.Optional::of).forGetter(World::disableOreSpawnNether),
                Codec.BOOL.optionalFieldOf("generateEnderComets").xmap(value -> value.orElse(DEFAULTS.generateEnderComets), java.util.Optional::of).forGetter(World::generateEnderComets),
                Codec.BOOL.optionalFieldOf("generateChaosIslands").xmap(value -> value.orElse(DEFAULTS.generateChaosIslands), java.util.Optional::of).forGetter(World::generateChaosIslands),
                Codec.BOOL.optionalFieldOf("chaosIslandVoidMode").xmap(value -> value.orElse(DEFAULTS.chaosIslandVoidMode), java.util.Optional::of).forGetter(World::chaosIslandVoidMode),
                Codec.intRange(500, 1_000_000).optionalFieldOf("cometRarity").xmap(value -> value.orElse(DEFAULTS.cometRarity), java.util.Optional::of).forGetter(World::cometRarity),
                Codec.intRange(500, 1_000_000).optionalFieldOf("chaosIslandSeparation").xmap(value -> value.orElse(DEFAULTS.chaosIslandSeparation), java.util.Optional::of).forGetter(World::chaosIslandSeparation),
                Codec.intRange(-50, 150).optionalFieldOf("chaosIslandYOffset").xmap(value -> value.orElse(DEFAULTS.chaosIslandYOffset), java.util.Optional::of).forGetter(World::chaosIslandYOffset),
                Codec.intRange(40, 320).optionalFieldOf("chaosIslandSize").xmap(value -> value.orElse(DEFAULTS.chaosIslandSize), java.util.Optional::of).forGetter(World::chaosIslandSize),
                Codec.BOOL.optionalFieldOf("disableChaosIslandExplosion").xmap(value -> value.orElse(DEFAULTS.disableChaosIslandExplosion), java.util.Optional::of).forGetter(World::disableChaosIslandExplosion),
                Codec.BOOL.optionalFieldOf("dragonEggSpawnOverride").xmap(value -> value.orElse(DEFAULTS.dragonEggSpawnOverride), java.util.Optional::of).forGetter(World::dragonEggSpawnOverride),
                Codec.intRange(0, 10_000).optionalFieldOf("dragonDustDrop").xmap(value -> value.orElse(DEFAULTS.dragonDustDrop), java.util.Optional::of).forGetter(World::dragonDustDrop),
                // Blast scar and ore keys live flat in "world".
                net.solarspire.draconicnext.common.world.scar.BlastScarConfig.MAP_CODEC.forGetter(World::blastScar),
                OreGenConfig.MAP_CODEC.forGetter(World::oreGen)
        ).apply(instance, World::new));
    }
    public static final DEConfig DEFAULTS = new DEConfig(Tweaks.DEFAULTS, EnergyNet.DEFAULTS, World.DEFAULTS,
            net.solarspire.draconicnext.common.tools.ToolStatsConfig.DEFAULTS, net.solarspire.draconicnext.common.armor.ArmorSettings.DEFAULTS);
    public static final Codec<DEConfig> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Tweaks.CODEC.optionalFieldOf("tweaks").xmap(value -> value.orElse(Tweaks.DEFAULTS), java.util.Optional::of).forGetter(DEConfig::tweaks),
            EnergyNet.CODEC.optionalFieldOf("energyNet").xmap(value -> value.orElse(EnergyNet.DEFAULTS), java.util.Optional::of).forGetter(DEConfig::energyNet),
            World.CODEC.optionalFieldOf("world").xmap(value -> value.orElse(World.DEFAULTS), java.util.Optional::of).forGetter(DEConfig::world),
            net.solarspire.draconicnext.common.tools.ToolStatsConfig.CODEC.optionalFieldOf("toolStats").xmap(value -> value.orElse(net.solarspire.draconicnext.common.tools.ToolStatsConfig.DEFAULTS), java.util.Optional::of).forGetter(DEConfig::toolStats),
            net.solarspire.draconicnext.common.armor.ArmorSettings.CODEC.optionalFieldOf("armor").xmap(value -> value.orElse(net.solarspire.draconicnext.common.armor.ArmorSettings.DEFAULTS), java.util.Optional::of).forGetter(DEConfig::armor)
    ).apply(instance, DEConfig::new));
    private static final String[] COMMENTS = {
            "grinderEnergyPerHeart: grinder energy per heart (2 health) of the target, added to a fixed cost per kill.",
            "dissenchnaterCostMultiplier: multiplies the disenchanter level cost.",
            "reactorOutputMultiplier / reactorFuelUsageMultiplier: reactor generation and fuel conversion rates.",
            "disableLargeReactorBoom: replace the large reactor explosion with a small lava burst.",
            "reactorExplosionScale: scales the large reactor explosion radius (0 to 10).",
            "reactorCollapseSkyRadius: blocks around a collapsing reactor (its last 20 seconds) within which players of the same dimension see the sky distort and flash white at detonation, fading with distance (0 to 1000000, 0 disables; default 10000)."};

    /** Parses settings; missing keys use defaults, unknown keys are ignored, invalid values are rejected. */
    public static DEConfig parse(String json) {
        JsonElement element;
        try { element = JsonParser.parseString(json); }
        catch (JsonParseException e) { throw new IllegalArgumentException("Malformed JSON: " + e.getMessage(), e); }
        return CODEC.parse(JsonOps.INSTANCE, element).getOrThrow(IllegalArgumentException::new);
    }
    public static String write(DEConfig config) {
        var json = CODEC.encodeStart(JsonOps.INSTANCE, config).getOrThrow(IllegalStateException::new).getAsJsonObject();
        var comments = new JsonArray();
        for (String comment : COMMENTS) comments.add(comment);
        for (String comment : net.solarspire.draconicnext.common.machines.MachinesConfig.COMMENTS) comments.add(comment);
        for (String comment : net.solarspire.draconicnext.common.transport.TransportConfig.COMMENTS) comments.add(comment);
        for (String comment : net.solarspire.draconicnext.common.guardian.GuardianConfig.COMMENTS) comments.add(comment);
        for (String comment : PackConfig.COMMENTS) comments.add(comment);
        comment(json, "tweaks", comments);
        var energyNetComments = new JsonArray();
        energyNetComments.add("*WirelessMaxTransfer: maximum energy per wireless receiver per tick for each wireless crystal tier.");
        energyNetComments.add("crystalCapacities: energy capacity of basic, wyvern, draconic and chaotic crystals (4 entries).");
        comment(json, "energyNet", energyNetComments);
        var worldComments = new JsonArray();
        worldComments.add("worldGenEnabled: false disables ALL Draconic Next world generation.");
        worldComments.add("disableOreSpawnOverworld / disableOreSpawnEnd / disableOreSpawnNether: disable draconium ore per dimension.");
        worldComments.add("generateEnderComets / cometRarity: Ender Comets have a 1 in cometRarity chance per End chunk (500 to 1000000); their heads point toward the nearest Chaos Island.");
        worldComments.add("generateChaosIslands / chaosIslandSeparation: Chaos Islands sit on a grid at every multiple of this many blocks on X and Z (e.g. 10000, 0 / 10000, 10000); none at the origin (500 to 1000000).");
        worldComments.add("chaosIslandVoidMode: only the chaos crystal and guardian fight spawn; no island blocks are placed.");
        worldComments.add("chaosIslandYOffset (-50 to 150; the chaos crystal sits at Y 88 + offset) / chaosIslandSize (island radius in blocks, 40 to 320).");
        worldComments.add("disableChaosIslandExplosion: breaking the chaos crystal no longer destroys the island.");
        worldComments.add("dragonEggSpawnOverride: a dragon egg spawns every time the dragon is killed, not only the first time.");
        worldComments.add("dragonDustDrop: draconium dust the Ender Dragon sheds in four fountains while dying (0 to 10000; the first kill of a world sheds 50% more).");
        for (String comment : net.solarspire.draconicnext.common.world.scar.BlastScarConfig.COMMENTS) worldComments.add(comment);
        for (String comment : OreGenConfig.COMMENTS) worldComments.add(comment);
        comment(json, "world", worldComments);
        var armorComments = new JsonArray();
        for (String comment : net.solarspire.draconicnext.common.armor.ArmorSettings.COMMENTS) armorComments.add(comment);
        comment(json, "armor", armorComments);
        return new GsonBuilder().setPrettyPrinting().create().toJson(json) + System.lineSeparator();
    }
    private static void comment(JsonObject json, String section, JsonArray lines) {
        if (json.get(section) instanceof JsonObject object) object.add("_comment", lines);
    }
    /**
     * The file text with every option it lacks added at its current value, so settings of a newer build show up in an
     * older file; null when nothing is missing. Values and unknown keys already in the file are kept.
     */
    public static String complete(String text, DEConfig config) {
        JsonObject file = JsonParser.parseString(text).getAsJsonObject();
        if (!addMissing(file, JsonParser.parseString(write(config)).getAsJsonObject())) return null;
        return new GsonBuilder().setPrettyPrinting().create().toJson(file) + System.lineSeparator();
    }
    private static boolean addMissing(JsonObject file, JsonObject full) {
        boolean added = false;
        for (var entry : full.entrySet()) {
            JsonElement present = file.get(entry.getKey());
            if (present instanceof JsonObject inner && entry.getValue() instanceof JsonObject wanted) added |= addMissing(inner, wanted);
            else if (present == null) { file.add(entry.getKey(), entry.getValue()); added = true; }
        }
        // The help text describes every option, so it follows the options that were added.
        if (added && full.has("_comment")) file.add("_comment", full.get("_comment"));
        return added;
    }
    /** Fails startup with the file location rather than running with partly applied settings. */
    public static DEConfig load(Path directory) {
        Path file = directory.resolve(FILE_NAME);
        try {
            if (Files.notExists(file)) {
                Files.createDirectories(directory);
                Files.writeString(file, write(DEFAULTS), StandardCharsets.UTF_8);
                return DEFAULTS;
            }
            String text = Files.readString(file, StandardCharsets.UTF_8);
            DEConfig config = parse(text);
            String completed = complete(text, config);
            if (completed != null) {
                try { Files.writeString(file, completed, StandardCharsets.UTF_8); }
                catch (IOException readOnly) { /* The settings are loaded; only the new options stay unlisted. */ }
            }
            return config;
        } catch (IOException | IllegalArgumentException e) {
            throw new IllegalStateException("Invalid Draconic Next configuration " + file.toAbsolutePath() + ": " + e.getMessage(), e);
        }
    }
}
