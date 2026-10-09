package net.solarspire.draconicnext.common.tools;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The Draconic Mace (docs/next/gear.md section 3.6). A falling hit smashes for bonus damage that grows with the fall;
 * a charged hit from the ground is a Skyfall Strike (the wielder is flung up and driven down onto the target, smashing
 * as if from that height); and using it in mid-air is a Meteor Slam (a dive that bursts on landing and throws plasma
 * orbs onto foes nearby). The movement and impacts live in {@link MaceStrikes}.
 */
public class DraconicMaceItem extends ToolItem {
    public DraconicMaceItem(Properties properties, String name) { super(properties, name); }

    @Override public List<ToolField> fields(ItemStack stack) {
        List<ToolField> fields = new ArrayList<>(super.fields(stack));
        fields.add(ToolField.bool("maceSkyfall", true));
        fields.add(ToolField.integer("skyfallHeight", 4, 16, 8));
        fields.add(ToolField.bool("maceMeteor", true));
        return fields;
    }

    public static boolean canSmash(LivingEntity attacker) {
        return attacker.fallDistance > rules().smashThreshold() && !attacker.isFallFlying();
    }

    /**
     * Adds the smash bonus to a falling hit, or starts a Skyfall Strike for a fully charged hit from the ground, then
     * lets {@link ToolItem} pay for the hit (the mace never sweeps).
     */
    @Override public float getAttackDamageBonus(Entity target, float damage, DamageSource source) {
        float bonus = 0;
        if (source.getEntity() instanceof ServerPlayer player && player.level() instanceof ServerLevel level && player.getMainHandItem().getItem() == this) {
            ItemStack stack = player.getMainHandItem();
            boolean energised = player.getAbilities().instabuild || powered(stack);
            if (energised && canSmash(player)) {
                double fall = player.fallDistance;
                bonus = (float) (rules().smashDamage(fall) + EnchantmentHelper.modifyFallBasedDamage(level, stack, target, source, 0F) * fall);
            } else if (energised && target instanceof LivingEntity living && player.onGround() && ConfigurableItem.flag(stack, "maceSkyfall")) {
                float charge = rules().sweepCharge();
                if (damage >= attackDamage(stack) * (0.2 + 0.8 * charge * charge) - 1.0E-4) {
                    MaceStrikes.skyfall(player, living, this, stack, ConfigurableItem.integer(stack, "skyfallHeight"));
                }
            }
        }
        return bonus + super.getAttackDamageBonus(target, damage, source);
    }

    @Override public @Nullable DamageSource getItemDamageSource(LivingEntity attacker) {
        return canSmash(attacker) ? attacker.damageSources().mace(attacker) : super.getItemDamageSource(attacker);
    }

    @Override public void hurtEnemy(ItemStack stack, LivingEntity mob, LivingEntity attacker) {
        if (canSmash(attacker) && attacker instanceof ServerPlayer player) MaceStrikes.smashLanded(player, mob, attacker.fallDistance);
    }

    @Override public void postHurtEnemy(ItemStack stack, LivingEntity mob, LivingEntity attacker) {
        if (canSmash(attacker)) attacker.resetFallDistance();
    }

    /** Meteor Slam: use in mid-air. */
    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!ConfigurableItem.flag(stack, "maceMeteor") || player.onGround() || player.isInWater() || player.isPassenger()
                || !player.getAbilities().instabuild && !powered(stack)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server && !MaceStrikes.meteor(server, this, stack)) return InteractionResult.PASS;
        player.getCooldowns().addCooldown(stack, MaceStrikes.METEOR_COOLDOWN);
        return InteractionResult.SUCCESS;
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("info.draconicnext.mace_smash").withStyle(ChatFormatting.GRAY));
        if (ConfigurableItem.flag(stack, "maceSkyfall")) tooltip.accept(Component.translatable("info.draconicnext.mace_skyfall").withStyle(ChatFormatting.GRAY));
        if (ConfigurableItem.flag(stack, "maceMeteor")) tooltip.accept(Component.translatable("info.draconicnext.mace_meteor").withStyle(ChatFormatting.GRAY));
        super.appendHoverText(stack, context, display, tooltip, flag);
    }
}
