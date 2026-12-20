package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.api.fusion.*;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.recipe.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import java.util.*;

/**
 * Fusion crafting core (docs/next/fusion.md). Discovers injectors through loaded block entities and the focus rules,
 * validates the recipe, drives the core {@link FusionController} and commits crafts atomically. Clients receive the
 * plan, phase and participants through the update tag and progress, completion and abort through block events.
 */
public final class FusionCoreBlockEntity extends MachineInventory implements ClientEffectHooks.Holder, WorldlyContainer {
    /** Block events: progress ({@code phase << 16 | permille}), completion (recipe tier) and abort (phase at abort). */
    /**
     * Block event ids. Vanilla sends a block event's id and value as one unsigned byte each, so the craft phase travels in
     * the id ({@link #EVENT_PROGRESS} + phase ordinal) and the progress as {@link #progressByte} (4 per mille steps).
     */
    public static final int EVENT_COMPLETE = 2, EVENT_ABORT = 3, EVENT_PROGRESS = 16;
    public static final int NO_RECIPE = 0, CAN_CRAFT = 1, TIER_LOW = 2, OUTPUT_OBSTRUCTED = 3, ACTIVE = 4;
    private static final int FULL_CHECK_INTERVAL = 5;
    /**
     * Fusing stages shared by the client animation and the readouts (docs/next/fusion.md section 11): the ingredients turn
     * into crystal balls and drift in to a ring around the core until {@link #LIFT_END}, orbit it until
     * {@link #CONVERGE_START}, then close in and collapse into it.
     */
    public static final float LIFT_END = .3F, CONVERGE_START = .6F;
    public static final int STAGE_LIFT = 0, STAGE_ORBIT = 1, STAGE_CONVERGE = 2;

    private final FusionController controller = DraconicNext.core().createFusionController();
    private List<BlockPos> participants = List.of();
    private boolean powered;
    private int progressPermille, sentProgress = -1;
    /** Ticks until the next full validation; the first tick of every craft validates. */
    private int checkCountdown;
    // Client presentation state.
    private Object clientEffects;
    private FusionController.Phase clientPhase = FusionController.Phase.IDLE;
    private final ArrayDeque<int[]> clientEvents = new ArrayDeque<>();

    public FusionCoreBlockEntity(BlockPos pos, BlockState state) {
        super(DraconicNext.content().fusionCoreEntity.get(), pos, state, 2);
    }

    private static FusionRules rules() { return DraconicNext.core().fusionRules(); }

    public FusionController.Phase phase() { return controller.phase(); }
    public boolean active() { return controller.phase() != FusionController.Phase.IDLE; }
    /** Catalyst and injector items are locked while fusing. */
    public boolean sealed() { return controller.phase() == FusionController.Phase.FUSING || controller.phase() == FusionController.Phase.READY; }
    public FusionPlan plan() { return controller.plan(); }
    /** Progress of the current phase in permille (server: last tick; client: last synced value). */
    public int progressPermille() { return progressPermille; }
    /** Participating injectors of the running craft, in plan order. */
    public List<BlockPos> participants() { return participants; }
    /** Fusing stage ({@link #STAGE_LIFT}, {@link #STAGE_ORBIT}, {@link #STAGE_CONVERGE}) at fusing progress {@code progress}. */
    public static int fusingStage(float progress) { return progress < LIFT_END ? STAGE_LIFT : progress < CONVERGE_START ? STAGE_ORBIT : STAGE_CONVERGE; }
    /** Packs a progress block event value: phase and permille. */
    /** Progress for a block event value: 0..250 (one byte). */
    public static int progressByte(int permille) { return Math.clamp(permille, 0, 1000) / 4; }
    /** The progress block event as {id, value}; both fit vanilla's unsigned bytes. */
    public static int[] progressEvent(FusionController.Phase phase, int permille) { return new int[]{EVENT_PROGRESS + phase.ordinal(), progressByte(permille)}; }
    /** Client side of {@link #progressEvent}: the phase and permille it carries, or null for another event id. */
    public static int[] decodeProgress(int id, int value) {
        int ordinal = id - EVENT_PROGRESS;
        if (ordinal < 0 || ordinal >= FusionController.Phase.values().length) return null;
        return new int[]{ordinal, Math.clamp((value & 0xFF) * 4, 0, 1000)};
    }

    /** Participants holding their full share (server; on the client from the synced injector charge). */
    public int chargedInjectors() {
        if (level == null) return 0;
        int full = 0;
        for (BlockPos pos : participants) {
            if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof FusionInjectorBlockEntity injector
                    && (level.isClientSide() ? injector.clientCharge() : injector.chargeFraction()) >= 1) full++;
        }
        return full;
    }

    // ---- Container rules ----

    @Override public boolean canPlaceItem(int slot, ItemStack stack) { return slot == 0 && !sealed(); }
    /** Automation inserts catalysts and only extracts the output. */
    @Override public boolean canTakeItem(Container target, int slot, ItemStack stack) { return slot == 1; }
    /** Pipes, hoppers and Modular Routers reach both slots from every face: catalyst in, result out. */
    private static final int[] SLOTS = {0, 1};
    @Override public int[] getSlotsForFace(Direction side) { return SLOTS; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) { return canPlaceItem(slot, stack); }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) { return slot == 1; }

    // ---- Client hooks ----

    @Override public Object clientEffects() { return clientEffects; }
    @Override public void clientEffects(Object effects) { clientEffects = effects; }
    /** Phase as last reported to this client. */
    public FusionController.Phase clientPhase() { return clientPhase; }
    /** One-shot client events ({@code {id, value}}) waiting for the effect ticker. */
    public int[] pollClientEvent() { return clientEvents.poll(); }

    @Override public boolean triggerEvent(int id, int value) {
        int[] progress = decodeProgress(id, value);
        if (progress == null && id != EVENT_COMPLETE && id != EVENT_ABORT) return super.triggerEvent(id, value);
        if (level != null && level.isClientSide()) {
            if (progress != null) {
                clientPhase = FusionController.Phase.values()[progress[0]];
                progressPermille = progress[1];
            } else {
                clientPhase = FusionController.Phase.IDLE;
                progressPermille = 0;
                if (clientEvents.size() < 8) clientEvents.add(new int[]{id, value});
            }
        }
        return true;
    }

    // ---- Discovery and validation ----

    /** Injectors whose focus contains this core, with an item, not serving another core; nearest first. */
    List<FusionInjectorBlockEntity> discover() {
        if (level == null) return List.of();
        int reach = rules().maxReach();
        List<FusionInjectorBlockEntity> found = new ArrayList<>();
        int x = worldPosition.getX(), z = worldPosition.getZ();
        for (int cx = (x - reach) >> 4; cx <= (x + reach) >> 4; cx++) {
            for (int cz = (z - reach) >> 4; cz <= (z + reach) >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    if (blockEntity instanceof FusionInjectorBlockEntity injector && !injector.isRemoved() && !injector.isEmpty()
                            && injector.availableTo(this) && focused(injector)) found.add(injector);
                }
            }
        }
        found.sort(Comparator.comparingDouble((FusionInjectorBlockEntity injector) -> injector.getBlockPos().distSqr(worldPosition))
                .thenComparingLong(injector -> injector.getBlockPos().asLong()));
        return found.size() > FusionRules.MAX_INGREDIENTS ? found.subList(0, FusionRules.MAX_INGREDIENTS) : found;
    }

    /** Placement rules: the core lies in the injector's focus cone, within reach, with a clear line between them. */
    boolean focused(FusionInjectorBlockEntity injector) {
        BlockPos from = injector.getBlockPos();
        Direction facing = injector.facing();
        int dx = worldPosition.getX() - from.getX(), dy = worldPosition.getY() - from.getY(), dz = worldPosition.getZ() - from.getZ();
        int forward = facing.getAxisDirection().getStep() * switch (facing.getAxis()) { case X -> dx; case Y -> dy; case Z -> dz; };
        int lateralA = facing.getAxis() == Direction.Axis.X ? dy : dx;
        int lateralB = facing.getAxis() == Direction.Axis.Z ? dy : dz;
        return rules().inFocus(injector.tier(), forward, lateralA, lateralB) && clearLine(from, worldPosition);
    }

    /** Voxel walk from injector centre to core centre; diagonal crossings step through the shared corner. */
    private boolean clearLine(BlockPos from, BlockPos to) {
        int dx = to.getX() - from.getX(), dy = to.getY() - from.getY(), dz = to.getZ() - from.getZ();
        int x = from.getX(), y = from.getY(), z = from.getZ();
        int sx = Integer.signum(dx), sy = Integer.signum(dy), sz = Integer.signum(dz);
        double deltaX = dx == 0 ? Double.MAX_VALUE : 1D / Math.abs(dx), deltaY = dy == 0 ? Double.MAX_VALUE : 1D / Math.abs(dy), deltaZ = dz == 0 ? Double.MAX_VALUE : 1D / Math.abs(dz);
        double nextX = deltaX / 2, nextY = deltaY / 2, nextZ = deltaZ / 2;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int guard = 0; guard < 128; guard++) {
            double step = Math.min(nextX, Math.min(nextY, nextZ));
            if (nextX - step < 1.0E-9) { x += sx; nextX += deltaX; }
            if (nextY - step < 1.0E-9) { y += sy; nextY += deltaY; }
            if (nextZ - step < 1.0E-9) { z += sz; nextZ += deltaZ; }
            if (x == to.getX() && y == to.getY() && z == to.getZ()) return true;
            cursor.set(x, y, z);
            if (!level.hasChunkAt(cursor)) return false;
            if (level.getBlockState(cursor).isCollisionShapeFullBlock(level, cursor) || level.getBlockEntity(cursor) instanceof FusionInjectorBlockEntity) return false;
        }
        return false;
    }

    private FusionInput input(List<FusionInjectorBlockEntity> injectors) {
        return new FusionInput(getItem(0), injectors.stream().map(injector -> injector.getItem(0)).toList(),
                injectors.stream().map(FusionInjectorBlockEntity::tier).toList());
    }

    private boolean outputFits(ItemStack result) {
        ItemStack output = getItem(1);
        return output.isEmpty() ? result.getCount() <= result.getMaxStackSize()
                : ItemStack.isSameItemSameComponents(output, result) && result.getCount() <= output.getMaxStackSize() - output.getCount();
    }

    /** Recipe evaluation of a candidate injector set. */
    private record Match(int status, RecipeHolder<FusionRecipe> recipe, List<FusionInjectorBlockEntity> injectors, ItemStack output) {}

    private Match evaluate(ServerLevel server, List<FusionInjectorBlockEntity> injectors) {
        if (injectors.isEmpty() || getItem(0).isEmpty()) return new Match(NO_RECIPE, null, injectors, ItemStack.EMPTY);
        var type = DraconicNext.content().fusionType.get();
        FusionInput input = input(injectors);
        Optional<RecipeHolder<FusionRecipe>> found = server.recipeAccess().getRecipeFor(type, input, server);
        if (found.isPresent()) {
            ItemStack output = found.get().value().assemble(input);
            return new Match(outputFits(output) ? CAN_CRAFT : OUTPUT_OBSTRUCTED, found.get(), injectors, output);
        }
        FusionInput anyTier = new FusionInput(input.catalyst(), input.injectors(), input.injectors().stream().map(stack -> FusionRules.TIERS - 1).toList());
        found = server.recipeAccess().getRecipeFor(type, anyTier, server);
        return found.map(holder -> new Match(TIER_LOW, holder, injectors, holder.value().assemble(anyTier)))
                .orElseGet(() -> new Match(NO_RECIPE, null, injectors, ItemStack.EMPTY));
    }

    /** The running craft's recipe if it still matches the participants and the plan; null otherwise. */
    private FusionRecipe revalidate(ServerLevel server, List<FusionInjectorBlockEntity> injectors) {
        FusionPlan plan = controller.plan();
        for (FusionInjectorBlockEntity injector : injectors) if (injector.isEmpty() || !focused(injector)) return null;
        Identifier id = Identifier.tryParse(plan.recipeId());
        if (id == null) return null;
        Optional<RecipeHolder<?>> holder = server.recipeAccess().byKey(ResourceKey.create(Registries.RECIPE, id));
        if (holder.isEmpty() || !(holder.get().value() instanceof FusionRecipe recipe)) return null;
        if (recipe.energy() != plan.energy() || recipe.tier() != plan.recipeTier() || !recipe.matches(input(injectors), server)) return null;
        return recipe;
    }

    // ---- Starting ----

    /** Starts a craft with the injectors currently in focus. */
    public boolean startCrafting() {
        if (!(level instanceof ServerLevel server) || active()) return false;
        Match match = evaluate(server, discover());
        if (match.status() != CAN_CRAFT) return false;
        FusionRecipe recipe = match.recipe().value();
        int injectorTier = match.injectors().stream().mapToInt(FusionInjectorBlockEntity::tier).min().orElseThrow();
        controller.start(new FusionPlan(match.recipe().id().identifier().toString(), recipe.energy(), match.injectors().size(), recipe.tier(), injectorTier));
        participants = match.injectors().stream().map(injector -> injector.getBlockPos().immutable()).toList();
        for (int i = 0; i < match.injectors().size(); i++) {
            if (!match.injectors().get(i).claim(this, controller.share(i))) { abort(); return false; }
            match.injectors().get(i).syncCharge();
        }
        progressPermille = 0;
        checkCountdown = 0;
        sendProgress();
        inventoryChanged();
        return true;
    }

    /** Redstone input: a rising edge starts a craft. */
    public void redstone(boolean signal) {
        if (signal == powered) return;
        powered = signal;
        setChanged();
        if (signal) startCrafting();
    }

    // ---- Ticking ----

    public static void tick(Level level, BlockPos pos, BlockState state, FusionCoreBlockEntity core) {
        if (level instanceof ServerLevel server && core.active()) core.serverTick(server);
    }

    private void serverTick(ServerLevel server) {
        // A participant in an unloaded chunk pauses the craft; the core never loads chunks.
        for (BlockPos pos : participants) if (!level.hasChunkAt(pos)) return;
        List<FusionInjectorBlockEntity> injectors = new ArrayList<>(participants.size());
        for (int i = 0; i < participants.size(); i++) {
            if (!(level.getBlockEntity(participants.get(i)) instanceof FusionInjectorBlockEntity injector) || !injector.claim(this, controller.share(i))) {
                abort();
                return;
            }
            injectors.add(injector);
        }
        FusionRecipe recipe = null;
        if (--checkCountdown <= 0) {
            checkCountdown = FULL_CHECK_INTERVAL;
            recipe = revalidate(server, injectors);
            if (recipe == null) { abort(); return; }
        }
        long[] charges = injectors.stream().mapToLong(FusionInjectorBlockEntity::charge).toArray();
        boolean charging = controller.phase() == FusionController.Phase.CHARGING;
        FusionController.Step step = controller.tick(charges);
        for (int i = 0; i < step.drain().length; i++) {
            injectors.get(i).drain(step.drain()[i]);
            charges[i] -= step.drain()[i];
        }
        if (charging) for (FusionInjectorBlockEntity injector : injectors) injector.syncCharge();
        setChanged();
        if (step.phase() == FusionController.Phase.READY) {
            if (recipe == null) recipe = revalidate(server, injectors);
            if (recipe == null) abort(); else commit(recipe, injectors);
            return;
        }
        progressPermille = (int) Math.round(controller.progress(charges) * 1000);
        sendProgress();
        if (level.getGameTime() % 10 == 0) level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
    }

    private void sendProgress() {
        int[] event = progressEvent(controller.phase(), progressPermille);
        int key = event[0] << 8 | event[1];
        if (key == sentProgress) return;
        sentProgress = key;
        level.blockEvent(worldPosition, getBlockState().getBlock(), event[0], event[1]);
    }

    private void commit(FusionRecipe recipe, List<FusionInjectorBlockEntity> injectors) {
        // Everything was validated this tick; Minecraft runs this on its single server thread.
        FusionInput input = input(injectors);
        ItemStack result = recipe.assemble(input);
        List<ItemStack> spill = new ArrayList<>();
        consume(0, recipe.catalystCount(), spill);
        for (FusionInjectorBlockEntity injector : injectors) {
            if (!recipe.keeps(injector.getItem(0))) injector.consume(0, 1, spill);
            injector.drain(injector.charge());
            injector.release(this);
            injector.syncCharge();
        }
        if (outputFits(result)) {
            if (getItem(1).isEmpty()) inventory.set(1, result); else getItem(1).grow(result.getCount());
        } else {
            spill.add(result);
        }
        int tier = controller.plan().recipeTier();
        controller.complete();
        participants = List.of();
        progressPermille = 0;
        sentProgress = -1;
        level.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_COMPLETE, tier);
        inventoryChanged();
        level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        for (ItemStack stack : spill) Block.popResource(level, worldPosition.above(), stack);
    }

    /** Cancels the craft. Charge stays in the injectors except what fusing already drained. */
    private void abort() {
        FusionController.Phase was = controller.phase();
        controller.abort();
        if (level != null) {
            for (BlockPos pos : participants) {
                if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof FusionInjectorBlockEntity injector) {
                    injector.release(this);
                    injector.syncCharge();
                }
            }
        }
        participants = List.of();
        progressPermille = 0;
        sentProgress = -1;
        if (level != null && !level.isClientSide() && was != FusionController.Phase.IDLE) {
            level.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_ABORT, was.ordinal());
            level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        }
        inventoryChanged();
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level != null && !level.isClientSide() && active()) abort();
        super.preRemoveSideEffects(pos, state);
    }

    // ---- Readouts ----

    /** Comparator signal (docs/next/fusion.md section 8). */
    public int comparatorOutput() {
        boolean output = !getItem(1).isEmpty();
        boolean canStart = !active() && !output && level instanceof ServerLevel server && evaluate(server, discover()).status() == CAN_CRAFT;
        return rules().comparator(controller.phase(), progressPermille / 1000D, output, canStart);
    }

    /**
     * Server-side screen data: status ({@link #NO_RECIPE} ... {@link #ACTIVE}), result, ingredients, craft energy, energy
     * charged so far, recipe tier and lowest injector tier (-1 when unknown).
     */
    public record Preview(int status, ItemStack output, List<ItemStack> ingredients, long energy, long charged, int recipeTier, int injectorTier) {
        public static final Preview NONE = new Preview(NO_RECIPE, ItemStack.EMPTY, List.of(), 0, 0, -1, -1);
    }

    public Preview preview() {
        if (!(level instanceof ServerLevel server)) return Preview.NONE;
        FusionPlan plan = controller.plan();
        if (plan != null) {
            List<ItemStack> items = new ArrayList<>();
            List<Integer> tiers = new ArrayList<>();
            long charged = 0;
            for (int i = 0; i < participants.size(); i++) {
                if (level.hasChunkAt(participants.get(i)) && level.getBlockEntity(participants.get(i)) instanceof FusionInjectorBlockEntity injector) {
                    items.add(injector.getItem(0).copyWithCount(1));
                    tiers.add(injector.tier());
                    long share = controller.share(i);
                    charged += controller.phase() == FusionController.Phase.CHARGING ? Math.min(injector.charge(), share) : injector.charge();
                }
            }
            if (controller.phase() != FusionController.Phase.CHARGING) charged = Math.min(plan.energy(), charged);
            ItemStack output = Optional.ofNullable(Identifier.tryParse(plan.recipeId()))
                    .flatMap(id -> server.recipeAccess().byKey(ResourceKey.create(Registries.RECIPE, id)))
                    .map(holder -> holder.value() instanceof FusionRecipe recipe ? recipe.assemble(new FusionInput(getItem(0), items, tiers)) : ItemStack.EMPTY).orElse(ItemStack.EMPTY);
            return new Preview(ACTIVE, output, items, plan.energy(), charged, plan.recipeTier(), plan.injectorTier());
        }
        Match match = evaluate(server, discover());
        if (match.recipe() == null) return Preview.NONE;
        FusionRecipe recipe = match.recipe().value();
        long charged = 0;
        for (int i = 0; i < match.injectors().size(); i++) {
            charged += Math.min(match.injectors().get(i).charge(), rules().share(recipe.energy(), match.injectors().size(), i));
        }
        int injectorTier = match.injectors().stream().mapToInt(FusionInjectorBlockEntity::tier).min().orElse(-1);
        return new Preview(match.status(), match.output(), match.injectors().stream().map(injector -> injector.getItem(0).copyWithCount(1)).toList(),
                recipe.energy(), charged, recipe.tier(), injectorTier);
    }

    // ---- Persistence ----

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        FusionState state = controller.snapshot();
        output.putInt("fusion_schema", state.schema());
        output.putString("phase", state.phase().name());
        output.putInt("ticks", state.ticks());
        output.putBoolean("powered", powered);
        output.putInt("progress", progressPermille);
        FusionPlan plan = state.plan();
        if (plan != null) {
            output.putString("recipe", plan.recipeId());
            output.putLong("energy", plan.energy());
            output.putInt("recipe_tier", plan.recipeTier());
            output.putInt("injector_tier", plan.injectorTier());
        }
        int[] positions = new int[participants.size() * 3];
        for (int i = 0; i < participants.size(); i++) {
            BlockPos pos = participants.get(i);
            positions[i * 3] = pos.getX(); positions[i * 3 + 1] = pos.getY(); positions[i * 3 + 2] = pos.getZ();
        }
        output.putIntArray("injectors", positions);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        powered = input.getBooleanOr("powered", false);
        progressPermille = Math.clamp(input.getIntOr("progress", 0), 0, 1000);
        FusionState state = FusionState.IDLE;
        List<BlockPos> positions = List.of();
        // Unknown schemas or malformed data fall back to idle; injectors keep their charge.
        try {
            if (input.getIntOr("fusion_schema", -1) == FusionState.SCHEMA) {
                FusionController.Phase phase = FusionController.Phase.valueOf(input.getStringOr("phase", "IDLE"));
                int[] packed = input.getIntArray("injectors").orElse(new int[0]);
                if (phase != FusionController.Phase.IDLE) {
                    if (packed.length % 3 != 0) throw new IllegalArgumentException("Malformed fusion injectors");
                    List<BlockPos> decoded = new ArrayList<>();
                    for (int i = 0; i < packed.length; i += 3) decoded.add(new BlockPos(packed[i], packed[i + 1], packed[i + 2]));
                    if (new HashSet<>(decoded).size() != decoded.size()) throw new IllegalArgumentException("Duplicate fusion injectors");
                    FusionPlan plan = new FusionPlan(input.getStringOr("recipe", ""), input.getLongOr("energy", 0), decoded.size(),
                            input.getIntOr("recipe_tier", 0), input.getIntOr("injector_tier", 0));
                    state = new FusionState(plan, phase, input.getIntOr("ticks", 0));
                    controller.restore(state);
                    positions = List.copyOf(decoded);
                }
            }
        } catch (IllegalArgumentException malformed) {
            state = FusionState.IDLE;
            positions = List.of();
        }
        controller.restore(state);
        participants = positions;
        clientPhase = state.phase();
        sentProgress = -1;
    }
}
