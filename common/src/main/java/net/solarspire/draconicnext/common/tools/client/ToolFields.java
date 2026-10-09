package net.solarspire.draconicnext.common.tools.client;

import net.solarspire.draconicnext.api.tools.ToolType;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.tools.ConfigurableItem;
import net.solarspire.draconicnext.common.tools.ToolField;
import net.solarspire.draconicnext.common.tools.ToolItem;
import net.solarspire.draconicnext.common.tools.ToolsContent;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the configuration screens list for an item: its {@link ToolField}s, a junk filter button on tools that have one
 * (placed just before the "enable junk filter" switch) and a switch per enchantment on non-hoe tools (applied or
 * switched off). Also formats values for the screens and the HUD.
 */
public final class ToolFields {
    private ToolFields() {}
    /** How a field is edited. */
    public enum Control { SLIDER, CHOICE, SWITCH }
    /** One row: a tool field, an enchantment switch ({@code field == null}) or the junk filter button (both null). */
    public record Row(String key, ToolField field, Holder<Enchantment> enchantment, int level, Control control) {
        public boolean opensFilter() { return field == null && enchantment == null; }
    }
    /** Fields shown as signed percentages ("+25%"). */
    private static final Set<String> SIGNED_PERCENT = Set.of("armorFSpeedModifier", "armorSpeedModifier", "armorJumpModifier", "bowArrowSpeedModifier");

    public static List<Row> rows(ItemStack stack) {
        List<Row> rows = new ArrayList<>();
        if (!(stack.getItem() instanceof ConfigurableItem configurable)) return rows;
        boolean filter = stack.getItem() instanceof ToolItem tool && tool.hasJunkFilter();
        for (ToolField field : configurable.fields(stack)) {
            if (filter && field.key().equals("enableJunkFilter")) rows.add(new Row("junkFilter", null, null, 0, Control.SWITCH));
            Control control = switch (field.kind()) {
                case BOOLEAN -> Control.SWITCH;
                case AOE -> Control.CHOICE;
                case INTEGER, DECIMAL -> Control.SLIDER;
            };
            rows.add(new Row(field.key(), field, null, 0, control));
        }
        if (stack.getItem() instanceof ToolItem tool && tool.type() != ToolType.HOE) {
            Map<Holder<Enchantment>, Integer> enchantments = new LinkedHashMap<>();
            for (ItemEnchantments set : List.of(stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY),
                    stack.getOrDefault(ToolsContent.get().disabledEnchantments.get(), ItemEnchantments.EMPTY))) {
                for (var entry : set.entrySet()) enchantments.putIfAbsent(entry.getKey(), entry.getIntValue());
            }
            enchantments.entrySet().stream().sorted(Comparator.comparing(entry -> id(entry.getKey())))
                    .forEach(entry -> rows.add(new Row(id(entry.getKey()), null, entry.getKey(), entry.getValue(), Control.SWITCH)));
        }
        return rows;
    }
    public static String id(Holder<Enchantment> enchantment) { return enchantment.unwrapKey().map(key -> key.identifier().toString()).orElse(""); }

    public static String name(Row row) {
        if (row.enchantment() != null) return Enchantment.getFullname(row.enchantment(), row.level()).getString();
        return Fmt.tr("config.field." + row.key() + ".entry");
    }
    public static String descriptionKey(Row row) {
        return row.enchantment() != null ? "config.field.toggleEnchant.description" : "config.field." + row.key() + ".description";
    }
    /** Current value; enchantment switches read 1 while the enchantment is applied. */
    public static double value(Row row, ItemStack stack) {
        if (row.enchantment() != null) return stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).getLevel(row.enchantment()) > 0 ? 1 : 0;
        return row.field() == null ? 0 : ConfigurableItem.value(stack, row.key());
    }
    /** The value as the screens show it. */
    public static String text(Row row, ItemStack stack) {
        if (row.opensFilter()) return Fmt.tr("config.field.junkFilter.button");
        double value = value(row, stack);
        if (row.enchantment() != null || row.field().kind() == ToolField.Kind.BOOLEAN) return Fmt.tr(value != 0 ? "config.field.on.state" : "config.field.off.state");
        return switch (row.field().kind()) {
            case AOE -> area((int) value);
            default -> decorate(row, row.field().kind() == ToolField.Kind.INTEGER ? Long.toString(Math.round(value)) : Fmt.decimal(value, 2), true);
        };
    }
    /** The value a slider at {@code position} (0..1) selects, snapped to the field's step. */
    public static double valueAt(Row row, double position) {
        ToolField field = row.field();
        double raw = field.min() + Math.clamp(position, 0, 1) * (field.max() - field.min());
        double step = field.step() > 0 ? field.step() : 1;
        return field.clamp(field.min() + Math.round((raw - field.min()) / step) * step);
    }
    /** Slider text while dragging (no sign prefix). */
    public static String previewAt(Row row, double position) {
        double value = valueAt(row, position);
        return decorate(row, row.field().kind() == ToolField.Kind.INTEGER ? Long.toString(Math.round(value)) : Fmt.decimal(value, 2), false);
    }
    public static double position(Row row, ItemStack stack) {
        ToolField field = row.field();
        return field.max() == field.min() ? 0 : (value(row, stack) - field.min()) / (field.max() - field.min());
    }
    /** Area choices, radius to "NxN". */
    public static Map<Integer, String> choices(Row row) {
        Map<Integer, String> choices = new LinkedHashMap<>();
        for (int radius = (int) row.field().min(); radius <= (int) row.field().max(); radius++) choices.put(radius, area(radius));
        return choices;
    }
    private static String area(int radius) { int side = radius * 2 + 1; return side + "x" + side; }
    private static String decorate(Row row, String number, boolean sign) {
        boolean signed = SIGNED_PERCENT.contains(row.key());
        return (signed && sign ? "+" : "") + number + (signed || row.key().equals("digSpeed") ? "%" : "");
    }
}
