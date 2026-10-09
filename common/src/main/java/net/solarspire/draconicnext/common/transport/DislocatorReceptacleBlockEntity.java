package net.solarspire.draconicnext.common.transport;

import net.solarspire.draconicnext.api.crystal.GridPosition;
import net.solarspire.draconicnext.api.transport.TransportRules;
import net.solarspire.draconicnext.api.transport.TransportRules.Use;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.MachineInventory;
import net.solarspire.draconicnext.common.item.DislocatorItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dislocator receptacle (docs/next/transport.md section 2). The portal is lit exactly while the receptacle holds a
 * dislocator that can pay a trip, a valid frame exists and no redstone power arrives. Travellers queue, pay per trip
 * through their dislocator's {@link Use#PORTAL} cost, and get a re-entry cooldown; arrivals from the paired portal get grace.
 */
public final class DislocatorReceptacleBlockEntity extends MachineInventory {
    private static final int MAX_PORTAL_BLOCKS = 512;
    private boolean lit, powered;
    private Direction.Axis axis = Direction.Axis.X;
    /** Arrival cell relative to this block, for bound pairs. */
    private BlockPos arrival;
    private String registeredLink;
    private final Set<Entity> queue = new LinkedHashSet<>();
    private final Map<UUID, Integer> cooldowns = new HashMap<>(), arrivals = new HashMap<>();

    public DislocatorReceptacleBlockEntity(BlockPos pos, BlockState state) { super(TransportContent.get().receptacleEntity.get(), pos, state, 1); }
    private static TransportRules rules() { return DraconicNext.core().transportRules(); }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) { return stack.getItem() instanceof DislocatorItem; }
    @Override public int getMaxStackSize() { return 1; }
    public boolean active() { return lit; }
    public Direction.Axis axis() { return axis; }

    @Override public void inventoryChanged() {
        super.inventoryChanged();
        if (!(level instanceof ServerLevel server)) return;
        String id = BoundDislocatorItem.pairId(getItem(0));
        if (registeredLink != null && !registeredLink.equals(id)) BoundLinkData.get(server.getServer()).remove(registeredLink);
        registeredLink = null;
        checkIn();
        if (lit) extinguish(); // re-light with the new dislocator's destination and arrival cell
        refresh();
    }
    private void checkIn() {
        if (!(level instanceof ServerLevel server)) return;
        String id = BoundDislocatorItem.pairId(getItem(0));
        if (id != null) {
            BoundDislocatorItem.storedAt(server, worldPosition, getItem(0));
            registeredLink = id;
            setChanged();
        }
    }
    private boolean armed() {
        ItemStack stack = getItem(0);
        return level instanceof ServerLevel server && stack.getItem() instanceof DislocatorItem dislocator && dislocator.portalReady(stack, server, worldPosition);
    }
    /** Brings the portal to the state the rules ask for. */
    private void refresh() {
        boolean wanted = !powered && armed();
        if (wanted && !lit) ignite();
        else if (!wanted && lit) extinguish();
    }
    public void redstone(boolean powered) {
        if (this.powered == powered) return;
        this.powered = powered;
        setChanged();
        refresh();
    }

    public static void tick(Level level, BlockPos pos, BlockState state, DislocatorReceptacleBlockEntity receptacle) { receptacle.serverTick(); }
    private void serverTick() {
        var timing = rules().portalTiming();
        int sent = 0;
        var iterator = queue.iterator();
        while (iterator.hasNext() && sent < timing.travellersPerTick()) {
            Entity entity = iterator.next();
            iterator.remove();
            if (entity.isRemoved()) continue;
            if (!lit || !armed()) { queue.clear(); refresh(); break; }
            send(entity);
            sent++;
        }
        cooldowns.replaceAll((id, time) -> time - 1);
        cooldowns.values().removeIf(time -> time <= 0);
        arrivals.replaceAll((id, time) -> time - 1);
        arrivals.values().removeIf(time -> time <= 0);
        long time = level.getGameTime() + Math.floorMod(worldPosition.hashCode(), timing.ignitionRetry());
        if (time % timing.ignitionRetry() == 0) {
            powered = level.hasNeighborSignal(worldPosition);
            refresh();
        }
        if (registeredLink != null && time % timing.linkRefresh() == 0) checkIn();
    }
    private void send(Entity entity) {
        ItemStack stack = getItem(0);
        if (!(stack.getItem() instanceof DislocatorItem dislocator)) return;
        Entity root = entity.getRootVehicle();
        int cooldown = rules().portalTiming().reentryCooldown();
        root.getPassengersAndSelf().forEach(passenger -> cooldowns.put(passenger.getUUID(), cooldown));
        Entity moved = dislocator.dislocate(stack, null, root, null, Use.PORTAL, true);
        if (moved == null && entity instanceof ServerPlayer player) {
            player.sendSystemMessage(Component.translatable("message.draconicnext.portal_no_destination"), true);
        }
        setChanged();
    }
    /** Called for every entity inside one of this receptacle's portal blocks. */
    public void handleEntity(Entity entity) {
        if (level == null || level.isClientSide() || !lit) return;
        UUID id = entity.getUUID();
        if (arrivals.containsKey(id)) { arrivals.put(id, rules().portalTiming().arrivalGrace()); return; }
        if (!cooldowns.containsKey(id)) queue.add(entity);
    }
    /** The arriving entity, its vehicle and passengers are ignored until they have been out of the portal for a second. */
    public void entityArriving(Entity entity) {
        int grace = rules().portalTiming().arrivalGrace();
        entity.getRootVehicle().getPassengersAndSelf().forEach(passenger -> arrivals.put(passenger.getUUID(), grace));
    }
    /** Arrival block for the paired half {@code linkId}, or null while dark or holding another dislocator. */
    public BlockPos arrivalPos(String linkId) {
        if (!lit || arrival == null || !linkId.equals(BoundDislocatorItem.pairId(getItem(0)))) return null;
        return worldPosition.offset(arrival);
    }

    private void ignite() {
        if (!(level instanceof ServerLevel server)) return;
        Block frame = DraconicNext.content().blocks.get("infused_obsidian").get();
        Block portal = TransportContent.get().portal.get();
        var scan = rules().scanPortal(new GridPosition(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ()), (x, y, z) -> {
            BlockPos pos = new BlockPos(x, y, z);
            if (!server.isLoaded(pos)) return TransportRules.Cell.BLOCKED;
            BlockState state = server.getBlockState(pos);
            if (state.isAir()) return TransportRules.Cell.OPEN;
            return state.is(frame) || state.getBlock() instanceof DislocatorReceptacleBlock ? TransportRules.Cell.FRAME : TransportRules.Cell.BLOCKED;
        });
        if (scan == null) return;
        axis = switch (scan.plane()) { case X -> Direction.Axis.X; case Y -> Direction.Axis.Y; case Z -> Direction.Axis.Z; };
        BlockState portalState = portal.defaultBlockState().setValue(DislocatorPortalBlock.AXIS, axis);
        for (GridPosition cell : scan.cells()) {
            BlockPos pos = new BlockPos(cell.x(), cell.y(), cell.z());
            server.setBlock(pos, portalState, Block.UPDATE_CLIENTS);
            if (server.getBlockEntity(pos) instanceof DislocatorPortalBlockEntity entity) entity.setMaster(worldPosition);
        }
        lit = true;
        GridPosition spawn = rules().portalArrival(scan.cells(), cell -> {
            BlockState above = server.getBlockState(new BlockPos(cell.x(), cell.y() + 1, cell.z()));
            return above.isAir() || above.is(portal);
        });
        arrival = spawn == null ? null : new BlockPos(spawn.x(), spawn.y(), spawn.z()).subtract(worldPosition);
        updateState();
    }
    public void extinguish() {
        if (level == null || level.isClientSide()) return;
        lit = false;
        queue.clear();
        // Remove the connected portal directly; neighbour update cascades would stop at the vanilla chain limit.
        Block portal = TransportContent.get().portal.get();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        for (Direction direction : Direction.values()) open.add(worldPosition.relative(direction));
        int removed = 0;
        while (!open.isEmpty() && removed < MAX_PORTAL_BLOCKS) {
            BlockPos pos = open.poll();
            if (!seen.add(pos) || !level.isLoaded(pos) || !level.getBlockState(pos).is(portal)) continue;
            if (!(level.getBlockEntity(pos) instanceof DislocatorPortalBlockEntity entity) || !worldPosition.equals(entity.master())) continue;
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            removed++;
            for (Direction direction : Direction.values()) open.add(pos.relative(direction));
        }
        updateState();
    }
    private void updateState() {
        setChanged();
        BlockState state = level.getBlockState(worldPosition);
        if (state.getBlock() instanceof DislocatorReceptacleBlock && state.getValue(DislocatorReceptacleBlock.ACTIVE) != lit) {
            level.setBlock(worldPosition, state.setValue(DislocatorReceptacleBlock.ACTIVE, lit), Block.UPDATE_ALL);
        }
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server) {
            if (lit) extinguish();
            if (registeredLink != null) BoundLinkData.get(server.getServer()).remove(registeredLink);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putBoolean("lit", lit);
        output.putBoolean("powered", powered);
        output.putString("axis", axis.getSerializedName());
        output.storeNullable("arrival", BlockPos.CODEC, arrival);
        if (registeredLink != null) output.putString("link", registeredLink);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        lit = input.getBooleanOr("lit", false);
        powered = input.getBooleanOr("powered", false);
        axis = Direction.Axis.byName(input.getStringOr("axis", "x"));
        if (axis == null) axis = Direction.Axis.X;
        arrival = input.read("arrival", BlockPos.CODEC).orElse(null);
        String link = input.getStringOr("link", "");
        registeredLink = link.isEmpty() ? null : link;
    }
}
