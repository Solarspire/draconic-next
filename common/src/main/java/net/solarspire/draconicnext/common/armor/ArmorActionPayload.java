package net.solarspire.draconicnext.common.armor;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.tools.ConfigurableItem;
import net.solarspire.draconicnext.common.tools.ToolData;
import net.solarspire.draconicnext.common.tools.ToolsContent;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/**
 * Armor key actions and configuration edits. {@code slot} and {@code value} are only used by {@link Action#CONFIGURE}
 * and {@link Action#SELECT_PROFILE}; the server validates the slot, item and field before changing anything.
 */
public record ArmorActionPayload(Action action, EquipmentSlot slot, String key, double value) implements CustomPacketPayload {
    public enum Action { TOGGLE_SHIELDS, CYCLE_ARMOR_PROFILES, CONFIGURE, SELECT_PROFILE }
    public static final Type<ArmorActionPayload> TYPE = new Type<>(DraconicNext.id("armor_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ArmorActionPayload> STREAM_CODEC = StreamCodec.of(
            (buffer, value) -> {
                buffer.writeVarInt(value.action.ordinal());
                EquipmentSlot.STREAM_CODEC.encode(buffer, value.slot);
                buffer.writeUtf(value.key, 64);
                buffer.writeDouble(value.value);
            },
            buffer -> {
                int action = buffer.readVarInt();
                if (action < 0 || action >= Action.values().length) throw new IllegalArgumentException("Invalid armor action");
                return new ArmorActionPayload(Action.values()[action], EquipmentSlot.STREAM_CODEC.decode(buffer), buffer.readUtf(64), buffer.readDouble());
            });
    public static ArmorActionPayload of(Action action) { return new ArmorActionPayload(action, EquipmentSlot.MAINHAND, "", 0); }
    @Override public Type<ArmorActionPayload> type() { return TYPE; }

    public void handle(ServerPlayer player) {
        switch (action) {
            case TOGGLE_SHIELDS -> ArmorHandler.toggleShields(player);
            case CYCLE_ARMOR_PROFILES -> cycleArmorProfiles(player);
            case CONFIGURE -> {
                ItemStack stack = player.getItemBySlot(slot);
                if (slot != EquipmentSlot.BODY && slot != EquipmentSlot.SADDLE && Double.isFinite(value)) ConfigurableItem.set(stack, key, value);
            }
            case SELECT_PROFILE -> {
                ItemStack stack = player.getItemBySlot(slot);
                int profile = (int) value;
                if (stack.getItem() instanceof ConfigurableItem && profile >= 0 && profile < ToolData.PROFILES) {
                    stack.set(ToolsContent.get().config.get(), new ToolData.Config(profile, ConfigurableItem.config(stack).profiles()));
                }
            }
        }
    }

    /** Armor profile key: advances every configurable armor piece, helmet first. */
    private static void cycleArmorProfiles(ServerPlayer player) {
        MutableComponent message = Component.empty();
        String[] names = {"0", "1", "2", "3"};
        EquipmentSlot[] order = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        boolean any = false;
        for (int i = 0; i < order.length; i++) {
            ItemStack stack = player.getItemBySlot(order[i]);
            if (!(stack.getItem() instanceof ConfigurableItem)) continue;
            ToolData.Config current = ConfigurableItem.config(stack);
            ToolData.Config config = new ToolData.Config((current.selected() + 1) % ToolData.PROFILES, current.profiles());
            stack.set(ToolsContent.get().config.get(), config);
            if (any) message.append("  ");
            message.append(Component.translatable("config.de.armor_profile_" + names[i] + ".msg")).append(" " + config.name(config.selected()));
            any = true;
        }
        if (any) player.sendSystemMessage(message, true);
    }
}
