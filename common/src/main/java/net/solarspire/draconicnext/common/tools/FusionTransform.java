package net.solarspire.draconicnext.common.tools;

import net.solarspire.draconicnext.api.tools.ToolRules;
import net.solarspire.draconicnext.api.tools.ToolUpgrade;
import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import java.util.Locale;
import java.util.Optional;

/**
 * Optional result transform of a {@code draconicnext:fusion} recipe (JSON field {@code "transform"}):
 * <ul>
 * <li>{@code {"type": "copy_catalyst"}}: tier-up recipes; the result keeps the catalyst's energy, upgrades (clamped to the
 * result's caps), enchantments, configuration, junk filter and name.</li>
 * <li>{@code {"type": "upgrade", "upgrade": "dig_speed", "level": 2}}: the catalyst itself gains the upgrade level.
 * Levels go in order, within the item's tier cap and upgrade budget (docs/next/gear.md section 2); the upgrade key
 * ingredient is returned to its injector.</li>
 * </ul>
 */
public record FusionTransform(Kind kind, Optional<ToolUpgrade> upgrade, int level) {
    public enum Kind { COPY_CATALYST, UPGRADE }
    private static final Codec<Kind> KIND_CODEC = Codec.STRING.comapFlatMap(name -> {
        for (Kind kind : Kind.values()) if (kind.name().toLowerCase(Locale.ROOT).equals(name)) return DataResult.success(kind);
        return DataResult.error(() -> "Unknown fusion transform " + name);
    }, kind -> kind.name().toLowerCase(Locale.ROOT));
    private static final Codec<ToolUpgrade> UPGRADE_CODEC = Codec.STRING.comapFlatMap(id -> {
        try { return DataResult.success(ToolUpgrade.byId(id)); }
        catch (IllegalArgumentException e) { return DataResult.error(e::getMessage); }
    }, ToolUpgrade::id);
    public static final Codec<FusionTransform> CODEC = RecordCodecBuilder.<FusionTransform>create(instance -> instance.group(
            KIND_CODEC.fieldOf("type").forGetter(FusionTransform::kind),
            UPGRADE_CODEC.optionalFieldOf("upgrade").forGetter(FusionTransform::upgrade),
            Codec.intRange(0, 15).optionalFieldOf("level", 0).forGetter(FusionTransform::level)
    ).apply(instance, FusionTransform::new)).validate(transform -> transform.kind == Kind.UPGRADE
            && (transform.upgrade.isEmpty() || transform.level < 1 || transform.level > transform.upgrade.get().maxLevel())
            ? DataResult.error(() -> "Upgrade transforms need an upgrade and a level from 1 to its maximum") : DataResult.success(transform));
    public static final StreamCodec<ByteBuf, FusionTransform> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.<Kind>idMapper(index -> Kind.values()[index], Kind::ordinal), FusionTransform::kind,
            ByteBufCodecs.optional(ByteBufCodecs.<ToolUpgrade>idMapper(index -> ToolUpgrade.values()[index], ToolUpgrade::ordinal)), FusionTransform::upgrade,
            ByteBufCodecs.VAR_INT, FusionTransform::level,
            FusionTransform::new);

    /** Why an upgrade transform cannot use this catalyst; {@code OK} for copy transforms. */
    public ToolRules.UpgradeCheck check(ItemStack catalyst) {
        if (kind == Kind.COPY_CATALYST) return ToolRules.UpgradeCheck.OK;
        ToolUpgrade key = upgrade.orElseThrow();
        if (!(catalyst.getItem() instanceof UpgradableItem item)) return ToolRules.UpgradeCheck.NOT_APPLICABLE;
        return DraconicNext.core().toolRules().checkUpgrade(item.validUpgrades(catalyst).contains(key),
                item.maxUpgradeLevel(catalyst, key), UpgradableItem.level(catalyst, key), level,
                UpgradableItem.pointsUsed(catalyst), item.upgradeBudget(catalyst));
    }
    public boolean accepts(ItemStack catalyst) { return !catalyst.isEmpty() && check(catalyst) == ToolRules.UpgradeCheck.OK; }
    /** Translation key describing {@link #check}. */
    public String reason(ItemStack catalyst) {
        return switch (check(catalyst)) {
            case OK -> "";
            case NOT_APPLICABLE -> "upgrade.de.upgradeNA.info";
            case LEVEL_TOO_HIGH -> "upgrade.de.upgradeLevelToHigh.info";
            case ALREADY_APPLIED -> "upgrade.de.upgradeApplied.info";
            case PREVIOUS_REQUIRED -> "upgrade.de.upgradePrevLevelRequired.info";
            case NO_CAPACITY -> "upgrade.draconicnext.no_capacity";
        };
    }
    /** The crafted stack for a matching catalyst; {@code result} is the recipe's own result template. */
    public ItemStack apply(ItemStack catalyst, ItemStack result) {
        if (kind == Kind.UPGRADE) {
            ItemStack upgraded = catalyst.copyWithCount(1);
            UpgradableItem.setLevel(upgraded, upgrade.orElseThrow(), level);
            return upgraded;
        }
        ItemStack output = result.copy();
        var tools = ToolsContent.get();
        copy(DraconicNext.content().portableEnergy.get(), catalyst, output);
        copy(DataComponents.ENCHANTMENTS, catalyst, output);
        copy(DataComponents.CUSTOM_NAME, catalyst, output);
        copy(tools.disabledEnchantments.get(), catalyst, output);
        copy(tools.config.get(), catalyst, output);
        copy(tools.junkFilter.get(), catalyst, output);
        if (output.getItem() instanceof UpgradableItem target) {
            ToolData.Upgrades kept = ToolData.Upgrades.EMPTY;
            for (ToolUpgrade key : target.validUpgrades(output)) {
                int value = Math.min(UpgradableItem.level(catalyst, key), target.maxUpgradeLevel(output, key));
                if (value > 0) kept = kept.with(key, value);
            }
            if (!kept.levels().isEmpty()) output.set(tools.upgrades.get(), kept);
        }
        return output;
    }
    /** Upgrade keys of an upgrade transform stay in their injector instead of being consumed. */
    public boolean keeps(ItemStack injectorItem) {
        return kind == Kind.UPGRADE && injectorItem.getItem() instanceof ToolUpgradeItem key && upgrade.isPresent() && key.upgrade() == upgrade.get();
    }
    private static <T> void copy(DataComponentType<T> type, ItemStack from, ItemStack to) {
        T value = from.get(type);
        if (value != null) to.set(type, value);
    }
}
