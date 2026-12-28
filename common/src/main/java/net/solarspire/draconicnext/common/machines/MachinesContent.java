package net.solarspire.draconicnext.common.machines;

import net.solarspire.draconicnext.api.machines.MachineRules;
import net.solarspire.draconicnext.common.DEContent;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.EnergyEndpoints;
import net.solarspire.draconicnext.common.network.DEPayloads;
import net.solarspire.draconicnext.common.platform.Platform;
import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Draconium chest (ore-doubling furnace and crafting grid), stabilized spawner and mob souls, entity detectors,
 * celestial manipulator and the information tablet.
 */
public final class MachinesContent {
    public static final TagKey<Item> ORE_DOUBLING = TagKey.create(Registries.ITEM, DraconicNext.id("ore_doubling"));
    public static final TagKey<Item> CHEST_BLACKLIST = TagKey.create(Registries.ITEM, DraconicNext.id("draconium_chest_blacklist"));
    public static final ResourceKey<net.minecraft.world.item.enchantment.Enchantment> REAPER =
            ResourceKey.create(Registries.ENCHANTMENT, DraconicNext.id("enchant_reaper"));
    private static MachinesContent instance;
    /** Installed by the client setup; opens the information tablet screen. Servers keep the no-op. */
    public static volatile Runnable tabletOpener = () -> {};

    private final DEContent content;
    public final Map<String, Supplier<Block>> blocks = new LinkedHashMap<>();
    public final Supplier<DataComponentType<Identifier>> mobSoul;
    public final Supplier<DataComponentType<Integer>> spawnerTier;
    public final Supplier<DataComponentType<Integer>> chestColour;
    /** Auto feed mode carried by the chest item. */
    public final Supplier<DataComponentType<String>> chestSmeltMode;
    public final Supplier<DataComponentType<ChestContents>> chestContents;
    public final Supplier<DataComponentType<DetectorSettings>> detectorSettings;
    public final Supplier<Block> chest, spawner, detector, advancedDetector, celestial;
    public final Supplier<Item> mobSoulItem, infoTablet;
    public final Supplier<BlockEntityType<DraconiumChestBlockEntity>> chestEntity;
    public final Supplier<BlockEntityType<StabilizedSpawnerBlockEntity>> spawnerEntity;
    public final Supplier<BlockEntityType<EntityDetectorBlockEntity>> detectorEntity;
    public final Supplier<BlockEntityType<CelestialManipulatorBlockEntity>> celestialEntity;
    public final Supplier<MenuType<DraconiumChestMenu>> chestMenu;
    public final Supplier<MenuType<DetectorMenu>> detectorMenu;
    public final Supplier<MenuType<CelestialMenu>> celestialMenu;

    public MachinesContent(Platform platform, DEContent content) {
        if (instance != null) throw new IllegalStateException("Machines content registered twice");
        instance = this;
        this.content = content;
        mobSoul = component(platform, "mob_soul", Identifier.CODEC, Identifier.STREAM_CODEC);
        spawnerTier = component(platform, "spawner_tier", Codec.intRange(0, 3), ByteBufCodecs.VAR_INT);
        chestColour = component(platform, "chest_colour", Codec.intRange(0, 0xFFFFFF), ByteBufCodecs.VAR_INT);
        chestSmeltMode = component(platform, "chest_smelt_mode", Codec.STRING, ByteBufCodecs.STRING_UTF8);
        chestContents = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("chest_contents"), () -> DataComponentType.<ChestContents>builder()
                .persistent(ChestContents.CODEC).networkSynchronized(ChestContents.STREAM_CODEC).build());
        detectorSettings = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("detector_settings"), () -> DataComponentType.<DetectorSettings>builder()
                .persistent(DetectorSettings.CODEC).networkSynchronized(DetectorSettings.STREAM_CODEC).build());

        chest = block(platform, "draconium_chest", properties -> new DraconiumChestBlock(properties.strength(5, 20).sound(BlockSoundSets.METAL).noOcclusion()));
        content.items.put("draconium_chest", platform.register(Registries.ITEM, DraconicNext.id("draconium_chest"), () ->
                new DraconiumChestItem(chest.get(), itemProperties("draconium_chest").useBlockDescriptionPrefix())));
        spawner = block(platform, "draconic_spawner", properties -> new StabilizedSpawnerBlock(properties.strength(5, 20).noOcclusion()));
        content.items.put("draconic_spawner", platform.register(Registries.ITEM, DraconicNext.id("draconic_spawner"), () ->
                new StabilizedSpawnerItem(spawner.get(), itemProperties("draconic_spawner").useBlockDescriptionPrefix())));
        detector = block(platform, "entity_detector", properties -> new EntityDetectorBlock(properties.strength(5, 20).noOcclusion(), false));
        blockItem(platform, "entity_detector", detector);
        advancedDetector = block(platform, "entity_detector_advanced", properties -> new EntityDetectorBlock(properties.strength(5, 20).noOcclusion(), true));
        blockItem(platform, "entity_detector_advanced", advancedDetector);
        celestial = block(platform, "celestial_manipulator", properties -> new CelestialManipulatorBlock(properties.strength(5, 20).noOcclusion()));
        blockItem(platform, "celestial_manipulator", celestial);

        mobSoulItem = platform.register(Registries.ITEM, DraconicNext.id("mob_soul"), () -> new MobSoulItem(itemProperties("mob_soul")));
        content.items.put("mob_soul", mobSoulItem);
        infoTablet = platform.register(Registries.ITEM, DraconicNext.id("info_tablet"), () -> new InfoTabletItem(itemProperties("info_tablet").stacksTo(1).rarity(Rarity.UNCOMMON)));
        content.items.put("info_tablet", infoTablet);

        chestEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("draconium_chest"),
                () -> new BlockEntityType<>(DraconiumChestBlockEntity::new, Set.of(chest.get())));
        spawnerEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("draconic_spawner"),
                () -> new BlockEntityType<>(StabilizedSpawnerBlockEntity::new, Set.of(spawner.get())));
        detectorEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("entity_detector"),
                () -> new BlockEntityType<>(EntityDetectorBlockEntity::new, Set.of(detector.get(), advancedDetector.get())));
        celestialEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("celestial_manipulator"),
                () -> new BlockEntityType<>(CelestialManipulatorBlockEntity::new, Set.of(celestial.get())));

        chestMenu = platform.register(Registries.MENU, DraconicNext.id("draconium_chest"), () -> platform.createMenuType(DraconiumChestMenu::new));
        detectorMenu = platform.register(Registries.MENU, DraconicNext.id("entity_detector"), () -> platform.createMenuType(DetectorMenu::new));
        celestialMenu = platform.register(Registries.MENU, DraconicNext.id("celestial_manipulator"), () -> platform.createMenuType(CelestialMenu::new));

        EnergyEndpoints.register(chestEntity, (chest, side) -> chest.inputEnergy());
        EnergyEndpoints.register(detectorEntity, (detector, side) -> detector.inputEnergy());
        EnergyEndpoints.register(celestialEntity, (celestial, side) -> celestial.inputEnergy());
        DEPayloads.serverbound(DetectorFilterPayload.TYPE, DetectorFilterPayload.STREAM_CODEC, DetectorFilterPayload::handle);
    }

    public static MachinesContent get() { return Objects.requireNonNull(instance, "Machines content is not registered"); }
    public static MachineRules rules() { return DraconicNext.core().machineRules(); }
    public static MachinesConfig config() { return DraconicNext.config().tweaks().machines(); }

    /** Material item registered by the base content, e.g. {@code wyvern_core}. */
    public Item item(String name) { return content.items.get(name).get(); }
    /** Spawner/furnace tier of a core item: 0 draconic, 1 wyvern, 2 awakened, 3 chaotic; -1 for anything else. */
    public int coreTier(ItemStack stack) {
        if (stack.isEmpty()) return -1;
        String[] cores = {"draconic_core", "wyvern_core", "awakened_core", "chaotic_core"};
        for (int tier = 0; tier < cores.length; tier++) if (stack.is(item(cores[tier]))) return tier;
        return -1;
    }
    public ItemStack coreStack(int tier) {
        return new ItemStack(item(new String[]{"draconic_core", "wyvern_core", "awakened_core", "chaotic_core"}[Math.clamp(tier, 0, 3)]));
    }
    public ItemStack soul(net.minecraft.world.entity.EntityType<?> type) {
        var stack = new ItemStack(mobSoulItem.get());
        stack.set(mobSoul.get(), net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type));
        return stack;
    }

    private Supplier<Block> block(Platform platform, String name, Function<BlockBehaviour.Properties, Block> factory) {
        Supplier<Block> block = platform.register(Registries.BLOCK, DraconicNext.id(name),
                () -> factory.apply(BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, DraconicNext.id(name)))));
        blocks.put(name, block);
        content.blocks.put(name, block);
        return block;
    }
    private void blockItem(Platform platform, String name, Supplier<Block> block) {
        content.items.put(name, platform.register(Registries.ITEM, DraconicNext.id(name),
                () -> new net.minecraft.world.item.BlockItem(block.get(), itemProperties(name).useBlockDescriptionPrefix())));
    }
    private static Item.Properties itemProperties(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, DraconicNext.id(name)));
    }
    private static <T> Supplier<DataComponentType<T>> component(Platform platform, String name, Codec<T> codec,
            net.minecraft.network.codec.StreamCodec<? super net.minecraft.network.RegistryFriendlyByteBuf, T> stream) {
        return platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id(name),
                () -> DataComponentType.<T>builder().persistent(codec).networkSynchronized(stream).build());
    }
}
