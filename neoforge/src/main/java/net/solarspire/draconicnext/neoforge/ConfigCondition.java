package net.solarspire.draconicnext.neoforge;

import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.solarspire.draconicnext.common.config.RecipeOption;

/** Condition {@code draconicnext:config}: loads a data file depending on a setting. */
record ConfigCondition(RecipeOption.Test check) implements ICondition {
    static final MapCodec<ConfigCondition> CODEC = RecipeOption.Test.CODEC.xmap(ConfigCondition::new, ConfigCondition::check);
    @Override public boolean test(IContext context) { return check.passes(); }
    @Override public MapCodec<ConfigCondition> codec() { return CODEC; }
}
