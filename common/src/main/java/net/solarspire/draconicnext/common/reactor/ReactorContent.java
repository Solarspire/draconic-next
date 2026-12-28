package net.solarspire.draconicnext.common.reactor;

import net.solarspire.draconicnext.common.DEContent;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.EnergyEndpoints;
import net.solarspire.draconicnext.common.platform.Platform;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import java.util.Set;
import java.util.function.Supplier;

/** Draconic reactor: chaos fuel items, stabilizer parts, core, stabilizers and energy injectors. */
public final class ReactorContent {
    public static final String[] CHAOS = {"chaos_shard", "chaos_fragment_large", "chaos_fragment_medium", "chaos_fragment_small"};
    public static final String[] PARTS = {"reactor_stabilizer_frame", "reactor_inner_rotor", "reactor_outer_rotor", "reactor_rotor_assembly", "reactor_focus_ring"};
    public final Supplier<Block> core, stabilizer, injector;
    public final Supplier<BlockEntityType<ReactorCoreBlockEntity>> coreEntity;
    public final Supplier<BlockEntityType<ReactorComponentBlockEntity>> componentEntity;
    public final Supplier<MenuType<ReactorMenu>> menu;
    public final Supplier<DataComponentType<ReactorFuel>> fuel;
    /** The core hum and the detonation blast ({@code fusion_explosion}). */
    public final Supplier<SoundEvent> coreSound, explosionSound;

    public ReactorContent(Platform platform, DEContent content) {
        for (String name : CHAOS) {
            content.items.put(name, platform.register(Registries.ITEM, DraconicNext.id(name), () -> new Item(item(name).rarity(Rarity.EPIC))));
        }
        for (String name : PARTS) content.items.put(name, platform.register(Registries.ITEM, DraconicNext.id(name), () -> new Item(item(name))));
        fuel = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("reactor_fuel"), () ->
                DataComponentType.<ReactorFuel>builder().persistent(ReactorFuel.CODEC).networkSynchronized(ReactorFuel.STREAM_CODEC).build());
        core = block(platform, content, "reactor_core", () -> new ReactorCoreBlock(block("reactor_core").strength(25, 2000).noOcclusion().sound(BlockSoundSets.METAL)));
        stabilizer = block(platform, content, "reactor_stabilizer", () -> new ReactorComponentBlock(block("reactor_stabilizer").strength(25, 2000).noOcclusion().sound(BlockSoundSets.METAL), false));
        injector = block(platform, content, "reactor_injector", () -> new ReactorComponentBlock(block("reactor_injector").strength(25, 2000).noOcclusion().sound(BlockSoundSets.METAL), true));
        coreEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("reactor_core"), () -> new BlockEntityType<>(ReactorCoreBlockEntity::new, Set.of(core.get())));
        componentEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("reactor_component"), () ->
                new BlockEntityType<>(ReactorComponentBlockEntity::new, Set.of(stabilizer.get(), injector.get())));
        coreSound = platform.register(Registries.SOUND_EVENT, DraconicNext.id("core_sound"), () -> SoundEvent.createVariableRangeEvent(DraconicNext.id("core_sound")));
        explosionSound = platform.register(Registries.SOUND_EVENT, DraconicNext.id("reactor_explosion"), () -> SoundEvent.createVariableRangeEvent(DraconicNext.id("reactor_explosion")));
        menu = platform.register(Registries.MENU, DraconicNext.id("reactor"), () -> platform.createMenuType(ReactorMenu::new));
        // Injectors accept energy on every face except the one aimed at the core. Stabilizers only push the reservoir out, so nothing can pull from them.
        EnergyEndpoints.register(componentEntity, (component, side) -> side != null && component.acceptsEnergy(side) ? component.energy() : null);
        net.solarspire.draconicnext.common.network.DEPayloads.clientbound(ReactorCollapsePayload.TYPE, ReactorCollapsePayload.STREAM_CODEC,
                payload -> net.solarspire.draconicnext.common.reactor.client.ReactorCollapse.accept(payload));
    }
    private static Supplier<Block> block(Platform platform, DEContent content, String name, Supplier<Block> factory) {
        Supplier<Block> block = platform.register(Registries.BLOCK, DraconicNext.id(name), factory);
        content.blocks.put(name, block);
        content.items.put(name, platform.register(Registries.ITEM, DraconicNext.id(name), () -> new BlockItem(block.get(), item(name).useBlockDescriptionPrefix())));
        return block;
    }
    private static Item.Properties item(String name) { return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, DraconicNext.id(name))); }
    private static BlockBehaviour.Properties block(String name) { return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, DraconicNext.id(name))); }
}
