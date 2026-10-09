package net.solarspire.draconicnext.common.armor;

import net.solarspire.draconicnext.common.DEContent;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.item.PortableEnergyData;
import net.solarspire.draconicnext.common.network.DEPayloads;
import net.solarspire.draconicnext.common.platform.Platform;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/** Wyvern/Draconic armor, bows and the custom arrow. Constructed once from {@link DEContent}. */
public final class ArmorContent {
    private static ArmorContent instance;
    public final Supplier<DataComponentType<ShieldData>> shield;
    public final Supplier<SoundEvent> shieldStrike;
    public final Supplier<EntityType<CustomArrow>> arrow;
    /** Armor pieces by registry name (helm, chest, legs, boots) per tier, then that tier's bow. */
    public final Map<String, Supplier<Item>> items = new LinkedHashMap<>();

    public ArmorContent(Platform platform, DEContent content) {
        if (instance != null) throw new IllegalStateException("Armor content was created twice");
        instance = this;
        shield = platform.register(Registries.DATA_COMPONENT_TYPE, DraconicNext.id("armor_shield"), () ->
                DataComponentType.<ShieldData>builder().persistent(ShieldData.CODEC).networkSynchronized(ShieldData.STREAM_CODEC).build());
        shieldStrike = platform.register(Registries.SOUND_EVENT, DraconicNext.id("shield_strike"),
                () -> SoundEvent.createVariableRangeEvent(DraconicNext.id("shield_strike")));
        var arrowKey = ResourceKey.create(Registries.ENTITY_TYPE, DraconicNext.id("custom_arrow"));
        arrow = platform.register(Registries.ENTITY_TYPE, arrowKey.identifier(), () -> EntityType.Builder.<CustomArrow>of(CustomArrow::new, MobCategory.MISC)
                .noLootTable().sized(0.5F, 0.5F).eyeHeight(0.13F).clientTrackingRange(8).updateInterval(1).build(arrowKey));
        String[] tiers = {"wyvern", "draconic"};
        for (int tier = 0; tier < 2; tier++) {
            for (int piece = 3; piece >= 0; piece--) {
                int itemTier = tier, itemPiece = piece;
                String name = tiers[tier] + "_" + DraconicArmorItem.PIECE_NAMES[piece];
                register(platform, content, name, () -> new DraconicArmorItem(DraconicArmorItem.properties(properties(name)
                        .component(content.portableEnergy.get(), PortableEnergyData.EMPTY), itemTier, itemPiece), itemTier, itemPiece));
            }
            int bowTier = tier;
            String bow = tiers[tier] + "_bow";
            register(platform, content, bow, () -> new DraconicBowItem(properties(bow).stacksTo(1).fireResistant()
                    .enchantable(DraconicNext.core().toolRules().enchantability(bowTier))
                    .component(content.portableEnergy.get(), PortableEnergyData.EMPTY), bowTier));
        }
        DEPayloads.serverbound(ArmorActionPayload.TYPE, ArmorActionPayload.STREAM_CODEC, ArmorActionPayload::handle);
        DEPayloads.clientbound(ShieldHitPayload.TYPE, ShieldHitPayload.STREAM_CODEC,
                payload -> net.solarspire.draconicnext.common.armor.client.ArmorClient.onShieldHit(payload));
        DEPayloads.clientbound(ShieldStatePayload.TYPE, ShieldStatePayload.STREAM_CODEC,
                payload -> net.solarspire.draconicnext.common.armor.client.ArmorClient.onShieldState(payload));
    }
    private void register(Platform platform, DEContent content, String name, Supplier<Item> factory) {
        Supplier<Item> item = platform.register(Registries.ITEM, DraconicNext.id(name), factory);
        items.put(name, item);
        content.items.put(name, item);
    }
    private static Item.Properties properties(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, DraconicNext.id(name)));
    }
    public static ArmorContent get() { return Objects.requireNonNull(instance, "Armor content is not initialized"); }
}
