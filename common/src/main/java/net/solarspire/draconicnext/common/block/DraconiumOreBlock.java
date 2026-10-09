package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class DraconiumOreBlock extends Block {
    public static final MapCodec<DraconiumOreBlock> CODEC = simpleCodec(DraconiumOreBlock::new);
    public DraconiumOreBlock(Properties properties) { super(properties); }
    @Override protected MapCodec<DraconiumOreBlock> codec() { return CODEC; }
    @Override protected void spawnAfterBreak(BlockState state, ServerLevel level, BlockPos pos, ItemStack tool, boolean dropExperience) {
        super.spawnAfterBreak(state, level, pos, tool, dropExperience);
        var enchantments = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        if (dropExperience && EnchantmentHelper.getItemEnchantmentLevel(enchantments.getOrThrow(Enchantments.SILK_TOUCH), tool) == 0) {
            int fortune = EnchantmentHelper.getItemEnchantmentLevel(enchantments.getOrThrow(Enchantments.FORTUNE), tool);
            popExperience(level, pos, DraconicNext.core().oreRules().draconiumExperience(fortune, level.getRandom()::nextInt));
        }
    }
}
