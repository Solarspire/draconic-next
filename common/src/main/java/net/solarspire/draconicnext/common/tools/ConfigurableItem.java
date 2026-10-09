package net.solarspire.draconicnext.common.tools;

import net.minecraft.world.item.ItemStack;
import java.util.List;

/**
 * Items with profile-based configuration. Values live in the
 * {@code draconicnext:tool_config} component; out-of-range stored values are clamped on read, so upgrade
 * changes never leave a tool in an invalid state.
 */
public interface ConfigurableItem {
    List<ToolField> fields(ItemStack stack);

    static ToolData.Config config(ItemStack stack) {
        return stack.getOrDefault(ToolsContent.get().config.get(), ToolData.Config.EMPTY);
    }
    /** The value of a field in the selected profile, or 0 when the item has no such field. */
    static double value(ItemStack stack, String key) {
        if (!(stack.getItem() instanceof ConfigurableItem item)) return 0;
        ToolField field = ToolField.find(item.fields(stack), key);
        if (field == null) return 0;
        Double stored = config(stack).current().values().get(key);
        return field.clamp(stored == null ? field.defaultValue() : stored);
    }
    static boolean flag(ItemStack stack, String key) { return value(stack, key) != 0; }
    static int integer(ItemStack stack, String key) { return (int) value(stack, key); }
    /** Stores a clamped value in the selected profile; returns false when the item has no such field. */
    static boolean set(ItemStack stack, String key, double value) {
        if (!(stack.getItem() instanceof ConfigurableItem item)) return false;
        ToolField field = ToolField.find(item.fields(stack), key);
        if (field == null) return false;
        ToolData.Config config = config(stack);
        stack.set(ToolsContent.get().config.get(), config.withCurrent(config.current().with(key, field.clamp(value))));
        return true;
    }
}
