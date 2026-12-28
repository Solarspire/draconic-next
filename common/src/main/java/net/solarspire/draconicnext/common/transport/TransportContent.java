package net.solarspire.draconicnext.common.transport;

import net.solarspire.draconicnext.common.DEContent;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.network.DEPayloads;
import net.solarspire.draconicnext.common.platform.Platform;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Transport family: advanced and bound dislocators, dislocator receptacle portals, placed items, the ender energy
 * manipulator and the magnet filter component. Registry names are unchanged.
 */
public final class TransportContent {
    private static TransportContent instance;
    public final Supplier<DataComponentType<AdvancedDislocatorData>> advancedData;
    public final Supplier<DataComponentType<BoundLink>> boundLink;
    public final Supplier<DataComponentType<MagnetFilter>> magnetFilter;
    public final Supplier<Item> advancedDislocator, boundDislocator, p2pDislocator, playerDislocator, manipulator;
    public final Supplier<Block> receptacle, portal, placedItem;
    public final Supplier<BlockEntityType<DislocatorReceptacleBlockEntity>> receptacleEntity;
    public final Supplier<BlockEntityType<DislocatorPortalBlockEntity>> portalEntity;
    public final Supplier<BlockEntityType<PlacedItemBlockEntity>> placedItemEntity;
    public final Supplier<EntityType<EnderEnergyManipulatorEntity>> manipulatorEntity;
    public final Supplier<RecipeSerializer<DislocatorCloneRecipe>> cloneSerializer;

    public TransportContent(Platform platform, DEContent content) {
        instance = this;
        advancedData = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("advanced_dislocator"), () ->
                DataComponentType.<AdvancedDislocatorData>builder().persistent(AdvancedDislocatorData.CODEC).networkSynchronized(AdvancedDislocatorData.STREAM_CODEC).build());
        boundLink = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("bound_link"), () ->
                DataComponentType.<BoundLink>builder().persistent(BoundLink.CODEC).networkSynchronized(BoundLink.STREAM_CODEC).build());
        magnetFilter = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("magnet_filter"), () ->
                DataComponentType.<MagnetFilter>builder().persistent(MagnetFilter.CODEC).networkSynchronized(MagnetFilter.STREAM_CODEC).build());

        advancedDislocator = item(platform, "dislocator_advanced", () -> new AdvancedDislocatorItem(item("dislocator_advanced").stacksTo(1)));
        content.items.put("dislocator_advanced", advancedDislocator);
        // The linked form is only created by using the pair/player items, so it stays out of the creative tab.
        boundDislocator = item(platform, "dislocator_bound", () -> new BoundDislocatorItem(item("dislocator_bound").stacksTo(1).rarity(Rarity.RARE)));
        p2pDislocator = item(platform, "dislocator_p2p", () -> new UnboundDislocatorItem(item("dislocator_p2p").stacksTo(1).rarity(Rarity.RARE), false));
        content.items.put("dislocator_p2p", p2pDislocator);
        playerDislocator = item(platform, "dislocator_player", () -> new UnboundDislocatorItem(item("dislocator_player").stacksTo(1).rarity(Rarity.RARE), true));
        content.items.put("dislocator_player", playerDislocator);
        manipulator = item(platform, "ender_energy_manipulator", () -> new EnderEnergyManipulatorItem(item("ender_energy_manipulator").stacksTo(8)));
        content.items.put("ender_energy_manipulator", manipulator);

        receptacle = platform.register(Registries.BLOCK, DraconicNext.id("dislocator_receptacle"), () ->
                new DislocatorReceptacleBlock(block("dislocator_receptacle").strength(5, 10).sound(BlockSoundSets.STONE)));
        content.blocks.put("dislocator_receptacle", receptacle);
        content.items.put("dislocator_receptacle", item(platform, "dislocator_receptacle", () -> new BlockItem(receptacle.get(), item("dislocator_receptacle").useBlockDescriptionPrefix())));
        portal = platform.register(Registries.BLOCK, DraconicNext.id("portal"), () -> new DislocatorPortalBlock(block("portal")
                .strength(-1, 3_600_000).noCollision().noOcclusion().noLootTable().sound(BlockSoundSets.GLASS).pushReaction(PushReaction.IMMOVEABLE)));
        content.blocks.put("portal", portal);
        placedItem = platform.register(Registries.BLOCK, DraconicNext.id("placed_item"), () ->
                new PlacedItemBlock(block("placed_item").strength(1.5f, 10).noOcclusion().noLootTable().sound(BlockSoundSets.STONE).pushReaction(PushReaction.POPPED)));
        content.blocks.put("placed_item", placedItem);

        receptacleEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("dislocator_receptacle"), () ->
                new BlockEntityType<>(DislocatorReceptacleBlockEntity::new, Set.of(receptacle.get())));
        portalEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("portal"), () ->
                new BlockEntityType<>(DislocatorPortalBlockEntity::new, Set.of(portal.get())));
        placedItemEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("placed_item"), () ->
                new BlockEntityType<>(PlacedItemBlockEntity::new, Set.of(placedItem.get())));
        manipulatorEntity = platform.register(Registries.ENTITY_TYPE, DraconicNext.id("ender_energy_manipulator"), () ->
                EntityType.Builder.<EnderEnergyManipulatorEntity>of(EnderEnergyManipulatorEntity::new, MobCategory.MISC).sized(.5f, .5f)
                        .clientTrackingRange(10).fireImmune().noSummon()
                        .build(ResourceKey.create(Registries.ENTITY_TYPE, DraconicNext.id("ender_energy_manipulator"))));
        cloneSerializer = platform.register(Registries.RECIPE_SERIALIZER, DraconicNext.id("dislocator_clone"), () -> DislocatorCloneRecipe.SERIALIZER);

        DEPayloads.serverbound(AdvancedDislocatorPayload.TYPE, AdvancedDislocatorPayload.STREAM_CODEC, AdvancedDislocatorPayload::handle);
        DEPayloads.serverbound(BoundLinkQueryPayload.TYPE, BoundLinkQueryPayload.STREAM_CODEC, BoundLinkQueryPayload::handle);
        DEPayloads.clientbound(BoundLinkInfoPayload.TYPE, BoundLinkInfoPayload.STREAM_CODEC, BoundLinkInfoPayload::handle);
        DEPayloads.serverbound(PlaceItemPayload.TYPE, PlaceItemPayload.STREAM_CODEC, PlaceItemPayload::handle);
    }
    public static TransportContent get() { return Objects.requireNonNull(instance, "Transport content is not registered"); }

    private static Supplier<Item> item(Platform platform, String name, Supplier<Item> factory) {
        return platform.register(Registries.ITEM, DraconicNext.id(name), factory);
    }
    private static Item.Properties item(String name) { return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, DraconicNext.id(name))); }
    private static BlockBehaviour.Properties block(String name) { return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, DraconicNext.id(name))); }
}
