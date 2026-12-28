package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

public final class DraconiumOreBlock extends Block {
    public DraconiumOreBlock(Properties properties) { super(properties); }
    @Override protected void spawnAfterBreak(BlockState state, ServerLevel level, BlockPos pos, ItemStack tool, boolean dropExperience, @Nullable Entity breaker) {
        super.spawnAfterBreak(state, level, pos, tool, dropExperience, breaker);
        var enchantments = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        if (dropExperience && EnchantmentHelper.getItemEnchantmentLevel(enchantments.getOrThrow(Enchantments.SILK_TOUCH), tool) == 0) {
            int fortune = EnchantmentHelper.getItemEnchantmentLevel(enchantments.getOrThrow(Enchantments.FORTUNE), tool);
            popExperience(level, pos, DraconicNext.core().oreRules().draconiumExperience(fortune, level.getRandom()::nextInt));
        }
    }
}
