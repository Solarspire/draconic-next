package net.solarspire.draconicnext.common.item;

import net.solarspire.draconicnext.api.crystal.CrystalController;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.wireless.CrystalNode;
import net.solarspire.draconicnext.common.wireless.WirelessLinking;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerPlayer;

public final class CrystalBinderItem extends Item {
    public CrystalBinderItem(Properties properties) { super(properties); }
    /**
     * Links devices before their own screen can open. Overrides NeoForge's IItemExtension hook, which shared code
     * cannot name; on Fabric nothing calls it, so machines with a screen are bound while sneaking.
     */
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) { return WirelessLinking.useFirst(context); }
    @Override public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        if (context.getPlayer() == null || !level.mayInteract(context.getPlayer(), context.getClickedPos())) return InteractionResult.FAIL;
        CrystalNode target = CrystalNode.of(level.getBlockEntity(context.getClickedPos()));
        // Non-crystal devices link to a selected wireless crystal.
        if (target == null) return WirelessLinking.useOnDevice(context);
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        ItemStack stack = context.getItemInHand();
        var component = DraconicNext.content().binderTarget.get();
        GlobalPos selected = stack.get(component);
        if (context.getPlayer().isShiftKeyDown() || selected == null) {
            stack.set(component, GlobalPos.of(level.dimension(), context.getClickedPos()));
            if (context.getPlayer() instanceof ServerPlayer player) player.sendSystemMessage(Component.translatable("message.draconicnext.binder_selected"), true);
            return InteractionResult.SUCCESS;
        }
        if (!level.mayInteract(context.getPlayer(), selected.pos())) return InteractionResult.FAIL;
        double reach = CrystalController.MAX_LINK_RANGE + 1;
        if (!selected.dimension().equals(level.dimension()) || selected.pos().distSqr(context.getClickedPos()) > reach * reach) {
            if (context.getPlayer() instanceof ServerPlayer player) player.sendSystemMessage(Component.translatable("message.draconicnext.binder_failed"), true);
            return InteractionResult.FAIL;
        }
        CrystalNode origin = CrystalNode.of(CrystalNode.selected(level, selected.pos(), context.getClickedPos()));
        if (origin == null) {
            stack.remove(component);
            return InteractionResult.FAIL;
        }
        boolean linked = DraconicNext.core().linkRelays(origin.controller(), target.controller());
        if (linked) { origin.linksChanged(); target.linksChanged(); }
        if (context.getPlayer() instanceof ServerPlayer player) player.sendSystemMessage(Component.translatable(linked ? "message.draconicnext.binder_changed" : "message.draconicnext.binder_failed"), true);
        return linked ? InteractionResult.SUCCESS : InteractionResult.FAIL;
    }
}
