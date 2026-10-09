package net.solarspire.draconicnext.common.world;

import net.solarspire.draconicnext.common.DEContent;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.platform.Platform;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import java.util.function.Supplier;

/**
 * World family: chaos islands (End feature), ender comets (End structure), the chaos shard atmosphere block,
 * draconium ore configuration toggles, the chaos island implosion and Ender Dragon tweaks.
 */
public final class WorldContent {
    public static final StructureType<EnderCometStructure> ENDER_COMET_TYPE = () -> EnderCometStructure.CODEC;
    public static final StructurePieceType ENDER_COMET_PIECE = EnderCometPiece::new;
    public static final PlacementModifierType<WorldToggleFilter> WORLD_TOGGLE = () -> WorldToggleFilter.CODEC;
    /** Chaos island implosion damage; data-driven type in {@code data/draconicnext/damage_type}. */
    public static final ResourceKey<DamageType> ISLAND_IMPLOSION = ResourceKey.create(Registries.DAMAGE_TYPE, DraconicNext.id("chaos_island_implosion"));
    public static final ResourceKey<PlacedFeature> CHAOS_ISLAND_PLACED = ResourceKey.create(Registries.PLACED_FEATURE, DraconicNext.id("chaos_island"));

    public final Supplier<Block> chaosShardAtmos;
    public final Supplier<ChaosIslandFeature> chaosIsland;
    /** The floating dragon heart (the item delivery entity); drawn by {@code DragonHeartRenderer}. */
    public final Supplier<net.minecraft.world.entity.EntityType<DragonHeartEntity>> heartEntity;

    public WorldContent(Platform platform, DEContent content) {
        chaosShardAtmos = platform.register(Registries.BLOCK, DraconicNext.id("chaos_shard_atmos"), () -> new AirBlock(
                BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, DraconicNext.id("chaos_shard_atmos")))
                        .air().noCollision().replaceable().noLootTable()));
        content.blocks.put("chaos_shard_atmos", chaosShardAtmos);
        chaosIsland = platform.register(Registries.FEATURE, DraconicNext.id("chaos_island"), () -> new ChaosIslandFeature(NoneFeatureConfiguration.CODEC));
        heartEntity = platform.register(Registries.ENTITY_TYPE, DraconicNext.id("dragon_heart"), () ->
                net.minecraft.world.entity.EntityType.Builder.<DragonHeartEntity>of(DragonHeartEntity::new, net.minecraft.world.entity.MobCategory.MISC)
                        .sized(1f, 1f).clientTrackingRange(16).updateInterval(2).fireImmune().noSummon()
                        .build(ResourceKey.create(Registries.ENTITY_TYPE, DraconicNext.id("dragon_heart"))));
        platform.register(Registries.STRUCTURE_TYPE, DraconicNext.id("ender_comet"), () -> ENDER_COMET_TYPE);
        platform.register(Registries.STRUCTURE_PIECE, DraconicNext.id("ender_comet"), () -> ENDER_COMET_PIECE);
        platform.register(Registries.PLACEMENT_MODIFIER_TYPE, DraconicNext.id("world_toggle"), () -> WORLD_TOGGLE);
    }
}
