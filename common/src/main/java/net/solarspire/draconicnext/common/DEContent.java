package net.solarspire.draconicnext.common;

import net.solarspire.draconicnext.common.block.CrystalRelayBlock;
import net.solarspire.draconicnext.common.block.CrystalBlockEntity;
import net.solarspire.draconicnext.common.block.FusionBlock;
import net.solarspire.draconicnext.common.block.FusionCoreBlockEntity;
import net.solarspire.draconicnext.common.block.FusionInjectorBlockEntity;
import net.solarspire.draconicnext.common.block.GeneratorBlock;
import net.solarspire.draconicnext.common.block.GeneratorBlockEntity;
import net.solarspire.draconicnext.common.block.DraconiumOreBlock;
import net.solarspire.draconicnext.common.block.PotentiometerBlock;
import net.solarspire.draconicnext.common.block.RainSensorBlock;
import net.solarspire.draconicnext.common.block.EnergyInfuserBlock;
import net.solarspire.draconicnext.common.block.EnergyInfuserBlockEntity;
import net.solarspire.draconicnext.common.loot.DraconiumDustFunction;
import net.solarspire.draconicnext.common.recipe.FusionRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.solarspire.draconicnext.common.item.CrystalBinderItem;
import net.solarspire.draconicnext.common.item.CapacitorItem;
import net.solarspire.draconicnext.common.item.PortableEnergyData;
import net.solarspire.draconicnext.common.platform.Platform;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public final class DEContent {
    public static final java.util.List<String> GUARDIAN_TRACKS = java.util.List.of("incantation", "eyes_in_the_void", "goliath", "unraveling", "balefire");
    public final Map<net.solarspire.draconicnext.common.menu.MachineMenu.Kind,
            Supplier<net.minecraft.world.inventory.MenuType<net.solarspire.draconicnext.common.menu.MachineMenu>>> menus = new java.util.EnumMap<>(net.solarspire.draconicnext.common.menu.MachineMenu.Kind.class);
    public final Map<String, Supplier<Block>> blocks = new LinkedHashMap<>();
    public final Map<String, Supplier<Item>> items = new LinkedHashMap<>();
    public final Supplier<BlockEntityType<CrystalBlockEntity>> relayEntity;
    public final Supplier<DataComponentType<GlobalPos>> binderTarget;
    public final Supplier<DataComponentType<PortableEnergyData>> portableEnergy;
    public final Supplier<RecipeType<FusionRecipe>> fusionType;
    public final Supplier<RecipeSerializer<FusionRecipe>> fusionSerializer;
    public final Supplier<BlockEntityType<FusionCoreBlockEntity>> fusionCoreEntity;
    public final Supplier<BlockEntityType<FusionInjectorBlockEntity>> fusionInjectorEntity;
    public final Supplier<BlockEntityType<GeneratorBlockEntity>> generatorEntity;
    public final Supplier<BlockEntityType<net.solarspire.draconicnext.common.block.GrinderBlockEntity>> grinderEntity;
    public final Supplier<BlockEntityType<net.solarspire.draconicnext.common.block.FlowGateBlockEntity>> flowGateEntity;
    public final Supplier<DataComponentType<net.solarspire.draconicnext.common.item.FlowSettings>> flowSettings;
    public final Supplier<BlockEntityType<EnergyInfuserBlockEntity>> infuserEntity;
    public final Supplier<BlockEntityType<net.solarspire.draconicnext.common.block.EnergyCoreBlockEntity>> energyCoreEntity;
    public final Supplier<BlockEntityType<net.solarspire.draconicnext.common.block.EnergyStabilizerBlockEntity>> stabilizerEntity;
    public final Supplier<BlockEntityType<net.solarspire.draconicnext.common.block.EnergyPylonBlockEntity>> pylonEntity;
    public final Supplier<BlockEntityType<net.solarspire.draconicnext.common.block.EnergyCorePartBlockEntity>> energyPartEntity;
    public final Supplier<BlockEntityType<net.solarspire.draconicnext.common.block.CreativeEnergyBlockEntity>> creativeEnergyEntity;
    public final Supplier<net.solarspire.draconicnext.common.particle.CustomParticleOptions.Type> customParticle;
    public final Supplier<BlockEntityType<net.solarspire.draconicnext.common.block.ParticleGeneratorBlockEntity>> particleGeneratorEntity;
    public final Supplier<net.minecraft.world.inventory.MenuType<net.solarspire.draconicnext.common.menu.ParticleMenu>> particleMenu;
    public final Supplier<net.minecraft.world.inventory.MenuType<net.solarspire.draconicnext.common.menu.FusionBuilderMenu>> fusionBuilderMenu;
    public final Supplier<DataComponentType<net.solarspire.draconicnext.api.machine.ParticleSettings>> particleSettings;
    public final Supplier<DataComponentType<net.solarspire.draconicnext.common.item.DislocatorDestination>> dislocatorDestination;
    public final Supplier<DataComponentType<Boolean>> magnetEnabled;
    public final Supplier<net.minecraft.sounds.SoundEvent> portalSound;
    public final Supplier<BlockEntityType<net.solarspire.draconicnext.common.block.DislocatorPedestalBlockEntity>> pedestalEntity;
    public final Supplier<BlockEntityType<net.solarspire.draconicnext.common.block.DisenchanterBlockEntity>> disenchanterEntity;

    /** Feature families constructed after the base content, in dependency order. */
    public final net.solarspire.draconicnext.common.reactor.ReactorContent reactor;
    public final net.solarspire.draconicnext.common.world.WorldContent world;
    public final net.solarspire.draconicnext.common.transport.TransportContent transport;

    public DEContent(Platform platform) {
        flowSettings = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("flow_settings"), () ->
                DataComponentType.<net.solarspire.draconicnext.common.item.FlowSettings>builder().persistent(net.solarspire.draconicnext.common.item.FlowSettings.CODEC)
                        .networkSynchronized(net.solarspire.draconicnext.common.item.FlowSettings.STREAM_CODEC).build());
        for (String name : new String[]{"flux_gate", "fluid_gate"}) {
            Supplier<Block> block = platform.register(Registries.BLOCK, DraconicNext.id(name), () -> new net.solarspire.draconicnext.common.block.FlowGateBlock(blockProperties(name).strength(5, 20).noOcclusion(), name.equals("fluid_gate")));
            blocks.put(name, block); blockItem(platform, name, block);
        }
        flowGateEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("flow_gate"), () -> new BlockEntityType<>(
                net.solarspire.draconicnext.common.block.FlowGateBlockEntity::new, java.util.Set.of(blocks.get("flux_gate").get(), blocks.get("fluid_gate").get())));
        portalSound = platform.register(Registries.SOUND_EVENT, DraconicNext.id("portal"), () -> net.minecraft.sounds.SoundEvent.createVariableRangeEvent(DraconicNext.id("portal")));
        for (String track : GUARDIAN_TRACKS) {
            String sound = "guardian_" + track, item = "record_" + sound;
            platform.register(Registries.SOUND_EVENT, DraconicNext.id(sound), () -> net.minecraft.sounds.SoundEvent.createVariableRangeEvent(DraconicNext.id(sound)));
            items.put(item, platform.register(Registries.ITEM, DraconicNext.id(item), () -> new Item(itemProperties(item).stacksTo(1).rarity(Rarity.RARE)
                    .jukeboxPlayable(ResourceKey.create(Registries.JUKEBOX_SONG, DraconicNext.id(sound))))));
        }
        dislocatorDestination = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("dislocator_destination"), () ->
                DataComponentType.<net.solarspire.draconicnext.common.item.DislocatorDestination>builder()
                        .persistent(net.solarspire.draconicnext.common.item.DislocatorDestination.CODEC)
                        .networkSynchronized(net.solarspire.draconicnext.common.item.DislocatorDestination.STREAM_CODEC).build());
        magnetEnabled = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("magnet_enabled"), () ->
                DataComponentType.<Boolean>builder().persistent(com.mojang.serialization.Codec.BOOL).networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.BOOL).build());
        customParticle = platform.register(Registries.PARTICLE_TYPE, DraconicNext.id("custom"), net.solarspire.draconicnext.common.particle.CustomParticleOptions.Type::new);
        fusionBuilderMenu = platform.register(Registries.MENU, DraconicNext.id("fusion_builder"), () -> platform.createMenuType(net.solarspire.draconicnext.common.menu.FusionBuilderMenu::new));
        particleMenu = platform.register(Registries.MENU, DraconicNext.id("particle_generator"), () -> platform.createMenuType(net.solarspire.draconicnext.common.menu.ParticleMenu::new));
        particleSettings = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("particle_settings"), () ->
                DataComponentType.<net.solarspire.draconicnext.api.machine.ParticleSettings>builder()
                        .persistent(net.solarspire.draconicnext.common.particle.ParticleSettingsCodec.CODEC)
                        .networkSynchronized(net.solarspire.draconicnext.common.particle.ParticleSettingsCodec.STREAM_CODEC).build());
        for (var kind : net.solarspire.draconicnext.common.menu.MachineMenu.Kind.values()) {
            menus.put(kind, platform.register(Registries.MENU, DraconicNext.id(kind.id), () -> platform.createMenuType((id, inventory) -> new net.solarspire.draconicnext.common.menu.MachineMenu(kind, id, inventory))));
        }
        platform.register(Registries.LOOT_FUNCTION_TYPE, DraconicNext.id("draconium_dust"), () -> DraconiumDustFunction.CODEC);
        fusionType = platform.register(Registries.RECIPE_TYPE, DraconicNext.id("fusion"), () -> new RecipeType<>() {
            @Override public String toString() { return "draconicnext:fusion"; }
        });
        fusionSerializer = platform.register(Registries.RECIPE_SERIALIZER, DraconicNext.id("fusion"),
                () -> new RecipeSerializer<>(FusionRecipe.CODEC, FusionRecipe.STREAM_CODEC));
        binderTarget = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("binder_target"),
                () -> DataComponentType.<GlobalPos>builder().persistent(GlobalPos.CODEC).networkSynchronized(GlobalPos.STREAM_CODEC).build());
        portableEnergy = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("portable_energy"),
                () -> DataComponentType.<PortableEnergyData>builder().persistent(PortableEnergyData.CODEC).networkSynchronized(PortableEnergyData.STREAM_CODEC)
                        // Charge changes every bow shot, mined block or capacitor tick; that must not re-equip the held item.
                        .ignoreSwapAnimation().build());
        for (int tier = 0; tier < 3; tier++) {
            int itemTier = tier;
            String name = new String[]{"wyvern", "draconic", "creative"}[tier] + "_capacitor";
            items.put(name, platform.register(Registries.ITEM, DraconicNext.id(name), () ->
                    new CapacitorItem(itemProperties(name).stacksTo(1).component(portableEnergy.get(), PortableEnergyData.EMPTY), itemTier)));
        }
        for (String name : new String[]{"draconium_dust", "draconium_ingot", "draconic_ingot", "draconic_core",
                "wyvern_core", "awakened_core", "chaotic_core", "wyvern_energy_core", "draconic_energy_core",
                "dragon_heart", "draconium_nugget", "awakened_nugget"}) {
            items.put(name, platform.register(Registries.ITEM, DraconicNext.id(name), () -> new Item(itemProperties(name))));
        }
        items.put("dislocator", platform.register(Registries.ITEM, DraconicNext.id("dislocator"), () ->
                new net.solarspire.draconicnext.common.item.DislocatorItem(itemProperties("dislocator").durability(32).repairable(items.get("draconium_ingot").get()))));
        for (String name : new String[]{"magnet_basic", "magnet_advanced"}) {
            items.put(name, platform.register(Registries.ITEM, DraconicNext.id(name), () -> new net.solarspire.draconicnext.common.item.MagnetItem(
                    itemProperties(name).stacksTo(1).component(magnetEnabled.get(), false), name.equals("magnet_advanced"))));
        }
        for (String name : new String[]{"draconium_block", "charged_draconium_block", "draconic_block", "infused_obsidian"}) {
            Supplier<Block> block = platform.register(Registries.BLOCK, DraconicNext.id(name),
                    () -> new Block(blockProperties(name).strength(name.equals("infused_obsidian") ? 100 : 10, 2000).sound(BlockSoundSets.METAL)));
            blocks.put(name, block);
            blockItem(platform, name, block);
        }
        for (String name : new String[]{"draconium_ore", "nether_draconium_ore", "end_draconium_ore"}) {
            Supplier<Block> block = platform.register(Registries.BLOCK, DraconicNext.id(name),
                    () -> new DraconiumOreBlock(blockProperties(name).strength(10, 20).requiresCorrectToolForDrops()));
            blocks.put(name, block);
            blockItem(platform, name, block);
        }
        for (int tier = 0; tier < 4; tier++) {
            int crystalTier = tier;
            String name = "relay_crystal_" + new String[]{"basic", "wyvern", "draconic", "chaotic"}[tier];
            Supplier<Block> block = platform.register(Registries.BLOCK, DraconicNext.id(name),
                    () -> new CrystalRelayBlock(blockProperties(name).strength(5, 20).noOcclusion(), crystalTier));
            blocks.put(name, block);
            blockItem(platform, name, block);
        }
        for (int tier = 0; tier < 4; tier++) {
            int crystalTier = tier;
            String name = "direct_crystal_" + new String[]{"basic", "wyvern", "draconic", "chaotic"}[tier];
            Supplier<Block> block = platform.register(Registries.BLOCK, DraconicNext.id(name), () ->
                    new CrystalRelayBlock(blockProperties(name).strength(5, 20).noOcclusion(), crystalTier, true));
            blocks.put(name, block); blockItem(platform, name, block);
        }
        relayEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("relay_crystal"),
                () -> new BlockEntityType<>(CrystalBlockEntity::new,
                        blocks.entrySet().stream().filter(e -> e.getKey().startsWith("relay_crystal_") || e.getKey().startsWith("direct_crystal_")).map(e -> e.getValue().get()).collect(Collectors.toSet())));
        items.put("crystal_binder", platform.register(Registries.ITEM, DraconicNext.id("crystal_binder"),
                () -> new CrystalBinderItem(itemProperties("crystal_binder").stacksTo(1))));
        for (int tier = -1; tier < 4; tier++) {
            int machineTier = tier;
            String name = tier < 0 ? "fusion_crafting_core" : "fusion_crafting_injector_" + new String[]{"basic", "wyvern", "draconic", "chaotic"}[tier];
            Supplier<Block> block = platform.register(Registries.BLOCK, DraconicNext.id(name),
                    () -> new FusionBlock(blockProperties(name).strength(5, 20), machineTier));
            blocks.put(name, block);
            blockItem(platform, name, block);
        }
        fusionCoreEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("fusion_crafting_core"),
                () -> new BlockEntityType<>(FusionCoreBlockEntity::new, java.util.Set.of(blocks.get("fusion_crafting_core").get())));
        fusionInjectorEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("fusion_crafting_injector"),
                () -> new BlockEntityType<>(FusionInjectorBlockEntity::new, blocks.entrySet().stream()
                        .filter(e -> e.getKey().startsWith("fusion_crafting_injector_")).map(e -> e.getValue().get()).collect(Collectors.toSet())));
        Supplier<Block> disenchanter = platform.register(Registries.BLOCK, DraconicNext.id("diss_enchanter"), () -> new net.solarspire.draconicnext.common.block.DisenchanterBlock(blockProperties("diss_enchanter").strength(5, 20)));
        blocks.put("diss_enchanter", disenchanter); blockItem(platform, "diss_enchanter", disenchanter);
        disenchanterEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("diss_enchanter"), () -> new BlockEntityType<>(net.solarspire.draconicnext.common.block.DisenchanterBlockEntity::new, java.util.Set.of(disenchanter.get())));
        Supplier<Block> generator = platform.register(Registries.BLOCK, DraconicNext.id("generator"), () -> new GeneratorBlock(blockProperties("generator").strength(5, 20)));
        Supplier<Block> grinder = platform.register(Registries.BLOCK, DraconicNext.id("grinder"), () -> new net.solarspire.draconicnext.common.block.GrinderBlock(blockProperties("grinder").strength(5, 20)));
        blocks.put("grinder", grinder); blockItem(platform, "grinder", grinder);
        grinderEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("grinder"), () -> new BlockEntityType<>(net.solarspire.draconicnext.common.block.GrinderBlockEntity::new, java.util.Set.of(grinder.get())));
        blocks.put("generator", generator);
        blockItem(platform, "generator", generator);
        generatorEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("generator"),
                () -> new BlockEntityType<>(GeneratorBlockEntity::new, java.util.Set.of(generator.get())));
        Supplier<Block> infuser = platform.register(Registries.BLOCK, DraconicNext.id("energy_infuser"),
                () -> new EnergyInfuserBlock(blockProperties("energy_infuser").strength(5, 20)));
        blocks.put("energy_infuser", infuser); blockItem(platform, "energy_infuser", infuser);
        infuserEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("energy_infuser"),
                () -> new BlockEntityType<>(EnergyInfuserBlockEntity::new, java.util.Set.of(infuser.get())));
        Supplier<Block> potentiometer = platform.register(Registries.BLOCK, DraconicNext.id("potentiometer"),
                () -> new PotentiometerBlock(blockProperties("potentiometer").strength(2).noOcclusion().noCollision()));
        blocks.put("potentiometer", potentiometer); blockItem(platform, "potentiometer", potentiometer);
        Supplier<Block> rainSensor = platform.register(Registries.BLOCK, DraconicNext.id("rain_sensor"),
                () -> new RainSensorBlock(blockProperties("rain_sensor").strength(2).noOcclusion()));
        blocks.put("rain_sensor", rainSensor); blockItem(platform, "rain_sensor", rainSensor);
        for (var kind : net.solarspire.draconicnext.common.block.EnergyStructureBlock.Kind.values()) {
            String name = switch (kind) { case CORE -> "energy_storage_core"; case STABILIZER -> "energy_core_stabilizer";
                case PYLON -> "energy_pylon"; case PART -> "energy_core_part"; case CREATIVE -> "creative_rf_source"; };
            Supplier<Block> block = platform.register(Registries.BLOCK, DraconicNext.id(name), () ->
                    new net.solarspire.draconicnext.common.block.EnergyStructureBlock(blockProperties(name).strength(5, 20).noOcclusion(), kind));
            blocks.put(name, block);
            if (kind != net.solarspire.draconicnext.common.block.EnergyStructureBlock.Kind.PART) blockItem(platform, name, block);
        }
        // A formed pylon's glass: no item; it drops and picks as glass.
        Supplier<Block> pylonLens = platform.register(Registries.BLOCK, DraconicNext.id("energy_pylon_lens"), () ->
                new net.solarspire.draconicnext.common.block.PylonLensBlock(BlockBehaviour.Properties.ofFullCopy(net.minecraft.world.level.block.Blocks.GLASS)
                        .sound(net.minecraft.world.level.block.sounds.BlockSoundSets.STONE)
                        .setId(ResourceKey.create(Registries.BLOCK, DraconicNext.id("energy_pylon_lens")))));
        blocks.put("energy_pylon_lens", pylonLens);
        energyCoreEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("energy_storage_core"), () ->
                new BlockEntityType<>(net.solarspire.draconicnext.common.block.EnergyCoreBlockEntity::new, java.util.Set.of(blocks.get("energy_storage_core").get())));
        stabilizerEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("energy_core_stabilizer"), () ->
                new BlockEntityType<>(net.solarspire.draconicnext.common.block.EnergyStabilizerBlockEntity::new, java.util.Set.of(blocks.get("energy_core_stabilizer").get())));
        pylonEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("energy_pylon"), () ->
                new BlockEntityType<>(net.solarspire.draconicnext.common.block.EnergyPylonBlockEntity::new, java.util.Set.of(blocks.get("energy_pylon").get())));
        energyPartEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("energy_core_part"), () ->
                new BlockEntityType<>(net.solarspire.draconicnext.common.block.EnergyCorePartBlockEntity::new, java.util.Set.of(blocks.get("energy_core_part").get())));
        creativeEnergyEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("creative_rf_source"), () ->
                new BlockEntityType<>(net.solarspire.draconicnext.common.block.CreativeEnergyBlockEntity::new, java.util.Set.of(blocks.get("creative_rf_source").get())));
        Supplier<Block> particleGenerator = platform.register(Registries.BLOCK, DraconicNext.id("particle_generator"), () ->
                new net.solarspire.draconicnext.common.block.ParticleGeneratorBlock(blockProperties("particle_generator").strength(5, 20).noOcclusion()));
        blocks.put("particle_generator", particleGenerator); blockItem(platform, "particle_generator", particleGenerator);
        particleGeneratorEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("particle_generator"), () ->
                new BlockEntityType<>(net.solarspire.draconicnext.common.block.ParticleGeneratorBlockEntity::new, java.util.Set.of(particleGenerator.get())));
        Supplier<Block> inhibitor = platform.register(Registries.BLOCK, DraconicNext.id("item_dislocation_inhibitor"), () ->
                new Block(blockProperties("item_dislocation_inhibitor").strength(5, 20)));
        blocks.put("item_dislocation_inhibitor", inhibitor); blockItem(platform, "item_dislocation_inhibitor", inhibitor);
        Supplier<Block> pedestal = platform.register(Registries.BLOCK, DraconicNext.id("dislocator_pedestal"), () ->
                new net.solarspire.draconicnext.common.block.DislocatorPedestalBlock(blockProperties("dislocator_pedestal").strength(5, 20).noOcclusion()));
        blocks.put("dislocator_pedestal", pedestal); blockItem(platform, "dislocator_pedestal", pedestal);
        pedestalEntity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("dislocator_pedestal"), () ->
                new BlockEntityType<>(net.solarspire.draconicnext.common.block.DislocatorPedestalBlockEntity::new, java.util.Set.of(pedestal.get())));
        new net.solarspire.draconicnext.common.tools.ToolsContent(platform, this);
        new net.solarspire.draconicnext.common.armor.ArmorContent(platform, this);
        reactor = new net.solarspire.draconicnext.common.reactor.ReactorContent(platform, this);
        new net.solarspire.draconicnext.common.wireless.WirelessContent(platform, this);
        world = new net.solarspire.draconicnext.common.world.WorldContent(platform, this);
        transport = new net.solarspire.draconicnext.common.transport.TransportContent(platform, this);
        new net.solarspire.draconicnext.common.machines.MachinesContent(platform, this);
        new net.solarspire.draconicnext.common.guardian.GuardianContent(platform, this);
        // Two tabs, as in the original: gear (tools, weapons, bows, armor, upgrade keys) and everything else.
        platform.registerCreativeTab(DraconicNext.id("gear"), Component.translatable("itemGroup.draconicnext.gear"),
                // The fully charged Staff of Power (its second creative variant).
                () -> net.solarspire.draconicnext.common.item.CreativeVariants.of(items.get("draconic_staff_of_power").get())
                        .get(Math.min(1, net.solarspire.draconicnext.common.item.CreativeVariants.of(items.get("draconic_staff_of_power").get()).size() - 1)),
                accept -> items.values().stream().map(Supplier::get).filter(DEContent::gear)
                        .forEach(item -> net.solarspire.draconicnext.common.item.CreativeVariants.of(item).forEach(accept)));
        platform.registerCreativeTab(DraconicNext.id("blocks_and_items"),
                Component.translatable("itemGroup.draconicnext.blocks_and_items"),
                () -> new ItemStack(items.get("chaotic_core").get()),
                accept -> items.values().stream().map(Supplier::get).filter(item -> !gear(item))
                        .forEach(item -> net.solarspire.draconicnext.common.item.CreativeVariants.of(item).forEach(accept)));
    }

    /** Items of the gear creative tab. */
    static boolean gear(Item item) {
        return item instanceof net.solarspire.draconicnext.common.tools.ToolItem || item instanceof net.solarspire.draconicnext.common.tools.ToolUpgradeItem
                || item instanceof net.solarspire.draconicnext.common.tools.CreativeExchangerItem
                || item instanceof net.solarspire.draconicnext.common.armor.DraconicBowItem
                || item instanceof net.solarspire.draconicnext.common.armor.DraconicArmorItem;
    }

    private void blockItem(Platform platform, String name, Supplier<Block> block) {
        items.put(name, platform.register(Registries.ITEM, DraconicNext.id(name),
                () -> new BlockItem(block.get(), itemProperties(name).useBlockDescriptionPrefix())));
    }
    private static Item.Properties itemProperties(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, DraconicNext.id(name)));
    }
    private static BlockBehaviour.Properties blockProperties(String name) {
        return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, DraconicNext.id(name)));
    }
}
