package net.solarspire.draconicnext.common.armor;

import net.solarspire.draconicnext.api.armor.ArmorRules;
import net.solarspire.draconicnext.api.energy.EnergyLimits;
import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.solarspire.draconicnext.api.tools.ToolUpgrade;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.item.EnergyItem;
import net.solarspire.draconicnext.common.tools.ConfigurableItem;
import net.solarspire.draconicnext.common.tools.ToolField;
import net.solarspire.draconicnext.common.tools.ToolTooltips;
import net.solarspire.draconicnext.common.tools.UpgradableItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Wyvern (tier 0) and Draconic (tier 1) armor (docs/next/gear.md section 5). Pieces are indexed 0 boots, 1 leggings,
 * 2 chestplate, 3 helmet. Unbreakable; most protection comes from the energy-backed shield handled by {@link ArmorHandler}.
 */
public final class DraconicArmorItem extends Item implements EnergyItem, ConfigurableItem, UpgradableItem {
    public static final EquipmentSlot[] SLOTS = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
    private static final ArmorType[] TYPES = {ArmorType.BOOTS, ArmorType.LEGGINGS, ArmorType.CHESTPLATE, ArmorType.HELMET};
    public static final String[] PIECE_NAMES = {"boots", "legs", "chest", "helm"};
    private static final long FEED_COST = 500, PURGE_COST = 5000;
    private final int tier, piece;

    public DraconicArmorItem(Properties properties, int tier, int piece) {
        super(properties);
        this.tier = tier;
        this.piece = piece;
    }
    public int tier() { return tier; }
    public int piece() { return piece; }
    public EquipmentSlot slot() { return SLOTS[piece]; }
    static ArmorRules rules() { return DraconicNext.core().armorRules(); }
    private ArmorSettings.Tier settings() { return ArmorSettings.get().tier(tier); }

    public static ResourceKey<EquipmentAsset> asset(int tier) {
        return ResourceKey.create(EquipmentAssets.ROOT_ID, DraconicNext.id(tier >= 1 ? "draconic" : "wyvern"));
    }
    /**
     * The equipment asset is always present: vanilla only copies equipment with an asset into humanoid render states.
     * The client armor layer hook draws the OBJ meshes (or nothing for {@code hideArmor}); the asset's flat textures are
     * only drawn with the {@code disable3DModels} option.
     */
    static Equippable equippable(int tier, int piece) {
        return Equippable.builder(SLOTS[piece]).setEquipSound(SoundEvents.ARMOR_EQUIP_NETHERITE).setDamageOnHurt(false).setAsset(asset(tier)).build();
    }
    /**
     * Built on netherite (docs/next/gear.md section 5): defense wyvern 3/6/8/3 (boots..helm, netherite's own), toughness 3.5, 10 %
     * knock back resistance per piece; draconic 4/7/9/4, toughness 5, 15 % per piece. Fire resistant like netherite.
     */
    public static Properties properties(Properties properties, int tier, int piece) {
        boolean draconic = tier >= 1;
        var defense = draconic ? Map.of(ArmorType.BOOTS, 4, ArmorType.LEGGINGS, 7, ArmorType.CHESTPLATE, 9, ArmorType.HELMET, 4)
                : Map.of(ArmorType.BOOTS, 3, ArmorType.LEGGINGS, 6, ArmorType.CHESTPLATE, 8, ArmorType.HELMET, 3);
        var material = new ArmorMaterial(-1, defense, draconic ? 22 : 18, SoundEvents.ARMOR_EQUIP_NETHERITE, draconic ? 5.0F : 3.5F,
                draconic ? 0.15F : 0.1F, net.minecraft.tags.ItemTags.REPAIRS_NETHERITE_ARMOR, asset(tier));
        var attributes = material.createAttributes(TYPES[piece]);
        if (draconic && piece == 3) attributes = attributes.withModifierAdded(Attributes.SUBMERGED_MINING_SPEED,
                new AttributeModifier(DraconicNext.id("draconic_helm_aqua_affinity"), 4, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL), EquipmentSlotGroup.HEAD);
        return properties.stacksTo(1).fireResistant().attributes(attributes).enchantable(material.enchantmentValue())
                .component(DataComponents.EQUIPPABLE, equippable(tier, piece));
    }

    // region Energy
    public long capacity(ItemStack stack) { return rules().energyCapacity(settings().capacity(), UpgradableItem.level(stack, ToolUpgrade.RF_CAPACITY)); }
    public EnergyLimits limits(ItemStack stack) { return new EnergyLimits(capacity(stack), settings().receive(), 0); }
    public long stored(ItemStack stack) { return EquipmentEnergy.stored(stack, capacity(stack)); }
    /** Spends {@code amount} if the piece holds it; returns false otherwise. */
    public boolean pay(ItemStack stack, long amount) {
        if (stored(stack) < amount) return false;
        EquipmentEnergy.drain(stack, capacity(stack), amount);
        return true;
    }
    @Override public EnergyStore detachedEnergy(ItemStack stack) { return EquipmentEnergy.detached(stack, limits(stack)); }
    @Override public EnergyStore energy(ItemStack stack) { return EquipmentEnergy.live(stack, this::limits); }
    // endregion

    // region Shield
    public static ShieldData shield(ItemStack stack) { return stack.getOrDefault(ArmorContent.get().shield.get(), ShieldData.EMPTY); }
    public static void setShield(ItemStack stack, ShieldData data) { stack.set(ArmorContent.get().shield.get(), data); }
    public float shieldCapacity(ItemStack stack) {
        return rules().pieceShieldCapacity((float) settings().shieldBase(), piece, UpgradableItem.level(stack, ToolUpgrade.SHIELD_CAPACITY));
    }
    /** Entropy recovery rating of this piece. */
    public float recoveryRate(ItemStack stack) {
        return rules().recoveryRate(settings().shieldRecovery(), UpgradableItem.level(stack, ToolUpgrade.SHIELD_RECOVERY));
    }
    public long energyPerPoint() { return settings().shieldPointCost(); }
    public float fireProtection() { return rules().fireProtection(tier, piece); }
    // endregion

    // region Movement settings
    /** "Boost on Sprint": the boost runs at a fifth until the player sprints. */
    private static float boost(ItemStack stack, Player player, int percent) {
        return ConfigurableItem.flag(stack, "sprintBoost") && !player.isSprinting() ? percent / 5F : percent;
    }
    /** Speed boost in percent (leggings). */
    public float speedPercent(ItemStack stack, Player player) {
        return piece == 1 ? boost(stack, player, ConfigurableItem.integer(stack, "armorSpeedModifier")) : 0;
    }
    /** Jump boost in percent (boots). */
    public float jumpPercent(ItemStack stack, Player player) {
        return piece == 0 ? boost(stack, player, ConfigurableItem.integer(stack, "armorJumpModifier")) : 0;
    }
    public boolean step(ItemStack stack) { return tier >= 1 && piece == 0 && ConfigurableItem.flag(stack, "armorHillStep"); }
    public boolean grantsFlight() { return tier >= 1 && piece == 2; }
    public float flightPercent(ItemStack stack, Player player) {
        return grantsFlight() ? boost(stack, player, Math.min(ConfigurableItem.integer(stack, "armorFSpeedModifier"),
                rules().maxFlightPercent(ArmorSettings.get().flightSpeedLimit()))) : 0;
    }
    // endregion

    // region Config and upgrades
    @Override public List<ToolField> fields(ItemStack stack) {
        List<ToolField> fields = new ArrayList<>();
        if (tier >= 1 && piece == 3) {
            fields.add(ToolField.bool("armorNV", false));
            fields.add(ToolField.bool("armorNVLock", false));
            fields.add(ToolField.bool("armorAutoFeed", false));
        }
        if (grantsFlight()) {
            fields.add(ToolField.integer("armorFSpeedModifier", 0, rules().maxFlightPercent(ArmorSettings.get().flightSpeedLimit()), 0));
            fields.add(ToolField.bool("armorInertiaCancel", false));
            fields.add(ToolField.bool("armorFlightLock", false));
        }
        if (piece == 1) {
            fields.add(ToolField.integer("armorSpeedModifier", 0, rules().maxSpeedPercent(tier, UpgradableItem.level(stack, ToolUpgrade.MOVE_SPEED)), 0));
            fields.add(ToolField.bool("armorSpeedFOVWarp", false));
        }
        if (piece == 0) {
            fields.add(ToolField.integer("armorJumpModifier", 0, rules().maxJumpPercent(tier, UpgradableItem.level(stack, ToolUpgrade.JUMP_BOOST)), 0));
            if (tier >= 1) fields.add(ToolField.bool("armorHillStep", true));
        }
        if (piece < 2 || grantsFlight()) fields.add(ToolField.bool("sprintBoost", false));
        if (tier >= 1) fields.add(ToolField.bool("hideArmor", false));
        return fields;
    }
    @Override public Set<ToolUpgrade> validUpgrades(ItemStack stack) {
        Set<ToolUpgrade> upgrades = EnumSet.of(ToolUpgrade.RF_CAPACITY, ToolUpgrade.SHIELD_CAPACITY, ToolUpgrade.SHIELD_RECOVERY);
        if (piece == 0) upgrades.add(ToolUpgrade.JUMP_BOOST);
        if (piece == 1) upgrades.add(ToolUpgrade.MOVE_SPEED);
        return upgrades;
    }
    @Override public int maxUpgradeLevel(ItemStack stack, ToolUpgrade upgrade) {
        return validUpgrades(stack).contains(upgrade) ? Math.min(upgrade.maxLevel(), DraconicNext.core().toolRules().maxUpgradeLevel(tier)) : 0;
    }
    @Override public int upgradeBudget(ItemStack stack) { return DraconicNext.core().toolRules().upgradeBudget(tier); }
    // endregion

    @Override public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, EquipmentSlot slot) {
        if (slot != slot() || !(entity instanceof Player player)) return;
        // Keep the equipment prototype, so hidden stacks still sync their render state.
        Equippable wanted = equippable(tier, piece);
        if (!wanted.equals(stack.get(DataComponents.EQUIPPABLE))) stack.set(DataComponents.EQUIPPABLE, wanted);
        if (tier >= 1 && piece == 3) helmetTick(stack, level, player);
    }

    /** Draconic helm: night vision (free), auto feed every 5 s and a harmful effect purge every second. */
    private void helmetTick(ItemStack stack, ServerLevel level, Player player) {
        boolean lock = ConfigurableItem.flag(stack, "armorNVLock");
        BlockPos eyes = BlockPos.containing(player.getEyePosition());
        if (ConfigurableItem.flag(stack, "armorNV") && (lock || level.getMaxLocalRawBrightness(eyes) <= 7)) {
            MobEffectInstance current = player.getEffect(MobEffects.NIGHT_VISION);
            if (current == null || !current.isInfiniteDuration() && current.getDuration() < 220) player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 260, 0, false, false));
        }
        if (player.tickCount % 100 == 0 && ConfigurableItem.flag(stack, "armorAutoFeed") && stored(stack) >= FEED_COST) autoFeed(stack, level, player);
        if (player.tickCount % 20 == 0 && stored(stack) >= PURGE_COST) {
            if (player.isOnFire()) player.clearFire();
            player.getActiveEffects().stream()
                    .filter(effect -> effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL && !effect.isInfiniteDuration())
                    .min(Comparator.comparingInt(MobEffectInstance::getDuration))
                    .ifPresent(effect -> { player.removeEffect(effect.getEffect()); pay(stack, PURGE_COST); });
        }
    }
    private void autoFeed(ItemStack helm, ServerLevel level, Player player) {
        var food = player.getFoodData();
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack candidate = inventory.getItem(i);
            var properties = candidate.get(DataComponents.FOOD);
            if (candidate.isEmpty() || properties == null || properties.nutrition() <= 0 || properties.nutrition() + food.getFoodLevel() > 20
                    || !plainFood(candidate)) continue;
            ItemStack remainder = candidate.finishUsingItem(level, player);
            if (remainder != candidate) inventory.setItem(i, remainder);
            pay(helm, FEED_COST);
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_BURP, net.minecraft.sounds.SoundSource.PLAYERS,
                    .4F, level.getRandom().nextFloat() * .2F + .8F);
            return;
        }
    }

    /** Eating it does nothing but feed: chorus fruit, golden apples, suspicious stew and the like are left to the player. */
    private static boolean plainFood(ItemStack stack) {
        var consumable = stack.get(DataComponents.CONSUMABLE);
        var stew = stack.get(DataComponents.SUSPICIOUS_STEW_EFFECTS);
        var potion = stack.get(DataComponents.POTION_CONTENTS);
        return (consumable == null || consumable.onConsumeEffects().isEmpty()) && (stew == null || stew.effects().isEmpty())
                && (potion == null || !potion.hasEffects());
    }

    @Override public boolean isBarVisible(ItemStack stack) { return EquipmentEnergy.barVisible(stack, capacity(stack)); }
    @Override public int getBarWidth(ItemStack stack) { return EquipmentEnergy.barWidth(stack, capacity(stack)); }
    @Override public int getBarColor(ItemStack stack) { return EquipmentEnergy.barColor(stack, capacity(stack)); }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(EquipmentEnergy.tooltip(stack, capacity(stack)));
        var shield = shield(stack);
        tooltip.accept(Component.translatable("gui.de.ShieldCapacity.txt").append(String.format(": %.1f / %.1f", Math.min(shield.points(), shieldCapacity(stack)), shieldCapacity(stack)))
                .withStyle(ChatFormatting.DARK_AQUA));
        ToolTooltips.upgrades(stack, List.copyOf(validUpgrades(stack)), upgradeBudget(stack), tooltip);
    }
}
