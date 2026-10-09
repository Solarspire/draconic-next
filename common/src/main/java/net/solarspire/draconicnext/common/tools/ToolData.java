package net.solarspire.draconicnext.common.tools;

import net.solarspire.draconicnext.api.tools.ToolUpgrade;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import java.util.*;

/** Immutable item components of the tools family. Native transactions and packets replace whole values. */
public final class ToolData {
    private ToolData() {}
    /** Configuration profiles of every configurable item (tools, bows and armor). */
    public static final int PROFILES = 4;
    /** Older stacks may carry more profiles; extra ones are dropped on load. */
    private static final int STORED_PROFILES_LIMIT = 8;

    /** Installed upgrade levels keyed by {@link ToolUpgrade#id()}. */
    public record Upgrades(Map<String, Integer> levels) {
        public static final Upgrades EMPTY = new Upgrades(Map.of());
        public static final Codec<Upgrades> CODEC = Codec.unboundedMap(Codec.STRING.validate(id -> {
            try { ToolUpgrade.byId(id); return DataResult.success(id); }
            catch (IllegalArgumentException e) { return DataResult.error(e::getMessage); }
        }), Codec.intRange(0, 15)).xmap(Upgrades::new, Upgrades::levels);
        public static final StreamCodec<ByteBuf, Upgrades> STREAM_CODEC = ByteBufCodecs.<ByteBuf, String, Integer, Map<String, Integer>>map(
                HashMap::new, ByteBufCodecs.stringUtf8(32), ByteBufCodecs.VAR_INT, 16).map(Upgrades::new, Upgrades::levels);
        public Upgrades { levels = Map.copyOf(levels); }
        public int level(ToolUpgrade upgrade) { return levels.getOrDefault(upgrade.id(), 0); }
        public Upgrades with(ToolUpgrade upgrade, int level) {
            Map<String, Integer> copy = new HashMap<>(levels);
            if (level <= 0) copy.remove(upgrade.id()); else copy.put(upgrade.id(), level);
            return new Upgrades(copy);
        }
    }

    /** One named configuration profile; values are keyed by {@link ToolField#key()}. */
    public record Profile(String name, Map<String, Double> values) {
        public static final Codec<Profile> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.string(0, 32).optionalFieldOf("name", "").forGetter(Profile::name),
                Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("values", Map.of()).forGetter(Profile::values)
        ).apply(instance, Profile::new));
        public static final StreamCodec<ByteBuf, Profile> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(32), Profile::name,
                ByteBufCodecs.<ByteBuf, String, Double, Map<String, Double>>map(HashMap::new, ByteBufCodecs.stringUtf8(64), ByteBufCodecs.DOUBLE, 64), Profile::values,
                Profile::new);
        public static final Profile EMPTY = new Profile("", Map.of());
        public Profile {
            values = Map.copyOf(values);
            if (name.length() > 32) throw new IllegalArgumentException("Profile name too long");
        }
        public Profile with(String key, double value) {
            Map<String, Double> copy = new HashMap<>(values);
            copy.put(key, value);
            return new Profile(name, copy);
        }
        public Profile named(String newName) { return new Profile(newName, values); }
    }

    /** The selected profile and {@link #PROFILES} named profiles. Reading is lenient: the selection is clamped, extra profiles dropped. */
    public record Config(int selected, List<Profile> profiles) {
        public static final Config EMPTY = new Config(0, Collections.nCopies(PROFILES, Profile.EMPTY));
        public static final Codec<Config> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("selected", 0).forGetter(Config::selected),
                Profile.CODEC.listOf(0, STORED_PROFILES_LIMIT).optionalFieldOf("profiles", List.of()).forGetter(Config::profiles)
        ).apply(instance, Config::lenient));
        private static Config lenient(int selected, List<Profile> profiles) {
            return new Config(Math.clamp(selected, 0, PROFILES - 1), profiles.size() > PROFILES ? profiles.subList(0, PROFILES) : profiles);
        }
        public static final StreamCodec<ByteBuf, Config> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Config::selected,
                Profile.STREAM_CODEC.apply(ByteBufCodecs.list(PROFILES)), Config::profiles,
                Config::new);
        public Config {
            if (selected < 0 || selected >= PROFILES || profiles.size() > PROFILES) throw new IllegalArgumentException("Invalid tool configuration");
            List<Profile> padded = new ArrayList<>(profiles);
            while (padded.size() < PROFILES) padded.add(Profile.EMPTY);
            profiles = List.copyOf(padded);
        }
        public Profile current() { return profiles.get(selected); }
        public String name(int profile) {
            String name = profiles.get(profile).name();
            return name.isEmpty() ? "Profile " + (profile + 1) : name;
        }
        public Config withCurrent(Profile profile) {
            List<Profile> copy = new ArrayList<>(profiles);
            copy.set(selected, profile);
            return new Config(selected, copy);
        }
        public Config next() { return new Config((selected + 1) % PROFILES, profiles); }
    }
}
