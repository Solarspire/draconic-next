package net.solarspire.draconicnext.fabric;

import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditionType;
import net.minecraft.resources.RegistryOps;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.config.RecipeOption;

/** Condition {@code draconicnext:config}: loads a data file depending on a setting. */
record ConfigCondition(RecipeOption.Test check) implements ResourceCondition {
    static final ResourceConditionType<ConfigCondition> TYPE = ResourceConditionType.create(DraconicNext.id("config"),
            RecipeOption.Test.CODEC.xmap(ConfigCondition::new, ConfigCondition::check));
    @Override public ResourceConditionType<?> getType() { return TYPE; }
    @Override public boolean test(RegistryOps.RegistryInfoLookup registries) { return check.passes(); }
}
