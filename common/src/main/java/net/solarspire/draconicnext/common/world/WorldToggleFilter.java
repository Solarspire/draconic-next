package net.solarspire.draconicnext.common.world;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.config.DEConfig;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementFilter;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;
import java.util.function.Predicate;

/**
 * Placement filter {@code draconicnext:world_toggle} that applies the world generation config switches at
 * generation time, so static placed-feature JSON follows the loaded configuration.
 */
public final class WorldToggleFilter extends PlacementFilter {
    public enum Toggle implements StringRepresentable {
        OVERWORLD_ORE("overworld_ore", world -> !world.disableOreSpawnOverworld()),
        NETHER_ORE("nether_ore", world -> !world.disableOreSpawnNether()),
        END_ORE("end_ore", world -> !world.disableOreSpawnEnd()),
        CHAOS_ISLAND("chaos_island", DEConfig.World::generateChaosIslands),
        ENDER_COMET("ender_comet", DEConfig.World::generateEnderComets);

        public static final StringRepresentable.EnumCodec<Toggle> CODEC = StringRepresentable.fromEnum(Toggle::values);
        private final String name;
        private final Predicate<DEConfig.World> enabled;

        Toggle(String name, Predicate<DEConfig.World> enabled) {
            this.name = name;
            this.enabled = enabled;
        }

        public boolean enabled() {
            DEConfig.World world = DraconicNext.config().world();
            return world.worldGenEnabled() && enabled.test(world);
        }

        private boolean ore() { return this == OVERWORLD_ORE || this == NETHER_ORE || this == END_ORE; }

        @Override public String getSerializedName() { return name; }
    }

    public static final MapCodec<WorldToggleFilter> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Toggle.CODEC.fieldOf("toggle").forGetter(filter -> filter.toggle)
    ).apply(instance, WorldToggleFilter::new));

    private final Toggle toggle;

    public WorldToggleFilter(Toggle toggle) { this.toggle = toggle; }

    @Override protected boolean shouldPlace(PlacementContext context, RandomSource random, BlockPos pos) {
        return toggle.enabled() && (!toggle.ore() || DraconicNext.config().world().oreGen().allows(context.getLevel().getLevel().dimension().identifier()));
    }

    @Override public PlacementModifierType<?> type() { return WorldContent.WORLD_TOGGLE; }
}
