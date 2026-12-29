package net.solarspire.draconicnext.common.config;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.StringRepresentable;
import net.solarspire.draconicnext.common.DraconicNext;
import java.util.function.Predicate;

/**
 * Settings that switch datapack recipes. Both loaders register this as their condition {@code draconicnext:config}:
 * {@code {"option": "hardMode", "value": true}} loads a file only while the option has that value.
 */
public enum RecipeOption implements StringRepresentable {
    HARD_MODE("hardMode", PackConfig::hardMode),
    CLEAR_DATA_RECIPES("clearDataRecipes", PackConfig::clearDataRecipes);

    private final String key;
    private final Predicate<PackConfig> value;
    RecipeOption(String key, Predicate<PackConfig> value) { this.key = key; this.value = value; }
    @Override public String getSerializedName() { return key; }

    /** The loader-independent part of the condition. */
    public record Test(RecipeOption option, boolean value) {
        public static final MapCodec<Test> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                StringRepresentable.fromEnum(RecipeOption::values).fieldOf("option").forGetter(Test::option),
                Codec.BOOL.optionalFieldOf("value", true).forGetter(Test::value)
        ).apply(instance, Test::new));
        public boolean passes() { return option.value.test(DraconicNext.config().tweaks().pack()) == value; }
    }
}
