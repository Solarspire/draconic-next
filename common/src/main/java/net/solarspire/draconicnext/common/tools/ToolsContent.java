package net.solarspire.draconicnext.common.tools;

import net.solarspire.draconicnext.api.tools.ToolUpgrade;
import net.solarspire.draconicnext.common.DEContent;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.item.PortableEnergyData;
import net.solarspire.draconicnext.common.network.DEPayloads;
import net.solarspire.draconicnext.common.platform.Platform;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Unit;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;
import java.util.function.Supplier;

/**
 * Wyvern/draconic tools, the staff of power, upgrade keys and the creative exchanger. Every item goes into
 * {@link DEContent#items} (creative tab, native energy adapters for {@link net.solarspire.draconicnext.common.item.EnergyItem}).
 */
public final class ToolsContent {
    /** Registry name to 2D texture name under {@code textures/items/tools}. */
    public static final Map<String, String> TOOLS = toolNames();
    private static ToolsContent instance;
    public static ToolsContent get() { return Objects.requireNonNull(instance, "Draconic Next tools are not initialized"); }

    public final Supplier<DataComponentType<ToolData.Upgrades>> upgrades;
    public final Supplier<DataComponentType<ToolData.Config>> config;
    /** Enchantments switched off in the tool configuration screen. */
    public final Supplier<DataComponentType<ItemEnchantments>> disabledEnchantments;
    public final Supplier<DataComponentType<ItemContainerContents>> junkFilter;
    public final Supplier<DataComponentType<BlockState>> exchangerBlock;
    /** Marks a draconic spear whose Lunge IV has been awakened. */
    public final Supplier<DataComponentType<Unit>> lungeAwakened;
    public final Map<String, Supplier<Item>> tools = new LinkedHashMap<>();
    public final Map<ToolUpgrade, Supplier<Item>> upgradeKeys = new EnumMap<>(ToolUpgrade.class);
    public final Supplier<Item> creativeExchanger;
    /** Junk filter menus with 1, 2 and 3 filter rows, index = rows - 1. */
    public final List<Supplier<MenuType<JunkFilterMenu>>> junkFilterMenus = new ArrayList<>();
    /** Unsaved visual of the Draconic Bow shock wave. */
    public final Supplier<EntityType<ArrowShockwave>> arrowShockwave;

    public ToolsContent(Platform platform, DEContent content) {
        if (instance != null) throw new IllegalStateException("Tools registered twice");
        instance = this;
        upgrades = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("tool_upgrades"), () -> DataComponentType.<ToolData.Upgrades>builder()
                .persistent(ToolData.Upgrades.CODEC).networkSynchronized(ToolData.Upgrades.STREAM_CODEC).build());
        config = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("tool_config"), () -> DataComponentType.<ToolData.Config>builder()
                .persistent(ToolData.Config.CODEC).networkSynchronized(ToolData.Config.STREAM_CODEC).build());
        disabledEnchantments = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("disabled_enchantments"), () -> DataComponentType.<ItemEnchantments>builder()
                .persistent(ItemEnchantments.CODEC).networkSynchronized(ItemEnchantments.STREAM_CODEC).build());
        junkFilter = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("junk_filter"), () -> DataComponentType.<ItemContainerContents>builder()
                .persistent(ItemContainerContents.CODEC).networkSynchronized(ItemContainerContents.STREAM_CODEC).build());
        exchangerBlock = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("exchanger_block"), () -> DataComponentType.<BlockState>builder()
                .persistent(BlockState.CODEC).networkSynchronized(ByteBufCodecs.idMapper(Block.BLOCK_STATE_REGISTRY)).build());

        lungeAwakened = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("lunge_awakened"), () -> DataComponentType.<Unit>builder()
                .persistent(Unit.CODEC).networkSynchronized(StreamCodec.unit(Unit.INSTANCE)).build());

        for (String name : TOOLS.keySet()) {
            var item = platform.register(Registries.ITEM, DraconicNext.id(name), () -> {
                var stats = DraconicNext.config().toolStats().stats(name);
                Item.Properties properties = properties(name).stacksTo(1).fireResistant()
                        .component(content.portableEnergy.get(), PortableEnergyData.EMPTY)
                        .enchantable(DraconicNext.core().toolRules().enchantability(stats.tier()))
                        .attributes(ToolItem.attributes(stats, 0, false));
                return (Item) switch (stats.type()) {
                    case SPEAR -> new DraconicSpearItem(DraconicSpearItem.spear(properties, stats.tier()), name);
                    case MACE -> new DraconicMaceItem(properties.rarity(net.minecraft.world.item.Rarity.EPIC), name);
                    default -> new ToolItem(properties, name);
                };
            });
            tools.put(name, item);
            content.items.put(name, item);
        }
        for (ToolUpgrade upgrade : ToolUpgrade.values()) {
            String name = "tool_upgrade_" + upgrade.id();
            Supplier<Item> key = platform.register(Registries.ITEM, DraconicNext.id(name), () -> new ToolUpgradeItem(properties(name), upgrade));
            upgradeKeys.put(upgrade, key);
            content.items.put(name, key);
        }
        creativeExchanger = platform.register(Registries.ITEM, DraconicNext.id("creative_exchanger"),
                () -> new CreativeExchangerItem(properties("creative_exchanger").stacksTo(1)));
        content.items.put("creative_exchanger", creativeExchanger);
        // Visible from 16 chunks away.
        var shockwaveKey = ResourceKey.create(Registries.ENTITY_TYPE, DraconicNext.id("arrow_shockwave"));
        arrowShockwave = platform.register(Registries.ENTITY_TYPE, shockwaveKey.identifier(), () -> EntityType.Builder.<ArrowShockwave>of(ArrowShockwave::new, MobCategory.MISC)
                .noLootTable().noSave().noSummon().fireImmune().sized(0.1F, 0.1F).clientTrackingRange(16).updateInterval(Integer.MAX_VALUE).build(shockwaveKey));
        for (int rows = 1; rows <= 3; rows++) {
            int count = rows;
            junkFilterMenus.add(platform.register(Registries.MENU, DraconicNext.id("junk_filter_" + rows),
                    () -> platform.createMenuType((id, inventory) -> new JunkFilterMenu(id, inventory, count))));
        }
        DEPayloads.serverbound(ToolActionPayload.TYPE, ToolActionPayload.STREAM_CODEC, ToolActionPayload::handle);
    }

    private static Item.Properties properties(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, DraconicNext.id(name)));
    }
    private static Map<String, String> toolNames() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("wyvern_pick", "wyvern_pickaxe");
        map.put("wyvern_shovel", "wyvern_shovel");
        map.put("wyvern_axe", "wyvern_axe");
        map.put("wyvern_sword", "wyvern_sword");
        map.put("draconic_pick", "draconic_pickaxe");
        map.put("draconic_shovel", "draconic_shovel");
        map.put("draconic_axe", "draconic_axe");
        map.put("draconic_hoe", "draconic_hoe");
        map.put("draconic_sword", "draconic_sword");
        map.put("draconic_staff_of_power", "draconic_staff_of_power");
        map.put("wyvern_spear", "wyvern_spear");
        map.put("draconic_spear", "draconic_spear");
        map.put("draconic_mace", "draconic_mace");
        return Collections.unmodifiableMap(map);
    }
}
