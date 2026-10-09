package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.block.state.BlockState;

/** Disenchanter adapter (docs/next/machines.md section 4): slots are input item, plain books and the output book. */
public final class DisenchanterBlockEntity extends MachineInventory {
    public static final TagKey<Item> BLACKLIST = TagKey.create(Registries.ITEM, DraconicNext.id("disenchanter_blacklist"));
    public DisenchanterBlockEntity(BlockPos pos, BlockState state) { super(DraconicNext.content().disenchanterEntity.get(), pos, state, 3); }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot == 0 ? !stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).isEmpty()
                && !stack.is(BLACKLIST) && !BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals("tconstruct") : slot == 1 && stack.is(Items.BOOK);
    }
    /** Curses stay bound to the item. */
    public static boolean extractable(Holder<Enchantment> enchantment) { return !enchantment.is(EnchantmentTags.CURSE); }
    /** Level cost of extracting {@code level} of the enchantment at the server's configured multiplier. */
    public static int cost(Holder<Enchantment> enchantment, int level, double multiplier) {
        return DraconicNext.core().machineRules().disenchantCost(level, Math.max(0, enchantment.value().getAnvilCost()), multiplier);
    }
    public boolean extract(ServerPlayer player, int enchantmentId) {
        if (level == null || player.level() != level || !player.mayBuild() || !stillValid(player) || !level.mayInteract(player, worldPosition)) return false;
        ItemStack input = getItem(0), books = getItem(1);
        if (!canPlaceItem(0, input) || !books.is(Items.BOOK) || !getItem(2).isEmpty()) return false;
        var enchantments = input.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        var registry = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var chosen = enchantments.keySet().stream().filter(holder -> registry.getId(holder.value()) == enchantmentId).findFirst().orElse(null);
        if (chosen == null || !extractable(chosen)) return false;
        int enchantmentLevel = enchantments.getLevel(chosen);
        int cost = cost(chosen, enchantmentLevel, DraconicNext.config().tweaks().disenchanterCostMultiplier());
        if (!player.getAbilities().instabuild && player.experienceLevel < cost) {
            if (player.connection != null) player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("chat.dissEnchanter.notEnoughLevels.msg", cost).withStyle(net.minecraft.ChatFormatting.RED));
            return false;
        }
        ItemStack remaining = input.copy(), book = EnchantmentHelper.createBook(new EnchantmentInstance(chosen, enchantmentLevel));
        var mutable = new ItemEnchantments.Mutable(enchantments); mutable.removeIf(chosen::equals);
        var left = mutable.toImmutable();
        remaining.set(DataComponents.ENCHANTMENTS, left);
        remaining.set(DataComponents.REPAIR_COST, DraconicNext.core().machineRules().strippedRepairCost(
                Math.max(0, input.getOrDefault(DataComponents.REPAIR_COST, 0)), left.size()));
        if (!player.getAbilities().instabuild) player.giveExperienceLevels(-cost);
        books.shrink(1); setItem(0, remaining); setItem(2, book); inventoryChanged();
        return true;
    }
}
