package net.solarspire.draconicnext.common.armor;

import net.solarspire.draconicnext.api.armor.ArmorRules;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.armor.mixin.LivingEntityHurtAccessor;
import net.solarspire.draconicnext.common.tools.ConfigurableItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Shield absorption, entropy and recharge, the last stand and the armor movement abilities (docs/next/gear.md section 5),
 * following the 1.12.2 Draconic Evolution armor. Called from {@code PlayerArmorMixin} (tick and damage) and
 * {@code LivingEntityArmorMixin} (lethal damage).
 */
public final class ArmorHandler {
    private ArmorHandler() {}
    public static final Identifier SPEED_ID = DraconicNext.id("armor_walk_speed");
    public static final Identifier JUMP_ID = DraconicNext.id("armor_jump_boost");
    public static final Identifier STEP_ID = DraconicNext.id("armor_step");
    public static final Identifier AIR_MINING_ID = DraconicNext.id("armor_air_mining");
    /** The player's base step height, which the hill step raises. */
    private static final double BASE_STEP = 0.6;
    /** Invulnerability after an absorbed hit, as vanilla grants after a hurt. */
    private static final int HIT_INVULNERABILITY = 20;
    /** Set while leftover damage is handed back to vanilla, so the shield does not see it again. Server thread only. */
    private static boolean passThrough;

    private static ArmorRules rules() { return DraconicNext.core().armorRules(); }

    /** Start of every player tick on both sides. */
    public static void tick(Player player) {
        boolean server = !player.level().isClientSide();
        if (!server && !player.isLocalPlayer()) return;
        ArmorSummary summary = ArmorSummary.of(player);
        if (server) tickShield(summary, player);
        tickMovement(summary, player);
        tickFlight(summary, player, server);
    }

    // region Shield
    /**
     * Every tick the set regains up to a sixtieth of its points (slowed by entropy, paid by the pieces in proportion to
     * their charge, spread over the pieces in proportion to the points they miss) and sheds entropy, except while the
     * player is still invulnerable from a hit.
     */
    private static void tickShield(ArmorSummary summary, Player player) {
        ArmorPlayer state = ArmorPlayer.of(player);
        if (state.de$emergencyCooldown() > 0) state.de$setEmergencyCooldown(state.de$emergencyCooldown() - 1);
        if (summary == null) return;
        float entropy = state.de$entropy();
        if (summary.maxPoints - summary.points >= 0.01F) recharge(summary, entropy);
        if (entropy > 0 && player.getInvulnerableTime() <= 0) state.de$setEntropy(entropy - rules().entropyRecovery(summary.meanRecovery));
        if (player instanceof ServerPlayer server && server.connection != null && player.tickCount % 10 == 0) {
            DraconicNext.platform().sendToPlayer(server, new ShieldStatePayload(state.de$entropy()));
        }
    }
    private static void recharge(ArmorSummary summary, float entropy) {
        long pointCost = 0;
        for (DraconicArmorItem armor : summary.items) pointCost = Math.max(pointCost, armor.energyPerPoint());
        float add = rules().rechargePoints(summary.maxPoints, summary.points, entropy, summary.energy, pointCost);
        if (add <= 0) return;
        float missing = summary.maxPoints - summary.points;
        for (int i = 0; i < summary.stacks.size(); i++) {
            ItemStack stack = summary.stacks.get(i);
            DraconicArmorItem armor = summary.items.get(i);
            long stored = armor.stored(stack);
            if (stored > 0 && summary.energy > 0) {
                long cost = (long) ((double) stored / summary.energy * add * armor.energyPerPoint());
                if (cost > 0) EquipmentEnergy.drain(stack, armor.capacity(stack), Math.min(stored, cost));
            }
            float capacity = armor.shieldCapacity(stack), points = Math.min(DraconicArmorItem.shield(stack).points(), capacity);
            float refilled = points + (capacity - points) / missing * add;
            if (refilled > capacity || capacity - refilled < 0.1F) refilled = capacity;
            if (refilled != DraconicArmorItem.shield(stack).points()) DraconicArmorItem.setShield(stack, ShieldData.of(refilled));
        }
    }

    /**
     * Start of {@code Player.hurtServer}, before armor and vanilla invulnerability. Returns true when the damage was fully
     * handled here (absorbed or negated), in which case the original call must report no damage.
     */
    public static boolean onHurt(Player player, ServerLevel level, DamageSource source, float amount) {
        if (passThrough || amount <= 0 || source.is(DamageTypes.GENERIC_KILL) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || player.isInvulnerableTo(level, source) || player.getAbilities().invulnerable) return false;
        ArmorSummary summary = ArmorSummary.of(player);
        if (summary == null) return false;
        // Armor abilities that block damage outright come before the shield.
        if (source.is(DamageTypeTags.IS_FIRE) && summary.fireProtection >= 1) {
            player.clearFire();
            return true;
        }
        if (source.is(DamageTypeTags.IS_FALL) && summary.item(0) instanceof DraconicArmorItem boots
                && rules().negatesFall(amount, boots.jumpPercent(summary.stack(0), player))) return true;
        // A worn helmet shrugs off light drowning and suffocation; heavier hits skip the shield.
        if ((source.is(DamageTypes.DROWN) || source.is(DamageTypes.IN_WALL)) && summary.item(3) != null) return amount <= 2;
        ArmorPlayer state = ArmorPlayer.of(player);
        if (state.de$shieldsDisabled() || summary.points <= 0) return false;
        // The shield shrugs off follow-up hits for a few ticks, except damage that ignores hit cooldowns (the guardian's
        // bolts and laser), which would otherwise be silently dropped.
        if (player.getInvulnerableTime() > HIT_INVULNERABILITY - rules().shieldHitCooldown() && !source.is(DamageTypeTags.BYPASSES_COOLDOWN)) return true;
        boolean piercing = source.getEntity() instanceof Player && source.is(DamageTypeTags.BYPASSES_ARMOR);
        float[] points = new float[summary.stacks.size()];
        for (int i = 0; i < points.length; i++) points[i] = Math.min(DraconicArmorItem.shield(summary.stacks.get(i)).points(), summary.items.get(i).shieldCapacity(summary.stacks.get(i)));
        ArmorRules.ShieldHit hit = rules().absorb(points, state.de$entropy(), amount, piercing);
        float remaining = 0;
        for (int i = 0; i < points.length; i++) {
            DraconicArmorItem.setShield(summary.stacks.get(i), ShieldData.of(hit.points()[i]));
            remaining += hit.points()[i];
        }
        state.de$setEntropy(hit.entropy());
        ShieldHitPayload.send(player, level, summary.maxPoints <= 0 ? 0 : remaining / summary.maxPoints);
        if (player instanceof ServerPlayer server && server.connection != null) DraconicNext.platform().sendToPlayer(server, new ShieldStatePayload(hit.entropy()));
        if (remaining > 0) {
            player.setInvulnerableTime(HIT_INVULNERABILITY);
            return true;
        }
        return hit.passed() <= 1.0E-4F || reapply(player, level, source, hit.passed(), amount);
    }
    /**
     * Hands what the breaking shield could not take back to vanilla. Invulnerability left by absorbed hits would measure
     * it against an older hit and swallow it, so it lands as a fresh hit; follow-ups are then measured against the whole
     * {@code amount}, not just the leftover.
     */
    private static boolean reapply(Player player, ServerLevel level, DamageSource source, float damage, float amount) {
        int invulnerable = player.getInvulnerableTime();
        player.setInvulnerableTime(0);
        boolean hurt = false;
        passThrough = true;
        try { hurt = player.hurtServer(level, source, damage); }
        finally {
            passThrough = false;
            if (!hurt) player.setInvulnerableTime(invulnerable);
        }
        if (hurt) {
            var last = (LivingEntityHurtAccessor) player;
            last.draconicnext$setLastHurt(Math.max(last.draconicnext$lastHurt(), amount));
        }
        return true;
    }

    /**
     * Before totem checks for a lethal hit. A shield above the death prevention threshold leaves the player at 10 health;
     * otherwise a set with a draconic piece spends its last stand energy to leave the player at 1 health. Returns true when
     * the player was saved.
     */
    public static boolean onLethal(Player player, DamageSource source) {
        if (!(player instanceof ServerPlayer server) || source.is(DamageTypes.GENERIC_KILL) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        ArmorSummary summary = ArmorSummary.of(player);
        if (summary == null) return false;
        ArmorPlayer state = ArmorPlayer.of(player);
        if (summary.points > rules().deathPreventionPoints() && !state.de$shieldsDisabled()) {
            player.setHealth(10);
            return true;
        }
        if (!summary.hasDraconic || state.de$emergencyCooldown() > 0) return false;
        long[] energy = new long[summary.stacks.size()];
        for (int i = 0; i < energy.length; i++) energy[i] = summary.items.get(i).stored(summary.stacks.get(i));
        long[] drain = rules().emergencyDrain(energy, ArmorSettings.get().lastStandEnergy());
        if (drain == null) return false;
        for (int i = 0; i < drain.length; i++) {
            ItemStack stack = summary.stacks.get(i);
            EquipmentEnergy.drain(stack, summary.items.get(i).capacity(stack), drain[i]);
        }
        player.setHealth(1);
        state.de$setEmergencyCooldown(ArmorSettings.get().lastStandCooldown());
        if (server.connection != null) server.sendSystemMessage(Component.translatable("msg.de.shieldDepleted.txt").withStyle(ChatFormatting.DARK_RED));
        return true;
    }

    /** Shield toggle key. */
    public static void toggleShields(ServerPlayer player) {
        if (ArmorSummary.of(player) == null) return;
        ArmorPlayer state = ArmorPlayer.of(player);
        state.de$setShieldsDisabled(!state.de$shieldsDisabled());
        player.sendSystemMessage(Component.translatable(state.de$shieldsDisabled() ? "chat.shields_deactivated.msg" : "chat.shields_activated.msg"), true);
    }
    // endregion

    // region Movement
    /** Speed, jump and hill step need no energy; a draconic chestplate mines at full speed off the ground. */
    private static void tickMovement(ArmorSummary summary, Player player) {
        float speed = 0, jump = 0;
        boolean step = false, airMining = false;
        if (summary != null) {
            if (summary.item(1) instanceof DraconicArmorItem legs) speed = legs.speedPercent(summary.stack(1), player);
            if (summary.item(0) instanceof DraconicArmorItem boots) {
                jump = boots.jumpPercent(summary.stack(0), player);
                step = boots.step(summary.stack(0));
            }
            airMining = summary.item(2) instanceof DraconicArmorItem chest && chest.grantsFlight();
        }
        modifier(player, Attributes.MOVEMENT_SPEED, SPEED_ID, rules().speedModifier(speed), AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        modifier(player, Attributes.JUMP_STRENGTH, JUMP_ID, rules().jumpModifier(jump), AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        modifier(player, Attributes.STEP_HEIGHT, STEP_ID, step ? rules().hillStepHeight() - BASE_STEP : 0, AttributeModifier.Operation.ADD_VALUE);
        modifier(player, Attributes.BLOCK_BREAK_SPEED, AIR_MINING_ID, airMining && !player.onGround() ? 4 : 0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }
    private static void modifier(Player player, Holder<Attribute> attribute, Identifier id, double amount, AttributeModifier.Operation operation) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) return;
        AttributeModifier current = instance.getModifier(id);
        if (amount > 0) {
            if (current == null || current.amount() != amount) instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
        } else if (current != null) instance.removeModifier(id);
    }

    /** Draconic chestplate flight: free, creative-style, with the flight speed slider, flight lock and inertia cancel. */
    private static void tickFlight(ArmorSummary summary, Player player, boolean server) {
        ArmorPlayer state = ArmorPlayer.of(player);
        var abilities = player.getAbilities();
        boolean changed = false;
        DraconicArmorItem chest = summary != null && summary.item(2) instanceof DraconicArmorItem item && item.grantsFlight() ? item : null;
        boolean allowed = chest != null && ArmorSettings.get().enableFlight();
        if (allowed) {
            ItemStack stack = summary.stack(2);
            if (!state.de$armorFlight()) {
                state.de$setArmorFlight(true);
                // Keep an airborne player flying right after login instead of dropping them.
                if (player.tickCount < 20 && !player.onGround() && !abilities.flying) { abilities.flying = true; changed = true; }
            }
            if (!abilities.mayfly) { abilities.mayfly = true; changed = true; }
            if (ConfigurableItem.flag(stack, "armorFlightLock") && !abilities.flying) { abilities.flying = true; changed = true; }
            float speed = rules().flySpeed(chest.flightPercent(stack, player), ArmorSettings.get().flightSpeedModifier());
            if (server && Math.abs(abilities.getFlyingSpeed() - speed) > 1.0E-5F) { abilities.setFlyingSpeed(speed); changed = true; }
            if (!server && abilities.flying && ConfigurableItem.flag(stack, "armorInertiaCancel") && player.zza == 0 && player.xxa == 0) {
                Vec3 motion = player.getDeltaMovement();
                player.setDeltaMovement(motion.x * 0.5, motion.y, motion.z * 0.5);
            }
        }
        if (!allowed && state.de$armorFlight()) {
            state.de$setArmorFlight(false);
            if (!player.isCreative() && !player.isSpectator()) { abilities.mayfly = false; abilities.flying = false; }
            abilities.setFlyingSpeed(0.05F);
            changed = true;
        }
        if (changed && server) player.onUpdateAbilities();
    }
    // endregion
}
