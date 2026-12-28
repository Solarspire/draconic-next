package net.solarspire.draconicnext.common.transport;

import net.solarspire.draconicnext.api.transport.TransportRules.TripCost;
import net.solarspire.draconicnext.api.transport.TransportRules.Use;
import net.solarspire.draconicnext.common.item.DislocatorDestination;
import net.solarspire.draconicnext.common.item.DislocatorItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.function.Consumer;

/**
 * Bound dislocator: travels to the bound player or to the other half of its pair wherever that was last reported (a
 * player's inventory, a receptacle or a pedestal). Free, but every jump puts it on cooldown (docs/next/transport.md 1.3).
 */
public final class BoundDislocatorItem extends DislocatorItem {
    /** Distance in front of a target player at which travellers arrive. */
    private static final double FACE_TO_FACE = 1.5;
    public BoundDislocatorItem(Properties properties) { super(properties); }

    public static BoundLink link(ItemStack stack) {
        return stack.getItem() instanceof BoundDislocatorItem ? stack.get(TransportContent.get().boundLink.get()) : null;
    }
    /** The point-to-point link id of a stack, or null for player links and other items. */
    public static String pairId(ItemStack stack) {
        BoundLink link = link(stack);
        return link == null || link.isPlayer() ? null : link.linkId();
    }

    @Override public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, EquipmentSlot slot) {
        if (entity instanceof ServerPlayer player && entity.tickCount % rules().boundReportInterval() == 0) report(level, player, stack);
    }
    private static void report(ServerLevel level, ServerPlayer player, ItemStack stack) {
        String id = pairId(stack);
        if (id != null) BoundLinkData.get(level.getServer()).carriedBy(id, player.getUUID(), player.level().dimension(), player.blockPosition());
    }
    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer serverPlayer) {
            ItemStack stack = player.getItemInHand(hand);
            BoundLink link = link(stack);
            if (link != null && link.isPlayer() && link.key().equals(player.getUUID())) {
                serverPlayer.sendSystemMessage(Component.translatable("info.de.bound_dislocator.bound_to_self"), true);
            } else dislocate(stack, serverPlayer, serverPlayer, hand, Use.SELF, true);
        }
        return InteractionResult.SUCCESS;
    }
    @Override public boolean bind(ItemStack stack, Player player) { return false; }
    @Override public boolean hasTarget(ItemStack stack) { return link(stack) != null; }
    @Override public boolean portalReady(ItemStack stack, ServerLevel level, BlockPos origin) { return hasTarget(stack); }
    @Override public DislocatorDestination destination(ItemStack stack, ServerPlayer user, Entity traveller) {
        BoundLink link = link(stack);
        MinecraftServer server = traveller.level().getServer();
        return link == null || server == null ? null : resolve(server, link, traveller);
    }
    @Override protected TripCost cost(ItemStack stack, ServerPlayer user, Entity traveller, DislocatorDestination destination, Use use) {
        BoundLink link = link(stack);
        return new TripCost(0, 0, rules().boundCooldown(link != null && link.isPlayer(), crossesDimension(traveller, destination)));
    }
    @Override protected Component shortfall(ItemStack stack, ServerPlayer user, Use use, TripCost cost) {
        return user != null && use != Use.PORTAL && user.getCooldowns().isOnCooldown(stack) ? Component.translatable("info.de.bound_dislocator.recharging") : null;
    }
    @Override protected void pay(ItemStack stack, ServerPlayer user, InteractionHand hand, Use use, TripCost cost) {
        if (user == null || use == Use.PORTAL) return;
        if (cost.cooldown() > 0) user.getCooldowns().addCooldown(stack, cost.cooldown());
        if (use == Use.SELF && user.level() instanceof ServerLevel level) report(level, user, stack);
    }
    @Override protected void notFound(ItemStack stack, ServerPlayer user) { notFound(stack, (Player) user); }
    @Override protected void beforeTravel(ItemStack stack, Entity entity) {
        BoundLink link = link(stack);
        MinecraftServer server = entity.level().getServer();
        if (link != null && server != null) notifyArriving(server, link, entity);
    }
    public static void notFound(ItemStack stack, Player player) {
        BoundLink link = link(stack);
        tell(player, Component.translatable(link != null && link.isPlayer() ? "info.de.bound_dislocator.cant_find_player"
                : "info.de.bound_dislocator.cant_find_target").withStyle(ChatFormatting.RED));
    }

    /** Arrival point for {@code traveller}, or null when the partner cannot be found. */
    public static DislocatorDestination resolve(MinecraftServer server, BoundLink link, Entity traveller) {
        if (link.isPlayer()) {
            ServerPlayer target = server.getPlayerList().getPlayer(link.key());
            return target == null || target == traveller ? null : facing(target, traveller);
        }
        String partner = link.partnerId();
        BoundLinkData data = BoundLinkData.get(server);
        BoundLinkData.Holder holder = data.get(partner);
        if (holder == null) return null;
        if (holder.player().isPresent()) {
            ServerPlayer carrier = server.getPlayerList().getPlayer(holder.player().get());
            if (carrier != null && carries(carrier, partner)) return carrier == traveller ? null : facing(carrier, traveller);
            data.remove(partner);
            return null;
        }
        ServerLevel level = server.getLevel(holder.dimension());
        if (level == null || !level.isLoaded(holder.pos())) return null;
        BlockPos pos = holder.pos();
        var blockEntity = level.getBlockEntity(pos);
        if (blockEntity instanceof DislocatorReceptacleBlockEntity receptacle) {
            BlockPos arrival = receptacle.arrivalPos(partner);
            return arrival == null ? null : at(holder.dimension(), arrival.getX() + .5, arrival.getY() + .05, arrival.getZ() + .5, traveller.getYRot(), traveller.getXRot());
        }
        if (blockEntity instanceof Container container && contains(container, partner)) {
            return at(holder.dimension(), pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5, traveller.getYRot(), traveller.getXRot());
        }
        return null;
    }
    /** In front of {@code target}, turned towards them, when there is room; otherwise on the target. */
    private static DislocatorDestination facing(ServerPlayer target, Entity traveller) {
        float yaw = target.getYRot();
        Vec3 ahead = new Vec3(-Mth.sin(yaw * Mth.DEG_TO_RAD), 0, Mth.cos(yaw * Mth.DEG_TO_RAD)).scale(FACE_TO_FACE).add(target.position());
        var box = traveller.getDimensions(traveller.getPose()).makeBoundingBox(ahead);
        if (target.level().noCollision(box) && target.level().getWorldBorder().isWithinBounds(BlockPos.containing(ahead))) {
            return at(target.level().dimension(), ahead.x, ahead.y, ahead.z, Mth.wrapDegrees(yaw + 180), 0);
        }
        return at(target.level().dimension(), target.getX(), target.getY(), target.getZ(), traveller.getYRot(), traveller.getXRot());
    }
    /** Lets a receptacle at the partner's location ignore the arriving entity until it leaves the portal. */
    public static void notifyArriving(MinecraftServer server, BoundLink link, Entity entity) {
        if (link.isPlayer()) return;
        BoundLinkData.Holder holder = BoundLinkData.get(server).get(link.partnerId());
        if (holder == null || holder.player().isPresent()) return;
        ServerLevel level = server.getLevel(holder.dimension());
        if (level != null && level.isLoaded(holder.pos()) && level.getBlockEntity(holder.pos()) instanceof DislocatorReceptacleBlockEntity receptacle) {
            receptacle.entityArriving(entity);
        }
    }
    public static boolean carries(Player player, String linkId) { return contains(player.getInventory(), linkId); }
    public static boolean contains(Container container, String linkId) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (linkId.equals(pairId(container.getItem(slot)))) return true;
        }
        return false;
    }
    /** Records that a block now holds this half; call whenever a holder's inventory changes. */
    public static void storedAt(ServerLevel level, BlockPos pos, ItemStack stack) {
        String id = pairId(stack);
        if (id != null) BoundLinkData.get(level.getServer()).storedAt(id, level.dimension(), pos);
    }
    private static DislocatorDestination at(net.minecraft.resources.ResourceKey<Level> dimension, double x, double y, double z, float yaw, float pitch) {
        return new DislocatorDestination(dimension, x, y, z, yaw, Math.clamp(pitch, -90, 90));
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        BoundLink link = link(stack);
        if (link == null) {
            tooltip.accept(Component.translatable("info.de.bound_dislocator.invalid").withStyle(ChatFormatting.RED));
        } else if (link.isPlayer()) {
            tooltip.accept(Component.translatable("info.de.bound_dislocator.player_link").append(": " + link.playerName()).withStyle(ChatFormatting.BLUE));
        } else {
            tooltip.accept(Component.translatable("info.de.bound_dislocator.half", String.valueOf(Character.toUpperCase(link.pair().label()))).withStyle(ChatFormatting.GRAY));
            tooltip.accept(BoundLinkCache.describe(link.partnerId()));
        }
    }
}
