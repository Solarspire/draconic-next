package net.solarspire.draconicnext.common.item;

import net.solarspire.draconicnext.api.energy.EnergyLimits;
import net.solarspire.draconicnext.api.energy.EnergyState;
import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.solarspire.draconicnext.api.transport.TransportRules.MagnetProfile;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.transport.MagnetFilter;
import net.solarspire.draconicnext.common.transport.TransportContent;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/**
 * Item magnet (docs/next/transport.md section 6). While enabled it glides nearby items and experience towards the holder
 * every pulse, ignoring blocks, and hands them over within reach. Runs on stored energy unless the server disables that.
 * Use toggles it; sneak-use edits the filter with the off-hand item, or flips the filter mode with an empty off hand.
 */
public final class MagnetItem extends Item implements EnergyItem {
    public static final TagKey<Item> BLACKLIST = TagKey.create(Registries.ITEM, DraconicNext.id("magnet_blacklist"));
    private final boolean advanced;
    public MagnetItem(Properties properties, boolean advanced) { super(properties); this.advanced = advanced; }
    public MagnetProfile profile() { return DraconicNext.core().transportRules().magnet(advanced); }

    // region settings

    public static boolean enabled(ItemStack stack) { return stack.getOrDefault(DraconicNext.content().magnetEnabled.get(), false); }
    public static MagnetFilter filter(ItemStack stack) { return stack.getOrDefault(TransportContent.get().magnetFilter.get(), MagnetFilter.EMPTY); }
    @Override public boolean isFoil(ItemStack stack) { return enabled(stack); }
    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) {
            boolean enabled = !enabled(stack);
            stack.set(DraconicNext.content().magnetEnabled.get(), enabled);
            player.sendOverlayMessage(Component.translatable("chat.item_dislocator_" + (enabled ? "activate" : "deactivate") + ".msg"));
            return InteractionResult.SUCCESS;
        }
        ItemStack other = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        MagnetFilter filter = filter(stack);
        if (other.isEmpty()) {
            filter = filter.flipped();
            player.sendOverlayMessage(Component.translatable(filter.allow() ? "message.draconicnext.magnet_filter_allow" : "message.draconicnext.magnet_filter_deny"));
        } else {
            MagnetFilter changed = filter.toggle(other.getItem(), profile().filterSlots());
            if (changed == null) {
                player.sendOverlayMessage(Component.translatable("message.draconicnext.magnet_filter_full", profile().filterSlots()));
                return InteractionResult.FAIL;
            }
            boolean added = changed.items().contains(other.getItem());
            player.sendOverlayMessage(Component.translatable(added ? "message.draconicnext.magnet_filter_added" : "message.draconicnext.magnet_filter_removed",
                    other.getHoverName()));
            filter = changed;
        }
        stack.set(TransportContent.get().magnetFilter.get(), filter);
        return InteractionResult.SUCCESS;
    }

    // endregion
    // region energy

    private static boolean usesEnergy(Player player) {
        return DraconicNext.config().tweaks().transport().magnetsUseEnergy() && !player.getAbilities().instabuild;
    }
    private static long stored(ItemStack stack) { return stack.getOrDefault(DraconicNext.content().portableEnergy.get(), PortableEnergyData.EMPTY).energy(); }
    private void setStored(ItemStack stack, long energy) {
        var data = stack.getOrDefault(DraconicNext.content().portableEnergy.get(), PortableEnergyData.EMPTY);
        stack.set(DraconicNext.content().portableEnergy.get(), data.withEnergy(Math.max(0, Math.min(profile().capacity(), energy))));
    }
    @Override public EnergyStore detachedEnergy(ItemStack stack) {
        long capacity = profile().capacity();
        EnergyLimits limits = new EnergyLimits(capacity, capacity, 0);
        EnergyStore store = DraconicNext.core().createEnergyStore(limits);
        store.restore(new EnergyState(Math.min(stored(stack), capacity), limits));
        return store;
    }
    @Override public EnergyStore energy(ItemStack stack) {
        return new EnergyStore() {
            @Override public long amount() { return Math.min(stored(stack), profile().capacity()); }
            @Override public EnergyLimits limits() { return detachedEnergy(stack).limits(); }
            @Override public long insert(long amount, boolean simulate) { return transfer(amount, simulate, true); }
            @Override public long extract(long amount, boolean simulate) { return transfer(amount, simulate, false); }
            private long transfer(long amount, boolean simulate, boolean insert) {
                EnergyStore store = detachedEnergy(stack);
                long changed = insert ? store.insert(amount, simulate) : store.extract(amount, simulate);
                if (!simulate && changed > 0) setStored(stack, store.amount());
                return changed;
            }
            @Override public EnergyState snapshot() { return detachedEnergy(stack).snapshot(); }
            @Override public void restore(EnergyState state) {
                if (!state.limits().equals(limits())) throw new IllegalArgumentException("Item energy limits changed during transaction");
                setStored(stack, state.amount());
            }
            @Override public void configure(EnergyLimits limits) {
                if (!limits.equals(limits())) throw new IllegalArgumentException("Magnet limits are fixed by its tier");
            }
        };
    }
    @Override public boolean isBarVisible(ItemStack stack) {
        return DraconicNext.config().tweaks().transport().magnetsUseEnergy() && stored(stack) < profile().capacity();
    }
    @Override public int getBarWidth(ItemStack stack) { return (int) Math.round(13D * Math.min(stored(stack), profile().capacity()) / profile().capacity()); }
    @Override public int getBarColor(ItemStack stack) { return Mth.hsvToRgb(.75f - .25f * stored(stack) / (float) profile().capacity(), .8f, 1); }

    // endregion
    // region pulling

    @Override public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, EquipmentSlot slot) {
        if (entity instanceof Player player && enabled(stack) && entity.tickCount % profile().pulseInterval() == 0) pulse(stack, level, player);
    }
    /** One magnet pulse; returns how many items and orbs were moved. */
    public int pulse(ItemStack stack, ServerLevel level, Player player) {
        if (player.isShiftKeyDown() || player.isSpectator() || !player.isAlive()) return 0;
        MagnetProfile profile = profile();
        boolean paying = usesEnergy(player);
        long budget = paying ? stored(stack) : Long.MAX_VALUE, spent = 0;
        Vec3 holder = new Vec3(player.getX(), player.getY() + player.getBbHeight() * .4, player.getZ());
        double range = profile.range(), rangeSq = range * range;
        MagnetFilter filter = filter(stack);
        Block inhibitor = DraconicNext.content().blocks.get("item_dislocation_inhibitor").get();
        List<ItemEntity> items = new ArrayList<>();
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(range))) {
            if (item.isAlive() && item.distanceToSqr(holder) <= rangeSq && eligible(level, item, player, filter, inhibitor, profile)) items.add(item);
        }
        items.sort(Comparator.comparingDouble(item -> item.distanceToSqr(holder)));
        int moved = 0, delivered = 0;
        for (ItemEntity item : items.subList(0, Math.min(items.size(), profile.itemsPerPulse()))) {
            if (budget - spent < profile.energyPerItem()) break;
            spent += profile.energyPerItem();
            if (glide(item, holder, profile)) { item.setNoPickUpDelay(); delivered++; }
            moved++;
        }
        for (ExperienceOrb orb : level.getEntitiesOfClass(ExperienceOrb.class, player.getBoundingBox().inflate(range))) {
            if (!orb.isAlive() || orb.distanceToSqr(holder) > rangeSq || budget - spent < profile.energyPerOrb()) continue;
            spent += profile.energyPerOrb();
            glide(orb, holder, profile);
            moved++;
        }
        if (paying && spent > 0) setStored(stack, stored(stack) - spent);
        if (delivered > 0) level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, .15f, 1.6f);
        return moved;
    }
    private static boolean eligible(ServerLevel level, ItemEntity item, Player player, MagnetFilter filter, Block inhibitor, MagnetProfile profile) {
        ItemStack stack = item.getItem();
        if (stack.is(BLACKLIST) || !filter.accepts(stack)) return false;
        var custom = stack.get(DataComponents.CUSTOM_DATA);
        if (custom != null && custom.copyTag().contains("PreventRemoteMovement")) return false;
        if (item.hasPickUpDelay() && item.getOwner() == player) return false;
        Player rival = level.getNearestPlayer(item, profile.rivalRadius());
        if (rival != null && rival != player && !rival.isSpectator()) return false;
        int reach = Mth.ceil(profile.inhibitorRadius());
        BlockPos centre = item.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-reach, -reach, -reach), centre.offset(reach, reach, reach))) {
            if (level.isLoaded(pos) && level.getBlockState(pos).is(inhibitor)) return false;
        }
        return true;
    }
    /** Moves {@code entity} one glide step towards {@code holder}; returns true when it was handed over. */
    private static boolean glide(Entity entity, Vec3 holder, MagnetProfile profile) {
        Vec3 offset = holder.subtract(entity.position());
        double distance = offset.length();
        entity.setDeltaMovement(Vec3.ZERO);
        if (distance <= Math.max(profile.deliver(), profile.glide())) {
            entity.setPos(holder.x, holder.y - .4, holder.z);
            return true;
        }
        entity.setPos(entity.position().add(offset.scale(profile.glide() / distance)));
        return false;
    }

    // endregion

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        MagnetProfile profile = profile();
        tooltip.accept(Component.translatable(enabled(stack) ? "gui.draconicnext.active" : "gui.draconicnext.idle")
                .withStyle(enabled(stack) ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("message.draconicnext.magnet_hint", (int) profile.range()));
        if (DraconicNext.config().tweaks().transport().magnetsUseEnergy()) {
            tooltip.accept(Component.translatable("message.draconicnext.magnet_energy", String.format(java.util.Locale.ROOT, "%,d", stored(stack)),
                    String.format(java.util.Locale.ROOT, "%,d", profile.capacity())).withStyle(ChatFormatting.AQUA));
        }
        MagnetFilter filter = filter(stack);
        tooltip.accept(Component.translatable(filter.allow() ? "message.draconicnext.magnet_filter_allow" : "message.draconicnext.magnet_filter_deny")
                .append(" (" + filter.items().size() + "/" + profile.filterSlots() + ")").withStyle(ChatFormatting.GRAY));
        for (Item item : filter.items()) tooltip.accept(Component.literal(" - ").append(item.getName(item.getDefaultInstance())).withStyle(ChatFormatting.DARK_GRAY));
    }
}
