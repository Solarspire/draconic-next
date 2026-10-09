package net.solarspire.draconicnext.common.wireless;

import net.solarspire.draconicnext.common.DEContent;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.platform.Platform;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.solarspire.draconicnext.common.network.DEPayloads;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** Wireless energy crystals, four tiers, and the crystal screen shared by every crystal kind. */
public final class WirelessContent {
    public static final String[] TIERS = {"basic", "wyvern", "draconic", "chaotic"};
    private static WirelessContent instance;
    public final Map<String, Supplier<Block>> blocks = new LinkedHashMap<>();
    public final Supplier<BlockEntityType<WirelessCrystalBlockEntity>> entity;
    /** Crystal screen menu, shared by relay, I/O and wireless crystals. */
    public final Supplier<MenuType<CrystalMenu>> menu;

    public WirelessContent(Platform platform, DEContent content) {
        if (instance != null) throw new IllegalStateException("Wireless content registered twice");
        instance = this;
        for (int tier = 0; tier < TIERS.length; tier++) {
            int crystalTier = tier;
            String name = "wireless_crystal_" + TIERS[tier];
            Supplier<Block> block = platform.register(Registries.BLOCK, DraconicNext.id(name), () -> new WirelessCrystalBlock(
                    BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, DraconicNext.id(name)))
                            .strength(5, 20).noOcclusion(), crystalTier));
            blocks.put(name, block);
            content.blocks.put(name, block);
            content.items.put(name, platform.register(Registries.ITEM, DraconicNext.id(name), () -> new BlockItem(block.get(),
                    new Item.Properties().setId(ResourceKey.create(Registries.ITEM, DraconicNext.id(name))).useBlockDescriptionPrefix())));
        }
        entity = platform.register(Registries.BLOCK_ENTITY_TYPE, DraconicNext.id("wireless_crystal"), () -> new BlockEntityType<>(
                WirelessCrystalBlockEntity::new, blocks.values().stream().map(Supplier::get).collect(Collectors.toSet())));
        menu = platform.register(Registries.MENU, DraconicNext.id("energy_crystal"), () -> platform.createMenuType(CrystalMenu::new));
        DEPayloads.clientbound(CrystalFlowPayload.TYPE, CrystalFlowPayload.STREAM_CODEC,
                payload -> net.solarspire.draconicnext.common.wireless.client.CrystalScreen.accept(payload));
    }

    public static WirelessContent get() { return Objects.requireNonNull(instance, "Wireless content is not registered"); }
}
