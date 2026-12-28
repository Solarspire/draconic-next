package net.solarspire.draconicnext.common.loot;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootContextUser;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.util.context.ContextKey;
import java.util.Set;

/** Draconium ore dust count from {@code OreRules}: a base roll plus one bonus roll per fortune level, not vanilla's ore multiplier. */
public final class DraconiumDustFunction implements LootItemFunction, LootContextUser {
    public static final MapCodec<DraconiumDustFunction> CODEC = MapCodec.unit(new DraconiumDustFunction());
    @Override public MapCodec<DraconiumDustFunction> codec() { return CODEC; }
    @Override public Set<ContextKey<?>> getRequiredParams() { return Set.of(LootContextParams.TOOL); }
    @Override public ItemStack apply(ItemStack stack, LootContext context) {
        var tool = context.getOptional(LootContextParams.TOOL);
        int fortune = tool == null ? 0 : EnchantmentHelper.getItemEnchantmentLevel(
                context.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.FORTUNE), tool);
        stack.setCount(DraconicNext.core().oreRules().draconiumDust(fortune, context.getRandom()::nextInt));
        return stack;
    }
}
