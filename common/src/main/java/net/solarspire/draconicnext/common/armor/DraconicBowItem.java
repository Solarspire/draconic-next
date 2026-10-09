package net.solarspire.draconicnext.common.armor;

import net.solarspire.draconicnext.api.armor.ArmorRules;
import net.solarspire.draconicnext.api.energy.EnergyLimits;
import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.solarspire.draconicnext.api.tools.ToolUpgrade;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.item.EnergyItem;
import net.solarspire.draconicnext.common.tools.ConfigurableItem;
import net.solarspire.draconicnext.common.tools.ReaperItem;
import net.solarspire.draconicnext.common.tools.ToolField;
import net.solarspire.draconicnext.common.tools.ToolTooltips;
import net.solarspire.draconicnext.common.tools.UpgradableItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Bow of the Wyvern (tier 0) and Draconic Bow (tier 1): energy-powered, configurable shots and auto fire (docs/next/gear.md section 4). */
public final class DraconicBowItem extends Item implements EnergyItem, ConfigurableItem, UpgradableItem, ReaperItem {
    public static final int USE_DURATION = 72000;
    private static final List<ToolUpgrade> UPGRADES = List.of(ToolUpgrade.RF_CAPACITY, ToolUpgrade.ARROW_DAMAGE, ToolUpgrade.ARROW_SPEED, ToolUpgrade.DRAW_SPEED);
    private final int tier;
    public DraconicBowItem(Properties properties, int tier) { super(properties); this.tier = tier; }
    public int tier() { return tier; }
    private static ArmorRules rules() { return DraconicNext.core().armorRules(); }
    private String energyTier() { return tier >= 1 ? "draconic" : "wyvern"; }

    public long capacity(ItemStack stack) {
        return DraconicNext.core().toolRules().capacity(DraconicNext.config().toolStats().capacity(energyTier()), UpgradableItem.level(stack, ToolUpgrade.RF_CAPACITY));
    }
    public EnergyLimits limits(ItemStack stack) { return new EnergyLimits(capacity(stack), DraconicNext.config().toolStats().receive(energyTier()), 0); }
    public long stored(ItemStack stack) { return EquipmentEnergy.stored(stack, capacity(stack)); }
    @Override public EnergyStore detachedEnergy(ItemStack stack) { return EquipmentEnergy.detached(stack, limits(stack)); }
    @Override public EnergyStore energy(ItemStack stack) { return EquipmentEnergy.live(stack, this::limits); }

    @Override public List<ToolField> fields(ItemStack stack) {
        var settings = ArmorSettings.get().bow();
        double maxDamage = rules().bowMaxDamage(settings.stats(), tier, UpgradableItem.level(stack, ToolUpgrade.ARROW_DAMAGE));
        int maxSpeed = rules().bowMaxSpeed(tier, UpgradableItem.level(stack, ToolUpgrade.ARROW_SPEED));
        List<ToolField> fields = new ArrayList<>();
        fields.add(ToolField.decimal("bowArrowDamage", 0, maxDamage, maxDamage, 0.1));
        fields.add(ToolField.integer("bowArrowSpeedModifier", 0, maxSpeed, maxSpeed));
        if (tier >= 1) {
            fields.add(ToolField.bool("bowFireArrow", false));
            fields.add(ToolField.decimal("bowShockPower", 0, 4, 0, 0.1));
        }
        fields.add(ToolField.decimal("bowExplosionPower", 0, settings.maxExplosionPower(), 0, 0.1));
        fields.add(ToolField.bool("bowAutoFire", false));
        fields.add(ToolField.integer("bowZoomModifier", 0, settings.maxZoom(tier), 0));
        return fields;
    }
    @Override public Set<ToolUpgrade> validUpgrades(ItemStack stack) { return Set.copyOf(UPGRADES); }
    @Override public int maxUpgradeLevel(ItemStack stack, ToolUpgrade upgrade) {
        return UPGRADES.contains(upgrade) ? Math.min(upgrade.maxLevel(), DraconicNext.core().toolRules().maxUpgradeLevel(tier)) : 0;
    }
    @Override public int upgradeBudget(ItemStack stack) { return DraconicNext.core().toolRules().upgradeBudget(tier); }
    @Override public int reaperLevel(ItemStack stack) { return tier + 1 + (UpgradableItem.level(stack, ToolUpgrade.ARROW_DAMAGE) >= 3 ? 1 : 0); }

    /** Full draw time of {@code stack} in ticks. */
    public static int drawTicks(ItemStack stack) {
        int tier = stack.getItem() instanceof DraconicBowItem bow ? bow.tier : 0;
        return rules().bowDrawTicks(tier, UpgradableItem.level(stack, ToolUpgrade.DRAW_SPEED));
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        String reason = BowShot.of(stack).cantFire(stack, player);
        if (reason != null) {
            refuse(player, reason);
            return InteractionResult.FAIL;
        }
        player.startUsingItem(hand);
        return InteractionResult.CONSUME;
    }
    @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return USE_DURATION; }
    @Override public ItemUseAnimation getUseAnimation(ItemStack stack) { return ItemUseAnimation.BOW; }

    /**
     * Auto fire, as the original bow did it: the tick the draw is full the bow lets go by itself on both sides, which looses
     * the arrow. If use is still held the game's own held-use repeat nocks the next arrow on the following tick (never
     * sooner than four ticks after the previous nock), so a held bow fires every {@code max(draw + 1, 4)} ticks and each
     * shot is a fresh use with its own pull animation.
     */
    @Override public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
        // Other players' draws are the server's business; their pose follows the synced use state.
        if (level.isClientSide() && !(entity instanceof Player player && player.isLocalPlayer())) return;
        BowShot shot = BowShot.of(stack);
        if (shot.autoFire() && getUseDuration(stack, entity) - remaining >= shot.drawTicks()) entity.releaseUsingItem();
    }
    /** Tells the shooter why the bow will not fire (action bar). */
    private static void refuse(Player player, String reason) {
        if (player instanceof ServerPlayer server && server.connection != null)
            server.sendSystemMessage(Component.translatable(reason).withStyle(ChatFormatting.DARK_RED), true);
    }
    @Override public boolean releaseUsing(ItemStack stack, Level level, LivingEntity entity, int remaining) {
        if (!(entity instanceof Player player)) return false;
        BowShot shot = BowShot.of(stack);
        if (shot.cantFire(stack, player) != null) return false;
        return fire(stack, level, player, getUseDuration(stack, entity) - remaining);
    }
    /**
     * Looses one arrow for a draw of {@code charge} ticks; false when the draw is too short (under a tenth). The arrow, its
     * cost and the twang are server side.
     */
    private boolean fire(ItemStack stack, Level level, Player player, int charge) {
        BowShot shot = BowShot.of(stack);
        float velocity = rules().arrowVelocity(shot.speedPercent(), charge, shot.drawTicks());
        if (velocity <= 0) return false;
        float draw = Math.min(1F, (float) charge / shot.drawTicks());
        if (level instanceof ServerLevel server) {
            CustomArrow arrow = new CustomArrow(server, player, stack, shot);
            arrow.shootFromRotation(player, player.getXRot(), player.getYRot(), 0F, velocity, rules().bowInaccuracy(tier));
            arrow.setCritArrow(draw >= 1F);
            arrow.pickup = shot.consume(stack, player) ? AbstractArrow.Pickup.ALLOWED : AbstractArrow.Pickup.CREATIVE_ONLY;
            server.addFreshEntity(arrow);
        }
        // Faster and fuller draws twang higher; energy arrows sound like a bow too.
        float pitch = 1F / (level.getRandom().nextFloat() * 0.4F + 1.2F) + (draw + velocity / 40F) * 0.5F;
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARROW_SHOOT, SoundSource.NEUTRAL, 1F, pitch);
        player.awardStat(Stats.ITEM_USED.get(this));
        return true;
    }

    @Override public boolean isBarVisible(ItemStack stack) { return EquipmentEnergy.barVisible(stack, capacity(stack)); }
    @Override public int getBarWidth(ItemStack stack) { return EquipmentEnergy.barWidth(stack, capacity(stack)); }
    @Override public int getBarColor(ItemStack stack) { return EquipmentEnergy.barColor(stack, capacity(stack)); }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        ToolTooltips.append(stack, UPGRADES, upgradeBudget(stack), stored(stack), capacity(stack), tooltip);
    }
}
