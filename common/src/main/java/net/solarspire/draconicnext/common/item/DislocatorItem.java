package net.solarspire.draconicnext.common.item;

import net.solarspire.draconicnext.api.transport.TransportRules;
import net.solarspire.draconicnext.api.transport.TransportRules.TripCost;
import net.solarspire.draconicnext.api.transport.TransportRules.Use;
import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Basic dislocator and the shared trip pipeline (docs/next/transport.md section 1). Every dislocator plans a trip
 * (destination + {@link TripCost}), checks it can pay, moves the traveller and only then pays. Advanced and bound
 * dislocators override the destination and cost hooks, so pedestals, receptacles and the loader attack hooks treat
 * every dislocator alike.
 */
public class DislocatorItem extends Item {
    public DislocatorItem(Properties properties) { super(properties); }
    protected static TransportRules rules() { return DraconicNext.core().transportRules(); }

    public boolean bind(ItemStack stack, Player player) {
        if (stack.has(DraconicNext.content().dislocatorDestination.get())) return false;
        stack.set(DraconicNext.content().dislocatorDestination.get(), here(player));
        return true;
    }
    public static DislocatorDestination here(Entity entity) {
        return new DislocatorDestination(entity.level().dimension(), entity.getX(), entity.getY(), entity.getZ(), entity.getYRot(), Mth.clamp(entity.getXRot(), -90, 90));
    }
    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer serverPlayer) {
            ItemStack stack = player.getItemInHand(hand);
            if (player.isShiftKeyDown()) serverPlayer.sendSystemMessage(Component.translatable(bind(stack, player)
                    ? "message.draconicnext.dislocator_bound" : "message.draconicnext.dislocator_already_bound"), true);
            else dislocate(stack, serverPlayer, serverPlayer, hand, Use.SELF, true);
        }
        return InteractionResult.SUCCESS;
    }

    // region trip pipeline

    /** Loader attack hooks: the user travels when {@code entity} is the user, otherwise the attacked entity is sent. */
    public Entity teleport(ItemStack stack, ServerPlayer user, Entity entity, InteractionHand hand, boolean consume) {
        return dislocate(stack, user, entity, hand, entity == user ? Use.SELF : Use.SEND, true);
    }
    /**
     * Runs one trip. {@code user} is null when a block drives the trip (receptacle portals). Returns the moved entity
     * (dimension changes may replace the instance) or null when nothing happened. Failures are reported to the user.
     */
    public Entity dislocate(ItemStack stack, ServerPlayer user, Entity traveller, InteractionHand hand, Use use, boolean audible) {
        DislocatorDestination destination = destination(stack, user, traveller);
        if (destination == null) {
            if (user != null) notFound(stack, user);
            return null;
        }
        if (use == Use.SEND && !canSend(user, traveller)) return null;
        TripCost cost = waived(user) ? TripCost.FREE : cost(stack, user, traveller, destination, use);
        Component shortfall = shortfall(stack, user, use, cost);
        if (shortfall != null) {
            tell(user, shortfall.copy().withStyle(ChatFormatting.RED));
            return null;
        }
        beforeTravel(stack, traveller);
        Entity moved = travel(traveller, destination, audible);
        if (moved == null) {
            tell(user, Component.translatable("message.draconicnext.dislocator_travel_failed"));
            return null;
        }
        pay(stack, user, hand, use, cost);
        return moved;
    }
    /** Whether a receptacle at {@code origin} could send one traveller with this stack (checked before lighting). */
    public boolean portalReady(ItemStack stack, ServerLevel level, BlockPos origin) {
        return hasTarget(stack) && rules().canSpendCharges(Use.PORTAL, stack.getMaxDamage() - stack.getDamageValue(), rules().basicTrip(Use.PORTAL, 0, false).charges());
    }
    private static boolean waived(ServerPlayer user) { return user != null && user.getAbilities().instabuild; }
    protected static double distance(Entity traveller, DislocatorDestination destination) {
        if (traveller.level().dimension() != destination.dimension()) return 0;
        return Math.sqrt(traveller.distanceToSqr(destination.x(), destination.y(), destination.z()));
    }
    protected static boolean crossesDimension(Entity traveller, DislocatorDestination destination) {
        return traveller.level().dimension() != destination.dimension();
    }

    /**
     * Where this stack sends {@code traveller}; null when unbound or the target cannot be found. {@code user} is null
     * when a block drives the travel.
     */
    public DislocatorDestination destination(ItemStack stack, ServerPlayer user, Entity traveller) {
        return stack.get(DraconicNext.content().dislocatorDestination.get());
    }
    /** Whether the stack is configured with a target at all (bound location, selected entry or link). */
    public boolean hasTarget(ItemStack stack) { return stack.has(DraconicNext.content().dislocatorDestination.get()); }
    /** Others the user may send: non-boss mobs. */
    protected boolean canSend(ServerPlayer user, Entity entity) {
        return entity instanceof Mob && !(entity instanceof EnderDragon) && !(entity instanceof WitherBoss);
    }
    protected TripCost cost(ItemStack stack, ServerPlayer user, Entity traveller, DislocatorDestination destination, Use use) {
        return rules().basicTrip(use, distance(traveller, destination), crossesDimension(traveller, destination));
    }
    /** Why the trip cannot be paid, or null when it can. */
    protected Component shortfall(ItemStack stack, ServerPlayer user, Use use, TripCost cost) {
        int remaining = stack.getMaxDamage() - stack.getDamageValue();
        if (!rules().canSpendCharges(use, remaining, cost.charges())) {
            return Component.translatable(use == Use.SELF || use == Use.SEND ? "message.draconicnext.dislocator_drained"
                    : "message.draconicnext.dislocator_needs_recharge");
        }
        if (user != null && !rules().canBearStrain(user.getHealth(), cost.strain())) return Component.translatable("message.draconicnext.dislocator_too_weak");
        return null;
    }
    protected void pay(ItemStack stack, ServerPlayer user, InteractionHand hand, Use use, TripCost cost) {
        if (cost.strain() > 0 && user != null) user.setHealth(user.getHealth() - cost.strain());
        if (cost.charges() <= 0) return;
        if (user != null && hand != null && (use == Use.SELF || use == Use.SEND)) stack.hurtAndBreak(cost.charges(), user, hand);
        else stack.setDamageValue(Math.min(stack.getMaxDamage() - 1, stack.getDamageValue() + cost.charges()));
    }
    protected void notFound(ItemStack stack, ServerPlayer user) {
        tell(user, Component.translatable("message.draconicnext.dislocator_unbound"));
    }
    /** Action-bar notice; skipped for players without a network connection (fake players). */
    public static void tell(Player user, Component message) {
        if (user instanceof ServerPlayer player && player.connection != null) player.sendSystemMessage(message, true);
    }
    /** Runs after every check passed, immediately before the entity moves. */
    protected void beforeTravel(ItemStack stack, Entity entity) {}

    // endregion

    /** Moves an entity (with its passengers) after validating the target dimension, world border and build height. */
    public static Entity travel(Entity entity, DislocatorDestination destination, boolean audible) {
        var server = entity.level().getServer();
        ServerLevel target = server == null ? null : server.getLevel(destination.dimension());
        BlockPos targetPos = BlockPos.containing(destination.x(), destination.y(), destination.z());
        if (target == null || !entity.canTeleport(entity.level(), target) || !target.getWorldBorder().isWithinBounds(targetPos)
                || target.isOutsideBuildHeight(targetPos)) return null;
        ServerLevel origin = (ServerLevel) entity.level();
        Vec3 from = entity.position();
        Entity moved = entity.teleport(new TeleportTransition(target, new Vec3(destination.x(), destination.y(), destination.z()), Vec3.ZERO,
                destination.yaw(), destination.pitch(), TeleportTransition.DO_NOTHING));
        if (moved == null) return null;
        moved.resetFallDistance();
        if (audible) {
            var sound = DraconicNext.content().portalSound.get();
            origin.playSound(null, from.x, from.y, from.z, sound, SoundSource.PLAYERS, .15f, .9f + origin.getRandom().nextFloat() * .2f);
            target.playSound(null, moved.getX(), moved.getY(), moved.getZ(), sound, SoundSource.PLAYERS, .15f, 1.1f);
        }
        return moved;
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        var destination = stack.get(DraconicNext.content().dislocatorDestination.get());
        if (destination == null) tooltip.accept(Component.translatable("message.draconicnext.dislocator_bind_hint"));
        else tooltip.accept(Component.literal(String.format(Locale.ROOT, "%s: %.1f, %.1f, %.1f", destination.dimension().identifier(), destination.x(), destination.y(), destination.z()))
                .withStyle(ChatFormatting.GOLD));
        tooltip.accept(Component.translatable("message.draconicnext.dislocator_charges", stack.getMaxDamage() - stack.getDamageValue(), stack.getMaxDamage())
                .withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("message.draconicnext.dislocator_cost").withStyle(ChatFormatting.DARK_GRAY));
    }
}
