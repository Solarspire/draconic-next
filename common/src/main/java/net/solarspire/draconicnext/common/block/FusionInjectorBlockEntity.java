package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.api.energy.*;
import net.solarspire.draconicnext.api.fusion.FusionController;
import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Fusion injector (docs/next/fusion.md sections 4 and 9). Holds a stack (one item in single item mode) and a charge buffer sized
 * to its share of the claiming core's craft. Energy enters only while that core is charging, at most
 * {@code FusionRules.intakeRate(tier)} per game tick from all sources together; the budget is part of the rollback
 * state so aborted loader transactions refund it. While the core is fusing the injector is sealed. Sneak-use toggles
 * single item mode. The charge of the running craft reaches clients as a block event in
 * {@value #CHARGE_STEPS} steps, so the fusion animation can light each injector's orb as it fills.
 */
public final class FusionInjectorBlockEntity extends MachineInventory implements EnergyOwner, WorldlyContainer {
    /** Block event carrying the share charged so far, in {@link #CHARGE_STEPS} steps. */
    public static final int EVENT_CHARGE = 1, CHARGE_STEPS = 50;
    private final EnergyStore storage = DraconicNext.core().createEnergyStore(new EnergyLimits(0));
    private FusionCoreBlockEntity owner;
    private boolean singleItem = DraconicNext.config().tweaks().pack().injectorSingleItemDefault();
    /** Server: last charge step sent. Client: last charge fraction received (or loaded). */
    private int sentCharge = -1;
    private float chargeView;
    /** Game tick the intake budget belongs to, and the energy accepted during it. */
    private long budgetTick = Long.MIN_VALUE, budgetUsed;

    private final EnergyStore exposed = new EnergyStore() {
        public long amount() { return storage.amount(); }
        public EnergyLimits limits() { return new EnergyLimits(storage.limits().capacity(), charging() ? budgetLeft() : 0, 0); }
        public long insert(long amount, boolean simulate) {
            if (amount < 0) throw new IllegalArgumentException("Negative energy request");
            if (!charging()) return 0;
            long accepted = storage.insert(Math.min(amount, budgetLeft()), simulate);
            if (!simulate && accepted > 0) { budgetUsed += accepted; setChanged(); }
            return accepted;
        }
        public long extract(long amount, boolean simulate) {
            if (amount < 0) throw new IllegalArgumentException("Negative energy request");
            return 0;
        }
        public EnergyState snapshot() { return storage.snapshot(); }
        public void restore(EnergyState state) { storage.restore(state); }
        @Override public Runnable rollbackPoint() {
            EnergyState state = storage.snapshot();
            long tick = budgetTick, used = budgetUsed;
            return () -> { storage.restore(state); budgetTick = tick; budgetUsed = used; };
        }
        public void configure(EnergyLimits limits) { throw new UnsupportedOperationException("Injector limits belong to its fusion craft"); }
    };

    public FusionInjectorBlockEntity(BlockPos pos, BlockState state) {
        super(DraconicNext.content().fusionInjectorEntity.get(), pos, state, 1);
    }

    public int tier() { return ((FusionBlock) getBlockState().getBlock()).tier(); }
    public Direction facing() { return getBlockState().getValue(FusionBlock.FACING); }
    public EnergyStore energy() { return exposed; }
    public long charge() { return storage.amount(); }
    public boolean acceptsEnergy(Direction side) { return side == null || side != facing(); }
    /** Single item mode: holds one item instead of a stack. */
    public boolean singleItem() { return singleItem; }
    /** Charge as a fraction of the current craft share (0 without a share). */
    public float chargeFraction() {
        long capacity = storage.limits().capacity();
        return capacity <= 0 ? 0 : (float) Math.min(1, storage.amount() / (double) capacity);
    }
    /** Client: the charge fraction last synced by the server. */
    public float clientCharge() { return chargeView; }

    // ---- Ownership ----

    private boolean claimed() { return owner != null && !owner.isRemoved() && owner.active(); }
    private boolean charging() { return claimed() && owner.phase() == FusionController.Phase.CHARGING && !isEmpty(); }
    /** While the owning core fuses, the item may not leave. */
    public boolean sealed() {
        return claimed() && (owner.phase() == FusionController.Phase.FUSING || owner.phase() == FusionController.Phase.READY);
    }
    public boolean availableTo(FusionCoreBlockEntity core) { return owner == core || !claimed(); }
    public boolean ownedBy(FusionCoreBlockEntity core) { return owner == core; }
    /**
     * Claims this injector for {@code core} with a buffer of {@code share}. Charge above the share (left over from an
     * aborted craft) is vented. Called when a craft starts and again each tick, so a reloaded core re-binds.
     */
    boolean claim(FusionCoreBlockEntity core, long share) {
        if (!availableTo(core)) return false;
        owner = core;
        if (storage.limits().capacity() != share) {
            storage.configure(new EnergyLimits(share, Long.MAX_VALUE, Long.MAX_VALUE));
            setChanged();
        }
        return true;
    }
    void release(FusionCoreBlockEntity core) { if (owner == core) owner = null; }
    /** Sends the charge step to clients when it changed (server only). */
    void syncCharge() {
        if (level == null || level.isClientSide()) return;
        int step = (int) Math.floor(chargeFraction() * CHARGE_STEPS);
        if (step == sentCharge) return;
        sentCharge = step;
        level.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_CHARGE, step);
    }
    @Override public boolean triggerEvent(int id, int value) {
        if (id != EVENT_CHARGE) return super.triggerEvent(id, value);
        if (level != null && level.isClientSide()) chargeView = Math.clamp(value / (float) CHARGE_STEPS, 0F, 1F);
        return true;
    }
    /** The core this injector currently serves and that core's phase; IDLE when free. */
    public FusionController.Phase ownerPhase() { return claimed() ? owner.phase() : FusionController.Phase.IDLE; }

    /** Removes fusing drain from the buffer. */
    void drain(long amount) {
        if (amount <= 0) return;
        storage.extract(amount, false);
        setChanged();
    }
    private long budgetLeft() {
        long now = level == null ? 0 : level.getGameTime();
        if (now != budgetTick) { budgetTick = now; budgetUsed = 0; }
        long rate = DraconicNext.core().fusionRules().intakeRate(tier());
        return Math.max(0, rate - budgetUsed);
    }

    // ---- Items ----

    @Override public int getMaxStackSize() { return singleItem ? 1 : 64; }
    /** A full slot accepts nothing: hoppers merge up to the item's limit, not this container's. */
    @Override public boolean canPlaceItem(int slot, ItemStack stack) { return !sealed() && getItem(slot).getCount() < getMaxStackSize(); }
    /**
     * Never trims to single item mode: loader transfers write the held stack back through here when they snapshot, commit
     * or revert, so trimming would destroy the rest of a stack inserted before the mode changed. New inserts are limited
     * by {@link #getMaxStackSize()} and {@link #canPlaceItem}.
     */
    @Override public void setItem(int slot, ItemStack stack) {
        inventory.set(slot, stack);
        stack.limitSize(stack.getMaxStackSize());
        inventoryChanged();
    }
    @Override public boolean canTakeItem(Container target, int slot, ItemStack stack) { return !sealed(); }
    /** Pipes, hoppers and routers reach the one slot from every face, with the same seal as hand use. */
    private static final int[] SLOTS = {0};
    @Override public int[] getSlotsForFace(Direction side) { return SLOTS; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) { return canPlaceItem(slot, stack); }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) { return !sealed(); }

    /** Toggles single item mode (and resyncs clients); returns the new mode. */
    public boolean toggleSingleItem() {
        singleItem = !singleItem;
        inventoryChanged();
        return singleItem;
    }

    /** Sneak-use toggles single item mode; otherwise takes the stored stack or inserts the held one. */
    public InteractionResult use(ServerPlayer player, ItemStack held) {
        if (player.isShiftKeyDown()) {
            boolean single = toggleSingleItem();
            player.sendSystemMessage(Component.translatable(single ? "message.draconicnext.fusion_injector_single_on"
                    : "message.draconicnext.fusion_injector_single_off").withStyle(ChatFormatting.GOLD), true);
            return InteractionResult.SUCCESS;
        }
        if (sealed()) {
            player.sendSystemMessage(Component.translatable("message.draconicnext.fusion_injector_sealed").withStyle(ChatFormatting.RED), true);
            return InteractionResult.SUCCESS;
        }
        ItemStack stored = getItem(0);
        if (!held.isEmpty() && (stored.isEmpty() || ItemStack.isSameItemSameComponents(stored, held))) {
            int room = Math.min(getMaxStackSize(), held.getMaxStackSize()) - stored.getCount();
            if (room > 0) {
                ItemStack moved = held.split(Math.min(room, held.getCount()));
                if (stored.isEmpty()) setItem(0, moved);
                else { stored.grow(moved.getCount()); inventoryChanged(); }
                return InteractionResult.SUCCESS;
            }
        }
        if (!stored.isEmpty()) {
            ItemStack taken = removeItem(0, stored.getCount());
            if (held.isEmpty()) player.setItemInHand(InteractionHand.MAIN_HAND, taken);
            else if (!player.getInventory().add(taken)) player.drop(taken, false, net.minecraft.util.Prediction.SERVER_ONLY);
        }
        return InteractionResult.SUCCESS;
    }

    // ---- Persistence ----

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putLong("charge", storage.amount());
        output.putLong("buffer", storage.limits().capacity());
        output.putBoolean("single_item", singleItem);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        // Saves from before the redesign used "capacity"/"energy"; their charge carries over.
        long buffer = Math.max(0, input.getLongOr("buffer", input.getLongOr("capacity", 0)));
        long charge = Math.clamp(input.getLongOr("charge", input.getLongOr("energy", 0)), 0, buffer);
        storage.restore(new EnergyState(charge, new EnergyLimits(buffer, Long.MAX_VALUE, Long.MAX_VALUE)));
        // Saves from the item limit cycle (1/4/16/64, default 1) keep a limit of one as single item mode.
        singleItem = input.getBooleanOr("single_item", input.getIntOr("item_limit", 64) == 1);
        chargeView = buffer <= 0 ? 0 : (float) Math.min(1, charge / (double) buffer);
        sentCharge = -1;
        owner = null;
    }
}
