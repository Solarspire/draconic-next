package net.solarspire.draconicnext.common.transport;

import net.solarspire.draconicnext.api.transport.TransportRules.TripCost;
import net.solarspire.draconicnext.api.transport.TransportRules.Use;
import net.solarspire.draconicnext.common.item.DislocatorDestination;
import net.solarspire.draconicnext.common.item.DislocatorItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import java.util.function.Consumer;

/**
 * Advanced dislocator: up to 64 named destinations and a 512-point pearl fuel tank. Jumps cost fuel by distance and
 * dimension (docs/next/transport.md section 1.2); other players may be sent when they consent by sneaking, at double cost.
 */
public final class AdvancedDislocatorItem extends DislocatorItem {
    /** Client hook installed by the transport client setup; opens the destination screen for the held dislocator. */
    public static volatile Runnable openScreen = () -> {};
    public AdvancedDislocatorItem(Properties properties) { super(properties); }

    public static AdvancedDislocatorData data(ItemStack stack) {
        return stack.getOrDefault(TransportContent.get().advancedData.get(), AdvancedDislocatorData.EMPTY);
    }
    public static void setData(ItemStack stack, AdvancedDislocatorData data) { stack.set(TransportContent.get().advancedData.get(), data); }
    /** The advanced dislocator in the main hand, else the off hand. */
    public static ItemStack held(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof AdvancedDislocatorItem) return stack;
        }
        return ItemStack.EMPTY;
    }
    public static InteractionHand heldHand(Player player) {
        return player.getMainHandItem().getItem() instanceof AdvancedDislocatorItem ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown() || data(stack).selectedEntry() == null) {
            if (level.isClientSide()) openScreen.run();
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer) dislocate(stack, serverPlayer, serverPlayer, hand, Use.SELF, true);
        return InteractionResult.SUCCESS;
    }
    @Override public boolean bind(ItemStack stack, Player player) { return false; }
    @Override public boolean hasTarget(ItemStack stack) { return data(stack).selectedEntry() != null; }
    @Override public DislocatorDestination destination(ItemStack stack, ServerPlayer user, Entity traveller) {
        var entry = data(stack).selectedEntry();
        return entry == null ? null : entry.destination();
    }
    @Override protected boolean canSend(ServerPlayer user, Entity entity) {
        if (entity instanceof Player target) {
            if (!target.isShiftKeyDown()) tell(user, Component.translatable("msg.teleporterPlayerConsent.txt"));
            return target.isShiftKeyDown();
        }
        return super.canSend(user, entity);
    }
    @Override protected TripCost cost(ItemStack stack, ServerPlayer user, Entity traveller, DislocatorDestination destination, Use use) {
        boolean otherPlayer = use == Use.SEND && traveller instanceof Player;
        return new TripCost(rules().advancedTripFuel(distance(traveller, destination), crossesDimension(traveller, destination), otherPlayer), 0, 0);
    }
    @Override protected Component shortfall(ItemStack stack, ServerPlayer user, Use use, TripCost cost) {
        return data(stack).fuel() >= cost.charges() ? null : Component.translatable("msg.teleporterOutOfFuel.txt");
    }
    @Override protected void pay(ItemStack stack, ServerPlayer user, InteractionHand hand, Use use, TripCost cost) {
        var data = data(stack);
        setData(stack, data.withFuel(Math.max(0, data.fuel() - cost.charges())));
    }
    @Override protected void notFound(ItemStack stack, ServerPlayer user) {
        tell(user, Component.translatable("message.draconicnext.dislocator_no_destination"));
    }
    @Override public boolean portalReady(ItemStack stack, net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos origin) {
        var entry = data(stack).selectedEntry();
        if (entry == null) return false;
        var destination = entry.destination();
        boolean cross = level.dimension() != destination.dimension();
        double distance = cross ? 0 : Math.sqrt(net.minecraft.world.phys.Vec3.atCenterOf(origin).distanceToSqr(destination.x(), destination.y(), destination.z()));
        return data(stack).fuel() >= rules().advancedTripFuel(distance, cross, false);
    }
    /** Fuel the selected destination costs from the user's position, for screens and tooltips. */
    public static int selectedCost(ItemStack stack, Entity from) {
        var entry = data(stack).selectedEntry();
        if (entry == null) return 0;
        return rules().advancedTripFuel(distance(from, entry.destination()), crossesDimension(from, entry.destination()), false);
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        var data = data(stack);
        var selected = data.selectedEntry();
        if (selected != null) tooltip.accept(Component.literal(selected.name()).withStyle(ChatFormatting.GOLD));
        tooltip.accept(Component.translatable("info.teleporterInfFuel.txt").append(" " + data.fuel() + " / " + AdvancedDislocatorData.MAX_FUEL).withStyle(ChatFormatting.WHITE));
        tooltip.accept(Component.translatable("info.teleporterInfGUI.txt").withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
        tooltip.accept(Component.translatable("info.teleporterInfScroll.txt").withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
    }
}
