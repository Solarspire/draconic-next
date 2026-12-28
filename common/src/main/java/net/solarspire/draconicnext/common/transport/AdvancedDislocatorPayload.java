package net.solarspire.draconicnext.common.transport;

import net.solarspire.draconicnext.api.transport.TransportRules.Use;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.item.DislocatorItem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.StringUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.ArrayList;
import java.util.List;

/**
 * Every advanced dislocator screen and sneak-scroll action. The server re-reads the held stack and enforces list
 * limits, write protection and fuel; positions always come from the server-side player.
 */
public record AdvancedDislocatorPayload(Action action, int index, int value, String text) implements CustomPacketPayload {
    public enum Action { ADD, RENAME, SET_HERE, REMOVE, LOCK, SELECT, MOVE, ADD_FUEL, TELEPORT, CYCLE }
    public static final Type<AdvancedDislocatorPayload> TYPE = new Type<>(DraconicNext.id("advanced_dislocator"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AdvancedDislocatorPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT.map(id -> Action.values()[Mth.clamp(id, 0, Action.values().length - 1)], Action::ordinal), AdvancedDislocatorPayload::action,
            ByteBufCodecs.VAR_INT, AdvancedDislocatorPayload::index, ByteBufCodecs.VAR_INT, AdvancedDislocatorPayload::value,
            ByteBufCodecs.stringUtf8(AdvancedDislocatorData.MAX_NAME * 4), AdvancedDislocatorPayload::text, AdvancedDislocatorPayload::new);
    public static AdvancedDislocatorPayload of(Action action, int index, int value) { return new AdvancedDislocatorPayload(action, index, value, ""); }
    @Override public Type<AdvancedDislocatorPayload> type() { return TYPE; }

    public static void handle(AdvancedDislocatorPayload payload, ServerPlayer player) {
        ItemStack stack = AdvancedDislocatorItem.held(player);
        if (stack.isEmpty() || !player.isAlive()) return;
        var rules = DraconicNext.core().transportRules();
        var data = AdvancedDislocatorItem.data(stack);
        int count = data.destinations().size();
        var entry = data.entry(payload.index);
        boolean editable = entry != null && !entry.locked();
        switch (payload.action) {
            case ADD -> {
                String name = name(payload.text);
                if (name == null || count >= rules.maxDestinations()) return;
                List<AdvancedDislocatorData.Entry> list = new ArrayList<>(data.destinations());
                list.add(new AdvancedDislocatorData.Entry(name, DislocatorItem.here(player), false));
                data = data.withDestinations(list).withSelected(list.size() - 1);
            }
            case RENAME -> {
                String name = name(payload.text);
                if (!editable || name == null) return;
                data = data.with(payload.index, entry.withName(name));
            }
            case SET_HERE -> {
                if (!editable) return;
                data = data.with(payload.index, entry.withDestination(DislocatorItem.here(player)));
            }
            case REMOVE -> {
                if (!editable) return;
                List<AdvancedDislocatorData.Entry> list = new ArrayList<>(data.destinations());
                list.remove(payload.index);
                data = data.withDestinations(list).withSelected(rules.selectionAfterRemove(data.selected(), payload.index, list.size()));
            }
            case LOCK -> {
                if (entry == null) return;
                data = data.with(payload.index, entry.withLocked(payload.value != 0));
            }
            case SELECT -> data = data.withSelected(rules.clampSelection(payload.index, count));
            case CYCLE -> data = data.withSelected(rules.cycleSelection(data.selected(), count, payload.value));
            case MOVE -> {
                int target = rules.moveTarget(payload.index, count, payload.value != 0);
                if (target < 0) return;
                List<AdvancedDislocatorData.Entry> list = new ArrayList<>(data.destinations());
                list.set(target, list.set(payload.index, list.get(target)));
                data = data.withDestinations(list).withSelected(target);
            }
            case ADD_FUEL -> {
                int perPearl = DraconicNext.config().tweaks().transport().dislocatorChargePerPearl();
                var inventory = player.getInventory();
                int available = inventory.clearOrCountMatchingItems(item -> item.is(Items.ENDER_PEARL), true, 0, player.inventoryMenu.getCraftSlots());
                int pearls = rules.pearlsToConsume(data.fuel(), rules.refuelRequest(payload.value != 0), available, perPearl);
                if (pearls <= 0) {
                    player.sendSystemMessage(Component.translatable(available <= 0 ? "msg.teleporterOutOfPearls.txt" : "message.draconicnext.dislocator_tank_full"), true);
                    return;
                }
                int taken = inventory.clearOrCountMatchingItems(item -> item.is(Items.ENDER_PEARL), false, pearls, player.inventoryMenu.getCraftSlots());
                data = data.withFuel(rules.fuelAfterRefuel(data.fuel(), taken, perPearl));
                player.inventoryMenu.broadcastChanges();
            }
            case TELEPORT -> {
                if (entry == null) return;
                AdvancedDislocatorItem.setData(stack, data.withSelected(payload.index));
                ((AdvancedDislocatorItem) stack.getItem()).dislocate(stack, player, player, AdvancedDislocatorItem.heldHand(player), Use.SELF, true);
                return;
            }
        }
        AdvancedDislocatorItem.setData(stack, data);
    }
    private static String name(String raw) {
        String name = StringUtil.filterText(raw == null ? "" : raw).strip();
        if (name.length() > AdvancedDislocatorData.MAX_NAME) name = name.substring(0, AdvancedDislocatorData.MAX_NAME);
        return name.isEmpty() ? null : name;
    }
}
