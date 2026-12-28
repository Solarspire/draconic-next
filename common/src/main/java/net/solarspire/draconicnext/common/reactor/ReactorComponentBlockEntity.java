package net.solarspire.draconicnext.common.reactor;

import net.minecraft.core.HolderGetter;
import net.solarspire.draconicnext.api.energy.*;
import net.solarspire.draconicnext.api.reactor.ReactorPhase;
import net.solarspire.draconicnext.api.reactor.ReactorSignal;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.EnergyOwner;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions.Plasma;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Stabilizers push the reservoir outwards; injectors feed the containment field. Both drive comparators. Stabilizers are
 * also the reactor's item port (docs/next/reactor.md section 2): slot 0 takes awakened draconium for the core, slots 1-3
 * are the core's chaos as large, medium and small fragments, for hoppers and pipes on any face.
 */
public final class ReactorComponentBlockEntity extends BlockEntity implements EnergyOwner, WorldlyContainer {
    private BlockPos coreOffset;
    private ReactorSignal signal = ReactorSignal.HEAT;
    private int power;
    /** Awakened draconium waiting for room in the core. */
    private ItemStack fuelInput = ItemStack.EMPTY;
    /**
     * The chaos slots: the stacks currently handed out by {@link #getItem} and the counts last published in them.
     * {@link #removeItem} shrinks the current stack in place like any container, and an in-place edit of it (a hopper
     * putting back what it could not move) is applied to the core on the next access. A changed count is always published
     * as a new stack and a stack once replaced is never touched again: loader transfer wrappers keep the stack they read
     * as their rollback snapshot.
     */
    private final ItemStack[] chaosView = new ItemStack[3];
    private final int[] shown = new int[3];
    private static final int[] SLOTS = {0, 1, 2, 3}, NO_SLOTS = {};
    public ReactorComponentBlockEntity(BlockPos pos, BlockState state) { super(DraconicNext.content().reactor.componentEntity.get(), pos, state); }
    public Direction facing() { return getBlockState().getValue(ReactorComponentBlock.FACING); }
    public boolean injector() { return ((ReactorComponentBlock) getBlockState().getBlock()).injector(); }
    public boolean bound() { return coreOffset != null; }
    public BlockPos corePos() { return coreOffset == null ? null : worldPosition.offset(coreOffset); }
    public int power() { return power; }
    public ReactorSignal signal() { return signal; }
    public void setSignal(ReactorSignal signal) { this.signal = signal; sync(); }
    void bind(BlockPos core) { coreOffset = core.subtract(worldPosition); sync(); }
    void unbind() { coreOffset = null; sync(); }
    /** The bound core if its chunk is loaded; unbinds when the core is gone from a loaded chunk. */
    public ReactorCoreBlockEntity core() {
        if (level == null || coreOffset == null) return null;
        BlockPos pos = corePos();
        if (!level.hasChunkAt(pos)) return null;
        if (level.getBlockEntity(pos) instanceof ReactorCoreBlockEntity core) return core;
        if (!level.isClientSide()) unbind();
        return null;
    }
    /** Finds the core this component faces and lets it form or revalidate the structure. */
    public void pokeCore() {
        if (level == null || level.isClientSide()) return;
        var bound = core();
        if (bound != null) { bound.poke(this, facing().getOpposite()); return; }
        var ahead = coreAhead(2);
        if (ahead != null) ahead.poke(this, facing().getOpposite());
    }
    /** The unobstructed core this part faces, at least {@code nearest} blocks away. */
    private ReactorCoreBlockEntity coreAhead(int nearest) {
        for (int distance = 1; distance < ReactorCoreBlockEntity.COMPONENT_MAX_DISTANCE; distance++) {
            BlockPos search = worldPosition.relative(facing(), distance);
            if (!level.hasChunkAt(search) || level.getBlockState(search).isAir()) continue;
            return distance >= nearest && level.getBlockEntity(search) instanceof ReactorCoreBlockEntity core ? core : null;
        }
        return null;
    }
    void open(ServerPlayer player) {
        pokeCore();
        var core = core();
        if (core != null) ReactorMenu.open(player, core, this);
        else if (coreAhead(4) != null) player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.draconicnext.reactor.incomplete").withStyle(net.minecraft.ChatFormatting.RED));
        else player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.draconicnext.reactor.no_core",
                ReactorCoreBlockEntity.COMPONENT_MAX_DISTANCE - 1).withStyle(net.minecraft.ChatFormatting.RED));
    }
    // region Client animation (client only)
    /** Stabilizer spin in degrees per tick at a full containment field. */
    public static final float MAX_SPIN_SPEED = 11F;
    public float animRotation, animRotationSpeed;
    public static void clientTick(Level level, BlockPos pos, BlockState state, ReactorComponentBlockEntity component) {
        var core = component.core();
        boolean failing = core != null && core.controller().snapshot().phase() == ReactorPhase.BEYOND_HOPE;
        component.animRotationSpeed = core == null ? 0 : core.shieldAnimationState * MAX_SPIN_SPEED;
        component.animRotation += component.animRotationSpeed;
        var random = level.getRandom();
        if (failing && random.nextInt(10) == 0) {
            // Fried stabilizers shudder, smoke from their faces and now and then spit a spark.
            component.animRotation += (float) ((random.nextDouble() - 0.5) * 24);
            double x = pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 1.2, y = pos.getY() + 0.5 + (random.nextDouble() - 0.5) * 1.2,
                    z = pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 1.2;
            level.addParticle(CustomParticleOptions.plasma(Plasma.SMOKE, 1, 0.35F, 0.7F), x, y, z,
                    (random.nextDouble() - 0.5) * 0.02, 0.025 + random.nextDouble() * 0.02, (random.nextDouble() - 0.5) * 0.02);
            if (random.nextInt(3) == 0) {
                level.addParticle(CustomParticleOptions.plasma(Plasma.SPARK, 1, 0, 1), x, y, z,
                        (random.nextDouble() - 0.5) * 0.25, 0.1 + random.nextDouble() * 0.12, (random.nextDouble() - 0.5) * 0.25);
            }
        }
    }
    // endregion
    public static void tick(Level level, BlockPos pos, BlockState state, ReactorComponentBlockEntity component) {
        var core = component.core();
        if (core == null) return;
        int signal = core.controller().signal(component.signal);
        if (signal != component.power) {
            component.power = signal; component.setChanged();
            level.updateNeighborsAt(pos, state.getBlock());
            level.updateNeighbourForOutputSignal(pos, state.getBlock());
        }
        if (!component.injector()) component.feedCore(core);
        if (!component.injector() && core.controller().snapshot().phase() != ReactorPhase.BEYOND_HOPE) {
            var source = component.energy();
            long available = source.amount();
            if (available > 0) {
                Direction back = component.facing().getOpposite();
                DraconicNext.platform().pushEnergy(level, pos.relative(back), component.facing(), source, available);
            }
        }
    }
    /** Views over the reactor; rollback points capture the whole reactor state for native transactions. */
    @Override public EnergyStore energy() {
        var core = core();
        return core == null ? DraconicNext.core().createEnergyStore(new EnergyLimits(0)) : injector() ? core.fieldStore() : core.reservoirStore();
    }
    /** Injectors take power on every face except the one aimed at the core. */
    @Override public boolean acceptsEnergy(Direction side) { return injector() && side != facing(); }
    /**
     * Drops only the waiting fuel: the chaos slots are a view of the core, so the default (drop every slot) would
     * duplicate them.
     */
    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level != null && !level.isClientSide()) {
            // A hopper's pending put-back reaches the core before the port goes.
            reconcile();
            var core = core();
            if (core != null) core.componentBroken(this, facing().getOpposite());
            if (!fuelInput.isEmpty()) Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), fuelInput);
            fuelInput = ItemStack.EMPTY;
        }
    }

    // region Item port (stabilizers)
    /** Moves waiting fuel into the core as far as it fits, whole items at a time, in any phase but a failed containment. */
    private void feedCore(ReactorCoreBlockEntity core) {
        if (level.getGameTime() % 20 == 0) reconcile();
        if (fuelInput.isEmpty()) return;
        int value = ReactorMenu.fuelValue(fuelInput.getItem(), false);
        var state = core.controller().snapshot();
        int fit = value <= 0 ? 0 : (int) Math.floor((net.solarspire.draconicnext.api.reactor.ReactorController.FUEL_CAPACITY - state.fuel() - state.chaos()) / value + 1e-9);
        int move = Math.min(fit, fuelInput.getCount());
        if (move > 0 && core.exchange(move * (double) value, 0)) { fuelInput.shrink(move); setChanged(); }
    }
    private ItemStack view(int unit) {
        if (chaosView[unit] == null) chaosView[unit] = new ItemStack(ReactorMenu.chaosItem(unit), 0);
        return chaosView[unit];
    }
    /** Pending put-backs reach the core before the port unloads. */
    @Override public void setRemoved() {
        if (level != null && !level.isClientSide()) reconcile();
        super.setRemoved();
    }
    /**
     * The bound core for item transfers: server side, stabilizers only, and never once containment has failed (the core
     * then refuses every exchange, so its chaos must not be offered).
     */
    private ReactorCoreBlockEntity portCore() {
        if (level == null || level.isClientSide() || injector()) return null;
        var core = core();
        return core == null || core.controller().snapshot().phase() == ReactorPhase.BEYOND_HOPE ? null : core;
    }
    /** Applies in-place edits of the chaos stacks to the core, then republishes them from its chaos. */
    private void reconcile() {
        var core = portCore();
        double returned = 0;
        for (int unit = 0; unit < 3; unit++) returned += (view(unit).getCount() - shown[unit]) * (double) ReactorMenu.UNITS[unit];
        if (returned != 0 && core != null) core.exchange(0, -returned);
        int chaos = core == null ? 0 : (int) Math.floor(core.controller().snapshot().chaos() + 1e-9);
        int[] counts = {chaos / 1296, chaos % 1296 / 144, chaos % 1296 % 144 / 16};
        for (int unit = 0; unit < 3; unit++) {
            if (view(unit).getCount() != counts[unit]) chaosView[unit] = new ItemStack(ReactorMenu.chaosItem(unit), counts[unit]);
            shown[unit] = counts[unit];
        }
    }
    /** Takes up to {@code count} fragments of a chaos slot out of the core. */
    private ItemStack takeChaos(int unit, int count) {
        reconcile();
        var core = portCore();
        int take = Math.min(count, shown[unit]);
        if (core == null || take <= 0 || !core.exchange(0, take * (double) ReactorMenu.UNITS[unit])) return ItemStack.EMPTY;
        // Like any container, the current stack shrinks in place.
        view(unit).shrink(take);
        shown[unit] -= take;
        return new ItemStack(ReactorMenu.chaosItem(unit), take);
    }
    @Override public int getContainerSize() { return 4; }
    @Override public boolean isEmpty() { reconcile(); return fuelInput.isEmpty() && shown[0] + shown[1] + shown[2] == 0; }
    @Override public ItemStack getItem(int slot) {
        if (slot == 0) return fuelInput;
        if (slot < 1 || slot > 3) return ItemStack.EMPTY;
        reconcile();
        return view(slot - 1);
    }
    @Override public ItemStack removeItem(int slot, int count) {
        if (slot == 0) { ItemStack taken = fuelInput.split(count); setChanged(); return taken; }
        return slot <= 3 ? takeChaos(slot - 1, count) : ItemStack.EMPTY;
    }
    @Override public ItemStack removeItemNoUpdate(int slot) {
        if (slot == 0) { ItemStack taken = fuelInput; fuelInput = ItemStack.EMPTY; return taken; }
        return slot <= 3 ? takeChaos(slot - 1, Integer.MAX_VALUE) : ItemStack.EMPTY;
    }
    /**
     * Fuel slot: stores the stack. Chaos slots: the new count is what the core keeps (fewer takes chaos out, more puts it
     * back), and the slot then holds the given stack itself, like any container: loader wrappers snapshot by swapping in a
     * copy and keep the original as their rollback point.
     */
    @Override public void setItem(int slot, ItemStack stack) {
        if (slot == 0) { fuelInput = stack; setChanged(); return; }
        if (slot < 1 || slot > 3) return;
        int unit = slot - 1;
        var fragment = ReactorMenu.chaosItem(unit);
        reconcile();
        var core = portCore();
        int want = stack.is(fragment) ? stack.getCount() : 0;
        if (want != shown[unit] && (core == null || !core.exchange(0, (shown[unit] - want) * (double) ReactorMenu.UNITS[unit]))) return;
        shown[unit] = want;
        chaosView[unit] = stack.is(fragment) ? stack : new ItemStack(fragment, 0);
    }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot == 0 && !injector() && ReactorMenu.fuelValue(stack.getItem(), false) > 0;
    }
    @Override public boolean stillValid(Player player) { return Container.stillValidBlockEntity(this, player); }
    @Override public void clearContent() { fuelInput = ItemStack.EMPTY; setChanged(); }
    @Override public int[] getSlotsForFace(Direction side) { return injector() ? NO_SLOTS : SLOTS; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) { return canPlaceItem(slot, stack); }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) { return slot >= 1 && slot <= 3 && !injector(); }
    // endregion
    private void sync() { setChanged(); if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2); }
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (coreOffset != null) output.putIntArray("core_offset", new int[]{coreOffset.getX(), coreOffset.getY(), coreOffset.getZ()});
        output.putString("signal", signal.name());
        output.putInt("power", power);
        if (!fuelInput.isEmpty()) output.store("fuel_input", ItemStack.CODEC, fuelInput);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        int[] offset = input.getIntArray("core_offset").orElse(null);
        coreOffset = offset != null && offset.length == 3 ? new BlockPos(offset[0], offset[1], offset[2]) : null;
        signal = ReactorSignal.parse(input.getStringOr("signal", "HEAT"));
        power = Math.clamp(input.getIntOr("power", 0), 0, 15);
        fuelInput = input.read("fuel_input", ItemStack.CODEC).orElse(ItemStack.EMPTY);
    }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) { return saveWithoutMetadata(registries); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
