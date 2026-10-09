package net.solarspire.draconicnext.common.machines;

import net.solarspire.draconicnext.api.energy.EnergyLimits;
import net.solarspire.draconicnext.api.energy.EnergyState;
import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.solarspire.draconicnext.api.machines.MachineRules;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.EnergyOwner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Draconium chest (docs/next/machines.md section 5). Slots 0-259 are storage, 260-264 the five smelter lanes, 265 the
 * capacitor and 266 the core. Automation reaches the storage slots from every side.
 */
public final class DraconiumChestBlockEntity extends BlockEntity implements WorldlyContainer, EnergyOwner {
    public static final int CHEST_SLOTS = 260, FIRST_FURNACE = 260, LAST_FURNACE = 264, CAPACITOR = 265, CORE = 266, SIZE = 267, GRID = 9;
    public static final int DEFAULT_COLOUR = 0x640096;
    private static final int[] SIDE_SLOTS = IntStream.range(0, CHEST_SLOTS).toArray();

    /** Auto feed: OFF, FILL (top up lanes), LOCK (FILL, but a lane never smelts its last item), ALL (also load empty lanes). */
    public enum AutoSmeltMode {
        OFF(false), FILL(false), LOCK(true), ALL(false);
        public final boolean keepOne;
        AutoSmeltMode(boolean keepOne) { this.keepOne = keepOne; }
    }

    private final NonNullList<ItemStack> inventory = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    final NonNullList<ItemStack> crafting = NonNullList.withSize(GRID, ItemStack.EMPTY);
    private final EnergyStore energy = DraconicNext.core().createEnergyStore(
            new EnergyLimits(MachinesContent.rules().chestCapacity(), MachinesContent.rules().chestReceive(), MachinesContent.rules().chestCapacity()));
    private final EnergyStore input = new ReceiveOnlyEnergy(energy);
    private AutoSmeltMode mode = AutoSmeltMode.OFF;
    private int colour = DEFAULT_COLOUR;
    /** Smelter state: progress in cycle ticks, heat 0..1000, lanes holding work, and a completed cycle that could not finish. */
    private double progress;
    private int heat, feedTimer, coreTier;
    private final boolean[] laneReady = new boolean[LAST_FURNACE - FIRST_FURNACE + 1];
    private boolean stalled, furnaceDirty = true;
    private int viewers;

    public DraconiumChestBlockEntity(BlockPos pos, BlockState state) { super(MachinesContent.get().chestEntity.get(), pos, state); }

    @Override public EnergyStore energy() { return energy; }
    public EnergyStore inputEnergy() { return input; }
    public AutoSmeltMode mode() { return mode; }
    public int colour() { return colour; }
    private static final int EVENT_OPEN = 1;
    /** Client lid animation, driven by the viewer count block event. */
    private int clientViewers;
    public float lidAngle, prevLidAngle;
    public float lidAngle(float partialTick) { return prevLidAngle + (lidAngle - prevLidAngle) * partialTick; }
    public static void clientTick(Level level, BlockPos pos, BlockState state, DraconiumChestBlockEntity chest) {
        chest.prevLidAngle = chest.lidAngle;
        if (chest.clientViewers > 0) chest.lidAngle = Math.min(1, chest.lidAngle + .1F);
        else chest.lidAngle = Math.max(0, chest.lidAngle - .1F);
    }
    @Override public boolean triggerEvent(int id, int value) {
        if (id != EVENT_OPEN) return super.triggerEvent(id, value);
        clientViewers = value;
        return true;
    }
    public MachineRules.SmelterProfile profile() { return MachinesContent.rules().smelterProfile(coreTier); }
    /** Share of the current cycle completed, 0..1. */
    public double smeltProgress() { return Math.min(1, progress / profile().cycleTicks()); }
    /** Smelter heat, 0..1000. */
    public int heat() { return heat; }

    public static void serverTick(Level level, BlockPos pos, BlockState state, DraconiumChestBlockEntity chest) {
        if (!(level instanceof ServerLevel)) return;
        long before = chest.energy.amount();
        double progressBefore = chest.progress;
        int heatBefore = chest.heat;
        if (chest.energy.amount() < chest.energy.limits().capacity()) {
            DraconicNext.platform().pullItemEnergy(chest, CAPACITOR, chest.input, MachinesContent.rules().chestReceive());
        }
        if (chest.furnaceDirty || --chest.feedTimer <= 0) {
            chest.furnaceDirty = false;
            chest.feedTimer = MachinesContent.rules().smelterFeedInterval();
            if (chest.mode != AutoSmeltMode.OFF && chest.feed()) chest.markDirtyOnly();
            chest.refreshLanes();
        }
        chest.runSmelter();
        if (before != chest.energy.amount() || progressBefore != chest.progress || heatBefore != chest.heat) chest.markDirtyOnly();
    }

    // ---- Smelter ----

    private void runSmelter() {
        var rules = MachinesContent.rules();
        var profile = profile();
        boolean hasWork = !stalled && anyLaneReady();
        boolean working = hasWork && energy.amount() >= profile.upkeepPerTick();
        if (working) {
            energy.extract(profile.upkeepPerTick(), false);
            progress = Math.min(profile.cycleTicks(), progress + rules.smelterSpeed(heat));
            if (progress >= profile.cycleTicks()) {
                if (completeCycle(profile) > 0) {
                    progress -= profile.cycleTicks();
                    refreshLanes();
                    markDirtyOnly();
                } else stalled = true;
            }
        } else if (!hasWork && !stalled) progress = 0;
        heat = rules.smelterHeat(heat, working, profile.heatGain());
    }
    private boolean anyLaneReady() {
        for (boolean ready : laneReady) if (ready) return true;
        return false;
    }
    /** Smelts one item from every ready lane that can be paid for and whose result fits; returns the count smelted. */
    private int completeCycle(MachineRules.SmelterProfile profile) {
        int smelted = 0;
        for (int slot = FIRST_FURNACE; slot <= LAST_FURNACE; slot++) {
            if (!laneReady[slot - FIRST_FURNACE] || energy.amount() < profile.energyPerItem()) continue;
            ItemStack stack = inventory.get(slot);
            ItemStack result = smeltOutput(stack);
            if (result.isEmpty() || !insertOutput(result, true)) continue;
            insertOutput(result, false);
            energy.extract(profile.energyPerItem(), false);
            stack.shrink(1);
            if (stack.isEmpty()) inventory.set(slot, ItemStack.EMPTY);
            smelted++;
        }
        return smelted;
    }
    private void refreshLanes() {
        coreTier = Math.max(0, MachinesContent.get().coreTier(inventory.get(CORE)));
        stalled = false;
        for (int slot = FIRST_FURNACE; slot <= LAST_FURNACE; slot++) {
            ItemStack stack = inventory.get(slot);
            laneReady[slot - FIRST_FURNACE] = !stack.isEmpty() && (!mode.keepOne || stack.getCount() > 1) && !smeltResult(stack).isEmpty();
        }
        progress = Math.min(progress, profile().cycleTicks());
    }

    /** Vanilla smelting result of one item. */
    public ItemStack smeltResult(ItemStack stack) {
        if (stack.isEmpty() || !(level instanceof ServerLevel server)) return ItemStack.EMPTY;
        var recipeInput = new SingleRecipeInput(stack);
        var recipe = server.recipeAccess().getRecipeFor(RecipeType.SMELTING, recipeInput, server);
        return recipe.isEmpty() ? ItemStack.EMPTY : recipe.get().value().assemble(recipeInput);
    }
    /** Smelting result with the core's bonus ore yield for eligible ores. */
    private ItemStack smeltOutput(ItemStack stack) {
        ItemStack result = smeltResult(stack);
        if (result.isEmpty() || coreTier == 0 || !stack.is(MachinesContent.ORE_DOUBLING) || MachinesContent.config().doublingBlocked(stack)) return result;
        int count = MachinesContent.rules().oreYield(coreTier, result.getCount(), bound -> level.getRandom().nextInt(bound));
        result.setCount(Math.clamp(count, 1, result.getMaxStackSize()));
        return result;
    }

    /** Merges into matching stacks first, then empty storage slots. */
    private boolean insertOutput(ItemStack result, boolean simulate) {
        int remaining = result.getCount();
        int limit = Math.min(getMaxStackSize(result), result.getMaxStackSize());
        for (int slot = 0; slot < CHEST_SLOTS && remaining > 0; slot++) {
            ItemStack existing = inventory.get(slot);
            if (existing.isEmpty() || !ItemStack.isSameItemSameComponents(existing, result) || existing.getCount() >= limit) continue;
            int moved = Math.min(remaining, limit - existing.getCount());
            if (!simulate) existing.grow(moved);
            remaining -= moved;
        }
        for (int slot = 0; slot < CHEST_SLOTS && remaining > 0; slot++) {
            if (!inventory.get(slot).isEmpty()) continue;
            int moved = Math.min(remaining, limit);
            if (!simulate) inventory.set(slot, result.copyWithCount(moved));
            remaining -= moved;
        }
        return remaining == 0;
    }

    /** One auto feed pass; true when anything moved. */
    private boolean feed() {
        boolean moved = false;
        Map<net.minecraft.world.item.Item, Boolean> smeltable = new HashMap<>();
        for (int lane = FIRST_FURNACE; lane <= LAST_FURNACE; lane++) {
            ItemStack target = inventory.get(lane);
            if (target.isEmpty()) {
                if (mode != AutoSmeltMode.ALL) continue;
                int best = -1;
                for (int slot = 0; slot < CHEST_SLOTS; slot++) {
                    ItemStack stack = inventory.get(slot);
                    if (stack.isEmpty() || best >= 0 && stack.getCount() <= inventory.get(best).getCount()) continue;
                    if (smeltable.computeIfAbsent(stack.getItem(), item -> !smeltResult(stack).isEmpty())) best = slot;
                }
                if (best >= 0) {
                    inventory.set(lane, inventory.get(best));
                    inventory.set(best, ItemStack.EMPTY);
                    moved = true;
                }
                continue;
            }
            int room = Math.min(getMaxStackSize(target), target.getMaxStackSize()) - target.getCount();
            for (int slot = CHEST_SLOTS - 1; slot >= 0 && room > 0; slot--) {
                ItemStack stack = inventory.get(slot);
                if (stack.isEmpty() || !ItemStack.isSameItemSameComponents(stack, target)) continue;
                int count = Math.min(room, stack.getCount());
                target.grow(count);
                stack.shrink(count);
                if (stack.isEmpty()) inventory.set(slot, ItemStack.EMPTY);
                room -= count;
                moved = true;
            }
        }
        return moved;
    }

    // ---- Interaction ----

    public void setMode(AutoSmeltMode mode) {
        this.mode = mode;
        furnaceDirty = true;
        markDirtyOnly();
    }
    public void setColour(int colour) {
        this.colour = colour & 0xFFFFFF;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** Containers and container-like items cannot be stored; plus the tag and configurable blacklists. */
    public static boolean storable(ItemStack stack) {
        if (stack.isEmpty()) return true;
        if (stack.is(MachinesContent.CHEST_BLACKLIST) || MachinesContent.config().chestBlocked(stack)) return false;
        if (!stack.getItem().canFitInsideContainerItems() || stack.has(DataComponents.BUNDLE_CONTENTS) || stack.has(MachinesContent.get().chestContents.get())) return false;
        String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().toLowerCase(Locale.ROOT);
        return !(path.contains("pouch") || path.contains("bag") || path.contains("strongbox") || path.contains("shulker_box"));
    }

    // ---- Container ----

    @Override public int getContainerSize() { return SIZE; }
    @Override public boolean isEmpty() { return inventory.stream().allMatch(ItemStack::isEmpty) && crafting.stream().allMatch(ItemStack::isEmpty); }
    @Override public ItemStack getItem(int slot) { return inventory.get(slot); }
    @Override public ItemStack removeItem(int slot, int count) {
        ItemStack removed = ContainerHelper.removeItem(inventory, slot, count);
        if (!removed.isEmpty()) slotChanged(slot);
        return removed;
    }
    @Override public ItemStack removeItemNoUpdate(int slot) { return ContainerHelper.takeItem(inventory, slot); }
    @Override public void setItem(int slot, ItemStack stack) {
        inventory.set(slot, stack);
        stack.limitSize(getMaxStackSize(stack));
        slotChanged(slot);
    }
    /** Charging the capacitor every tick must not re-run furnace validation. */
    private void slotChanged(int slot) {
        if (slot != CAPACITOR) furnaceDirty = true;
        markDirtyOnly();
    }
    @Override public int getMaxStackSize(ItemStack stack) { return Math.min(getMaxStackSize(), stack.getMaxStackSize()); }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        if (!storable(stack)) return false;
        if (slot >= FIRST_FURNACE && slot <= LAST_FURNACE) return !(level instanceof ServerLevel) || !smeltResult(stack).isEmpty();
        if (slot == CAPACITOR) return DraconicNext.platform().canExtractItemEnergy(stack);
        if (slot == CORE) return MachinesContent.get().coreTier(stack) > 0;
        return true;
    }
    @Override public boolean stillValid(Player player) { return Container.stillValidBlockEntity(this, player); }
    @Override public void clearContent() { inventory.clear(); setChanged(); }
    @Override public void setChanged() {
        furnaceDirty = true;
        super.setChanged();
    }
    private void markDirtyOnly() { super.setChanged(); }
    @Override public int[] getSlotsForFace(Direction side) { return SIDE_SLOTS; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) { return slot < CHEST_SLOTS && canPlaceItem(slot, stack); }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) { return slot < CHEST_SLOTS; }
    @Override public void startOpen(ContainerUser user) {
        if (level == null || user.getLivingEntity().isSpectator()) return;
        if (viewers++ == 0) level.playSound(null, worldPosition, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, .5F, level.getRandom().nextFloat() * .1F + .9F);
        level.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_OPEN, viewers);
    }
    @Override public void stopOpen(ContainerUser user) {
        if (level == null || user.getLivingEntity().isSpectator()) return;
        viewers = Math.max(0, viewers - 1);
        if (viewers == 0) level.playSound(null, worldPosition, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, .5F, level.getRandom().nextFloat() * .1F + .9F);
        level.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_OPEN, viewers);
    }

    // ---- Persistence ----

    /** Contents travel with the item (loot copies the components), so removal drops nothing extra. */
    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {}
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("chest_items", ChestContents.CODEC, new ChestContents(inventory));
        output.store("crafting_items", ChestContents.CODEC, new ChestContents(crafting));
        output.putLong("energy", energy.amount());
        output.putString("auto_smelt_mode", mode.name());
        output.putInt("colour", colour);
        output.putDouble("smelt_progress", progress);
        output.putInt("smelter_heat", heat);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        input.read("chest_items", ChestContents.CODEC).orElse(ChestContents.EMPTY).copyInto(inventory);
        input.read("crafting_items", ChestContents.CODEC).orElse(ChestContents.EMPTY).copyInto(crafting);
        long stored = Math.clamp(input.getLongOr("energy", 0), 0, energy.limits().capacity());
        energy.restore(new EnergyState(stored, energy.limits()));
        try { mode = AutoSmeltMode.valueOf(input.getStringOr("auto_smelt_mode", "OFF")); }
        catch (IllegalArgumentException unknown) { mode = AutoSmeltMode.OFF; }
        colour = input.getIntOr("colour", DEFAULT_COLOUR) & 0xFFFFFF;
        progress = Math.max(0, input.getDoubleOr("smelt_progress", 0));
        if (!Double.isFinite(progress)) progress = 0;
        heat = Math.clamp(input.getIntOr("smelter_heat", 0), 0, MachineRules.MAX_SMELTER_HEAT);
        furnaceDirty = true;
        if (level != null && level.isClientSide()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 8);
    }
    /** Clients only need the colour for tinting. */
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        tag.putInt("colour", colour);
        return tag;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        var all = new ArrayList<ItemStack>(SIZE + GRID);
        all.addAll(inventory); all.addAll(crafting);
        var contents = ChestContents.of(all);
        if (!contents.isEmpty()) builder.set(MachinesContent.get().chestContents.get(), contents);
        if (colour != DEFAULT_COLOUR) builder.set(MachinesContent.get().chestColour.get(), colour);
        if (mode != AutoSmeltMode.OFF) builder.set(MachinesContent.get().chestSmeltMode.get(), mode.name());
    }
    @Override protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        var contents = components.get(MachinesContent.get().chestContents.get());
        if (contents != null) {
            var all = NonNullList.withSize(SIZE + GRID, ItemStack.EMPTY);
            contents.copyInto(all);
            for (int slot = 0; slot < SIZE; slot++) inventory.set(slot, all.get(slot));
            for (int slot = 0; slot < GRID; slot++) crafting.set(slot, all.get(SIZE + slot));
        }
        colour = components.getOrDefault(MachinesContent.get().chestColour.get(), DEFAULT_COLOUR);
        try { mode = AutoSmeltMode.valueOf(components.getOrDefault(MachinesContent.get().chestSmeltMode.get(), mode.name())); }
        catch (IllegalArgumentException unknown) { mode = AutoSmeltMode.OFF; }
        furnaceDirty = true;
    }
}
