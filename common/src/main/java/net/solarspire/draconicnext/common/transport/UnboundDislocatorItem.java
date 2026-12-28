package net.solarspire.draconicnext.common.transport;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Crafted, not yet linked bound dislocators. Using the point-to-point item replaces it with a matched pair (halves a and
 * b); the player item binds itself to the user.
 */
public final class UnboundDislocatorItem extends Item {
    private final boolean player;
    public UnboundDislocatorItem(Properties properties, boolean player) { super(properties); this.player = player; }

    @Override public InteractionResult use(Level level, Player user, InteractionHand hand) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        var content = TransportContent.get();
        if (player) {
            ItemStack bound = new ItemStack(content.boundDislocator.get());
            bound.set(content.boundLink.get(), BoundLink.player(user.getUUID(), user.getName().getString()));
            user.setItemInHand(hand, bound);
        } else {
            // Half a replaces the unbound item in hand; half b goes to the inventory (or the ground).
            UUID key = UUID.randomUUID();
            ItemStack first = new ItemStack(content.boundDislocator.get()), second = new ItemStack(content.boundDislocator.get());
            first.set(content.boundLink.get(), new BoundLink(key, 0, ""));
            second.set(content.boundLink.get(), new BoundLink(key, 1, ""));
            user.setItemInHand(hand, first);
            if (!user.getInventory().add(second)) user.drop(second, false, net.minecraft.util.Prediction.SERVER_ONLY);
        }
        return InteractionResult.SUCCESS;
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable(player ? "info.de.bound_dislocator.click_to_link_self" : "info.de.bound_dislocator.click_to_link").withStyle(ChatFormatting.GREEN));
    }
}
