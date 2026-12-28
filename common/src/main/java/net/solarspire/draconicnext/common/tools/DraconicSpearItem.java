package net.solarspire.draconicnext.common.tools;

import net.solarspire.draconicnext.common.particle.CustomParticleOptions;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions.Plasma;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.*;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Wyvern and draconic spears (docs/next/gear.md section 3.5): vanilla's jab and charge with longer reach and a harder
 * charge, plus a built-in lunge. Every jab lunges at the configured level; wyvern spears only know Lunge I at vanilla's
 * hunger cost, draconic spears pick I-III for a fraction of it, and a draconic spear that lands the killing blow on a
 * Chaos Guardian awakens Lunge IV.
 */
public class DraconicSpearItem extends ToolItem {
    public DraconicSpearItem(Properties properties, String name) { super(properties, name); }

    /** Vanilla's spear components, tuned per tier: longer reach, a quicker jab, and a charge that hits harder and holds longer. */
    public static Properties spear(Properties properties, int tier) {
        boolean draconic = tier >= 1;
        return properties.delayedHolderComponent(DataComponents.DAMAGE_TYPE, DamageTypes.SPEAR)
                .component(DataComponents.KINETIC_WEAPON, new KineticWeapon(10, draconic ? 6 : 8,
                        KineticWeapon.Condition.ofAttackerSpeed(draconic ? 60 : 50, draconic ? 8F : 9F),
                        KineticWeapon.Condition.ofAttackerSpeed(draconic ? 140 : 120, 5.1F),
                        KineticWeapon.Condition.ofRelativeSpeed(draconic ? 220 : 180, 4.2F),
                        0.38F, draconic ? 3.2F : 2.2F, Optional.of(SoundEvents.SPEAR_USE), Optional.of(SoundEvents.SPEAR_HIT)))
                .component(DataComponents.PIERCING_WEAPON, new PiercingWeapon(true, false, Optional.of(SoundEvents.SPEAR_ATTACK), Optional.of(SoundEvents.SPEAR_HIT)))
                .component(DataComponents.ATTACK_RANGE, new AttackRange(2.0F, draconic ? 5.5F : 5.0F, 2.0F, draconic ? 7.5F : 7.0F, 0.125F, 0.5F))
                .component(DataComponents.MINIMUM_ATTACK_CHARGE, 1.0F)
                .component(DataComponents.ATTACK_ANIMATION, new SwingAnimation(SwingAnimationType.STAB, draconic ? 19 : 21))
                .component(DataComponents.INTERACT_ANIMATION, new SwingAnimation(SwingAnimationType.STAB, draconic ? 19 : 21))
                .component(DataComponents.USE_EFFECTS, new UseEffects(true, false, 1.0F));
    }

    public static boolean awakened(ItemStack stack) { return stack.has(ToolsContent.get().lungeAwakened.get()); }
    public int maxLunge(ItemStack stack) { return rules().maxLungeLevel(tier(), awakened(stack)); }

    @Override public List<ToolField> fields(ItemStack stack) {
        List<ToolField> fields = new java.util.ArrayList<>(super.fields(stack));
        fields.add(ToolField.integer("lungeLevel", 0, maxLunge(stack), 1));
        return fields;
    }

    // ToolItem turns item use off for everything but the axe; the spear keeps vanilla's charge.
    @Override public ItemUseAnimation getUseAnimation(ItemStack stack) { return ItemUseAnimation.SPEAR; }
    @Override public int getUseDuration(ItemStack stack, LivingEntity entity) { return 72000; }

    /** Jabs and charge hits both land here; each pays one operation. */
    @Override public void hurtEnemy(ItemStack stack, LivingEntity mob, LivingEntity attacker) {
        if (!(attacker instanceof Player player && player.getAbilities().instabuild)) spend(stack, operationCost());
    }

    /**
     * Called after every jab (hit or miss), like vanilla's lunge enchantment: pushes the player along their look
     * direction at the configured level. Grounded or airborne, but never while riding, gliding or swimming, and never
     * below the level's food floor.
     */
    public void lunge(ServerPlayer player, ItemStack stack) {
        int level = Math.min(ConfigurableItem.integer(stack, "lungeLevel"), maxLunge(stack));
        if (level <= 0 || player.isPassenger() || player.isFallFlying() || player.isInWater()) return;
        boolean creative = player.getAbilities().instabuild;
        if (!creative && (player.getFoodData().getFoodLevel() < rules().lungeMinFood(tier(), level) || !powered(stack))) return;
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        if (flat.lengthSqr() < 1.0E-4) return;
        Vec3 push = flat.normalize().scale(rules().lungeImpulse(level)).add(0, rules().lungeLift(level), 0);
        player.addDeltaMovement(push);
        player.syncVelocity = true;
        player.needsSync = true;
        player.applyPostImpulseGraceTime(level >= 4 ? 30 : 10);
        if (level >= 4) player.setIgnoreFallDamageFromCurrentImpulse(true, player.position());
        if (!creative) {
            player.causeFoodExhaustion(rules().lungeExhaustion(tier(), level));
            spend(stack, operationCost() * 16L * level);
        }
        ServerLevel world = player.level();
        Holder<SoundEvent> sound = switch (Math.min(level, 3)) { case 1 -> SoundEvents.LUNGE_1; case 2 -> SoundEvents.LUNGE_2; default -> SoundEvents.LUNGE_3; };
        world.playSound(null, player.getX(), player.getY(), player.getZ(), sound, player.getSoundSource(), 1F, 1F);
        if (level >= 4) {
            world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.9F, 0.6F);
            Vec3 at = player.position().add(0, 0.9, 0);
            world.sendParticles(CustomParticleOptions.plasma(Plasma.EMBER, 0.85F, 0F, 1.3F, 0xFFFF7A2E), true, false, at.x, at.y, at.z, 18, 0.35, 0.5, 0.35, 0.06);
            world.sendParticles(CustomParticleOptions.plasma(Plasma.SPARK, 0.9F, 0F, 1.2F), true, false, at.x, at.y, at.z, 14, 0.2, 0.3, 0.2, 0.25);
        }
    }

    /** The secret: a killing blow on a Chaos Guardian with a draconic spear in hand awakens Lunge IV. */
    public static void guardianSlain(Player killer) {
        ItemStack stack = killer.getMainHandItem();
        if (!(stack.getItem() instanceof DraconicSpearItem spear) || spear.tier() < 1 || awakened(stack)) return;
        stack.set(ToolsContent.get().lungeAwakened.get(), net.minecraft.util.Unit.INSTANCE);
        killer.sendSystemMessage(Component.translatable("message.draconicnext.lunge_awakened").withStyle(ChatFormatting.GOLD));
        killer.level().playSound(null, killer.getX(), killer.getY(), killer.getZ(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1F, 1F);
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        int level = Math.min(ConfigurableItem.integer(stack, "lungeLevel"), maxLunge(stack));
        tooltip.accept(Component.translatable("info.draconicnext.lunge", level <= 0 ? Component.translatable("options.off")
                : Component.translatable("enchantment.level." + level)).withStyle(ChatFormatting.GRAY));
        if (awakened(stack)) tooltip.accept(Component.translatable("info.draconicnext.lunge_awakened").withStyle(ChatFormatting.GOLD));
        super.appendHoverText(stack, context, display, tooltip, flag);
    }
}
