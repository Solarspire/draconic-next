package net.solarspire.draconicnext.common.tools;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/**
 * Tool configuration and key actions. {@code slot} is a player inventory index (0-35 main, 36-39 armor, 40 offhand)
 * chosen in the configuration screen, or {@link #HELD}: the main-hand item, else the offhand item. Area cycling always
 * uses the main hand. Every value is validated and clamped against the item's own fields.
 */
public record ToolActionPayload(Action action, int slot, String key, double value) implements CustomPacketPayload {
    public static final int HELD = -1;
    public enum Action { SET_FIELD, NEXT_PROFILE, RENAME_PROFILE, TOGGLE_ENCHANT, OPEN_JUNK_FILTER, CYCLE_DIG_AOE, CYCLE_ATTACK_AOE }
    public static final Type<ToolActionPayload> TYPE = new Type<>(DraconicNext.id("tool_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ToolActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.<Action>idMapper(index -> Action.values()[index], Action::ordinal), ToolActionPayload::action,
            ByteBufCodecs.VAR_INT, ToolActionPayload::slot,
            ByteBufCodecs.stringUtf8(64), ToolActionPayload::key,
            ByteBufCodecs.DOUBLE, ToolActionPayload::value,
            ToolActionPayload::new);
    public ToolActionPayload(Action action) { this(action, HELD, "", 0); }
    public ToolActionPayload(Action action, String key, double value) { this(action, HELD, key, value); }
    @Override public Type<ToolActionPayload> type() { return TYPE; }

    /** The configured stack, or empty for an invalid slot. */
    private ItemStack target(ServerPlayer player) {
        if (action == Action.CYCLE_DIG_AOE || action == Action.CYCLE_ATTACK_AOE) return player.getMainHandItem();
        if (slot == HELD) return player.getMainHandItem().isEmpty() ? player.getOffhandItem() : player.getMainHandItem();
        var inventory = player.getInventory();
        return slot >= 0 && slot < inventory.getContainerSize() ? inventory.getItem(slot) : ItemStack.EMPTY;
    }

    public void handle(ServerPlayer player) {
        ItemStack stack = target(player);
        if (!(stack.getItem() instanceof ConfigurableItem configurable) || player.isSpectator()) return;
        switch (action) {
            case SET_FIELD -> ConfigurableItem.set(stack, key, value);
            case NEXT_PROFILE -> {
                ToolData.Config config = ConfigurableItem.config(stack).next();
                stack.set(ToolsContent.get().config.get(), config);
                player.sendOverlayMessage(Component.literal(config.name(config.selected())));
            }
            case RENAME_PROFILE -> {
                String name = key.strip();
                if (name.length() > 32 || name.chars().anyMatch(Character::isISOControl)) return;
                ToolData.Config config = ConfigurableItem.config(stack);
                stack.set(ToolsContent.get().config.get(), config.withCurrent(config.current().named(name)));
            }
            case TOGGLE_ENCHANT -> toggleEnchant(player, stack);
            case OPEN_JUNK_FILTER -> {
                if (stack.getItem() instanceof ToolItem tool && tool.hasJunkFilter()) JunkFilterMenu.open(player, stack, tool);
            }
            case CYCLE_DIG_AOE -> {
                if (!(stack.getItem() instanceof ToolItem tool) || !tool.type().mining()) return;
                String field = value != 0 ? "digDepth" : "digAOE";
                ToolField definition = ToolField.find(configurable.fields(stack), field);
                if (definition == null) return;
                int next = ToolItem.rules().cycle(ConfigurableItem.integer(stack, field), (int) definition.min(), (int) definition.max());
                ConfigurableItem.set(stack, field, next);
                player.sendOverlayMessage(Component.translatable("config.field." + field + ".entry").append(": " + definition.display(next)));
            }
            case CYCLE_ATTACK_AOE -> {
                if (!(stack.getItem() instanceof ToolItem tool) || !tool.type().sweeps()) return;
                double next = ToolItem.rules().cycleAttackRadius(ConfigurableItem.value(stack, "attackAOE"), tool.maxAttackRadius(stack), value != 0);
                ConfigurableItem.set(stack, "attackAOE", next);
                player.sendOverlayMessage(Component.translatable("config.field.attackAOE.entry").append(": " + ToolField.find(configurable.fields(stack), "attackAOE").display(next)));
            }
        }
    }
    /** Moves an enchantment between the active and disabled lists (shared by all profiles). */
    private void toggleEnchant(ServerPlayer player, ItemStack stack) {
        if (!(stack.getItem() instanceof ToolItem)) return;
        Identifier id = Identifier.tryParse(key);
        if (id == null) return;
        var disabledType = ToolsContent.get().disabledEnchantments.get();
        ItemEnchantments active = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        ItemEnchantments disabled = stack.getOrDefault(disabledType, ItemEnchantments.EMPTY);
        for (boolean fromActive : new boolean[]{true, false}) {
            ItemEnchantments source = fromActive ? active : disabled;
            for (Holder<Enchantment> holder : source.keySet()) {
                if (holder.unwrapKey().map(resourceKey -> resourceKey.identifier().equals(id)).orElse(false)) {
                    // An enchantment applied while this one was off may exclude it.
                    if (!fromActive && !EnchantmentHelper.isEnchantmentCompatible(active.keySet(), holder)) {
                        player.sendOverlayMessage(Component.translatable("message.draconicnext.enchant_incompatible", holder.value().description()));
                        return;
                    }
                    int level = source.getLevel(holder);
                    ItemEnchantments.Mutable from = new ItemEnchantments.Mutable(source), to = new ItemEnchantments.Mutable(fromActive ? disabled : active);
                    from.set(holder, 0);
                    to.set(holder, level);
                    stack.set(DataComponents.ENCHANTMENTS, fromActive ? from.toImmutable() : to.toImmutable());
                    stack.set(disabledType, fromActive ? to.toImmutable() : from.toImmutable());
                    return;
                }
            }
        }
    }
}
