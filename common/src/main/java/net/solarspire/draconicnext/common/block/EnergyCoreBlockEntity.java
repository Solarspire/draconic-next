package net.solarspire.draconicnext.common.block;

import net.minecraft.core.HolderGetter;
import net.solarspire.draconicnext.api.crystal.GridPosition;
import net.solarspire.draconicnext.api.energy.*;
import net.solarspire.draconicnext.api.energy.EnergyCoreController.Phase;
import net.solarspire.draconicnext.api.energy.EnergyCoreController.StabilizerAnchor;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.particle.CustomParticleOptions;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Energy storage core (docs/next/energy-core.md): selects a tier, forms over two seconds once its shell and stabilizers
 * are complete, phases the shell into invisible core parts while online and validates itself incrementally.
 */
public final class EnergyCoreBlockEntity extends MachineInventory implements EnergyOwner {
    /** Shell positions checked per tick while online; stabilizers are checked every {@link #STABILIZER_CHECK} ticks. */
    static final int VALIDATION_STRIDE = 128, STABILIZER_CHECK = 10, FORMING_CHECK = 10, ASSEMBLY_RATE = 2, ENERGY_SYNC = 20;
    private final EnergyCoreController controller = rules(1);
    /** Claimed stabilizer centres and the axis from the core to each; synced for the renderer. */
    private final Map<BlockPos, Direction.Axis> stabilizers = new LinkedHashMap<>();
    private Map<BlockPos, BlockState> materials;
    private List<Map.Entry<BlockPos, BlockState>> materialList = List.of();
    private int materialsTier;
    private boolean transitioning, buildGuide;
    private int validationCursor;
    private long areaCheckTick = Long.MIN_VALUE;
    private boolean areaLoaded;
    private long lastSyncedEnergy = -1, lastSyncTick = Long.MIN_VALUE;
    private int lastSignal = -1;
    private double flowAverage;
    private long lastTickEnergy = -1;
    private ServerPlayer builder;
    private final ArrayDeque<BlockPos> clearQueue = new ArrayDeque<>(), buildQueue = new ArrayDeque<>();

    public EnergyCoreBlockEntity(BlockPos pos, BlockState state) { super(DraconicNext.content().energyCoreEntity.get(), pos, state, 0); }
    public EnergyCoreController controller() { return controller; }
    /** An idle core of a tier with the configured capacities and difficulty. */
    public static EnergyCoreController rules(int tier) {
        var pack = DraconicNext.config().tweaks().pack();
        return DraconicNext.core().createEnergyCore(tier, pack.hardMode(), pack.coreCapacities());
    }
    public Map<BlockPos, Direction.Axis> stabilizers() { return Collections.unmodifiableMap(stabilizers); }
    /** Custom core colour (0xRRGGBB) picked in the core screen, or -1 for the charge colour. */
    private int colour = -1;
    public int colour() { return colour; }
    /** Sets the core colour; -1 returns to the charge colour. */
    public boolean setColour(int rgb) {
        int next = rgb < 0 ? -1 : rgb & 0xFFFFFF;
        if (next != colour) { colour = next; sync(); }
        return true;
    }
    /** Build guide: ghost blocks of the selected tier's shell while the core is idle. */
    public boolean buildGuide() { return buildGuide; }
    public boolean toggleBuildGuide() {
        if (controller.phase() != Phase.IDLE) return false;
        buildGuide = !buildGuide; sync(); return true;
    }
    /** Required shell blocks for the selected tier (absolute positions, inside out). */
    public Map<BlockPos, BlockState> structureBlocks() { return materials(); }
    @Override public EnergyStore energy() { return controller.energy(); }
    public boolean transitioning() { return transitioning; }
    /** Blocks from the core within which its screen stays open: it is also opened from stabilizers up to 16 blocks out. */
    static final double MENU_REACH = 24;
    @Override public boolean stillValid(net.minecraft.world.entity.player.Player player) {
        return level != null && !isRemoved() && level.getBlockEntity(worldPosition) == this
                && player.distanceToSqr(Vec3.atCenterOf(worldPosition)) <= MENU_REACH * MENU_REACH;
    }
    public boolean selectTier(int tier) {
        if (!controller.selectTier(tier)) return false;
        validationCursor = 0; sync(); return true;
    }
    static EnergyCoreController.Axis axis(Direction.Axis axis) {
        return switch (axis) { case X -> EnergyCoreController.Axis.X; case Y -> EnergyCoreController.Axis.Y; case Z -> EnergyCoreController.Axis.Z; };
    }
    static Direction.Axis axis(EnergyCoreController.Axis axis) {
        return switch (axis) { case X -> Direction.Axis.X; case Y -> Direction.Axis.Y; case Z -> Direction.Axis.Z; };
    }
    private BlockPos at(GridPosition offset) { return worldPosition.offset(offset.x(), offset.y(), offset.z()); }

    private Map<BlockPos, BlockState> materials() {
        if (materials != null && materialsTier == controller.tier()) return materials;
        var result = new LinkedHashMap<BlockPos, BlockState>();
        for (var requirement : controller.structure()) {
            BlockState state = switch (requirement.material()) {
                case DRACONIUM -> DraconicNext.content().blocks.get("draconium_block").get().defaultBlockState();
                case REDSTONE -> Blocks.REDSTONE_BLOCK.defaultBlockState();
                case AWAKENED -> DraconicNext.content().blocks.get("draconic_block").get().defaultBlockState();
            };
            result.put(at(requirement.offset()), state);
        }
        materials = Collections.unmodifiableMap(result);
        materialList = List.copyOf(result.entrySet());
        materialsTier = controller.tier();
        return materials;
    }

    // region Formation

    /**
     * Stabilizers free for this core around it, by the tier's rules (single blocks, or formed large stabilizers facing
     * the core from tier 6); never loads chunks.
     */
    private List<StabilizerAnchor> locateStabilizers() {
        if (level == null) return List.of();
        return controller.locateStabilizers(offset -> {
            BlockPos pos = at(offset);
            return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof EnergyStabilizerBlockEntity stabilizer
                    ? stabilizer.kindFor(worldPosition) : EnergyCoreController.StabilizerKind.NONE;
        });
    }
    private boolean shellComplete() {
        for (var entry : materials().entrySet()) {
            if (!level.hasChunkAt(entry.getKey()) || !level.getBlockState(entry.getKey()).equals(entry.getValue())) return false;
        }
        return true;
    }
    /** Starts forming; the shell is phased in when forming completes. */
    public boolean activate() {
        if (level == null || level.isClientSide() || controller.phase() != Phase.IDLE) return false;
        List<StabilizerAnchor> anchors = shellComplete() ? locateStabilizers() : List.of();
        if (anchors.isEmpty() || !controller.activate(true)) return false;
        buildGuide = false;
        // Shown (not yet claimed) while forming so the beams can spin up.
        stabilizers.clear();
        for (StabilizerAnchor anchor : anchors) stabilizers.put(at(anchor.offset()), axis(anchor.axis()));
        sync();
        return true;
    }
    private void form() {
        List<StabilizerAnchor> anchors = locateStabilizers();
        if (anchors.isEmpty() || !shellComplete()) { controller.deactivate(); stabilizers.clear(); sync(); return; }
        transitioning = true;
        try {
            for (var entry : materials().entrySet()) {
                level.setBlock(entry.getKey(), DraconicNext.content().blocks.get("energy_core_part").get().defaultBlockState(), 3);
                ((EnergyCorePartBlockEntity) level.getBlockEntity(entry.getKey())).initialize(entry.getValue(), worldPosition);
            }
            // Single blocks and ring centres are claimed; rings stay formed by themselves.
            stabilizers.clear();
            for (StabilizerAnchor anchor : anchors) {
                BlockPos pos = at(anchor.offset());
                stabilizers.put(pos, axis(anchor.axis()));
                ((EnergyStabilizerBlockEntity) level.getBlockEntity(pos)).claim(worldPosition);
            }
        } finally { transitioning = false; }
        validationCursor = 0;
        sync();
    }
    /** Takes the core offline: shell blocks and stabilizers are restored, except the one being removed. */
    public void deactivate(BlockPos excluded) {
        if (level == null || level.isClientSide() || transitioning) return;
        boolean wasOnline = controller.phase() == Phase.ONLINE;
        controller.deactivate();
        if (wasOnline) {
            transitioning = true;
            try {
                for (BlockPos pos : materials().keySet()) {
                    if (!pos.equals(excluded) && level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof EnergyCorePartBlockEntity part
                            && part.belongsTo(worldPosition)) part.restore();
                }
                stabilizers.forEach((pos, axis) -> {
                    if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof EnergyStabilizerBlockEntity stabilizer)) return;
                    if (!pos.equals(excluded)) stabilizer.release(worldPosition);
                    // Rings merged by an older core version carry claims on every block.
                    for (BlockPos ring : stabilizer.ring(axis)) {
                        if (!ring.equals(excluded) && level.hasChunkAt(ring) && level.getBlockEntity(ring) instanceof EnergyStabilizerBlockEntity other) other.release(worldPosition);
                    }
                });
            } finally { transitioning = false; }
        }
        stabilizers.clear();
        sync();
    }
    /** Checks a slice of the shell and, every few ticks, the stabilizers. False when something is broken. */
    private boolean validateSlice(long gameTick) {
        materials();
        var entries = materialList;
        if (entries.isEmpty()) validationCursor = 0;
        for (int i = 0; i < Math.min(VALIDATION_STRIDE, entries.size()); i++) {
            if (validationCursor >= entries.size()) validationCursor = 0;
            var entry = entries.get(validationCursor++);
            if (!level.hasChunkAt(entry.getKey())) continue;
            if (!(level.getBlockEntity(entry.getKey()) instanceof EnergyCorePartBlockEntity part) || !part.belongsTo(worldPosition)
                    || !part.original().equals(entry.getValue())) return false;
        }
        if (gameTick % STABILIZER_CHECK != 0) return true;
        if (stabilizers.size() != controller.stabilizerRule().count()) return false;
        boolean large = controller.stabilizerRule().large();
        for (var entry : stabilizers.entrySet()) if (!stabilizerHolds(entry.getKey(), large ? entry.getValue() : null)) return false;
        return true;
    }
    /** Still claimed, and still a single block ({@code ring} null) or a ring formed across {@code ring}. */
    private boolean stabilizerHolds(BlockPos pos, Direction.Axis ring) {
        return !level.hasChunkAt(pos) || level.getBlockEntity(pos) instanceof EnergyStabilizerBlockEntity stabilizer && stabilizer.claimedBy(worldPosition)
                && !stabilizer.member() && stabilizer.ringAxis() == ring;
    }

    // endregion
    // region Status

    /** Moving average of the net energy change per tick (screen readout). */
    public long transferRate() { return Math.round(flowAverage); }
    /** Whether a valid stabilizer arrangement surrounds the core (the claimed one while not idle). */
    public boolean stabilizersValid() {
        if (level == null) return false;
        if (controller.phase() == Phase.ONLINE) return stabilizers.size() == controller.stabilizerRule().count();
        return !locateStabilizers().isEmpty();
    }
    /** The first shell position of the selected tier holding the wrong block (idle cores), or null when complete. */
    public Map.Entry<BlockPos, BlockState> firstInvalidBlock() {
        if (level == null || controller.phase() == Phase.ONLINE) return null;
        for (var entry : materials().entrySet()) {
            if (!level.hasChunkAt(entry.getKey()) || !level.getBlockState(entry.getKey()).equals(entry.getValue())) return entry;
        }
        return null;
    }
    /** Online with its whole area loaded; checked once per tick. */
    public boolean usable() {
        if (level == null || controller.phase() != Phase.ONLINE) return false;
        if (areaCheckTick != level.getGameTime()) {
            areaCheckTick = level.getGameTime();
            int reach = Math.max(controller.extent(), controller.stabilizerRule().maxDistance() + 1);
            areaLoaded = level.hasChunksAt(worldPosition.getX() - reach, worldPosition.getY() - reach, worldPosition.getZ() - reach,
                    worldPosition.getX() + reach, worldPosition.getY() + reach, worldPosition.getZ() + reach);
        }
        return areaLoaded;
    }

    // endregion
    // region Assembly

    /**
     * Builds the missing shell from the player's inventory, inside out, after checking that nothing is short. Shell
     * materials in the wrong place (for example an older layout) are taken out first and handed to the player, so
     * they count toward the supply; air and replaceable blocks (plants, snow, fluids) are built over. Any other block
     * inside the layout aborts.
     */
    public boolean startAssembly(ServerPlayer player) {
        if (level == null || controller.phase() != Phase.IDLE || builder != null) return false;
        List<BlockPos> clear = new ArrayList<>(), fill = new ArrayList<>();
        Map<Block, Integer> needed = new LinkedHashMap<>(), returned = new LinkedHashMap<>();
        for (var entry : materials().entrySet()) {
            BlockPos pos = entry.getKey();
            if (!level.hasChunkAt(pos)) { message(player, Component.translatable("ecore.de.assemble_failed.txt")); return false; }
            var current = level.getBlockState(pos);
            if (current.is(entry.getValue().getBlock())) continue;
            if (!mayChange(player, pos)) { message(player, protectedAt(pos)); return false; }
            if (shellMaterial(current)) {
                clear.add(pos);
                returned.merge(current.getBlock(), 1, Integer::sum);
            } else if (!buildable(current)) {
                message(player, Component.translatable("ecore.de.assemble_found_invalid.txt", current.getBlock().getName(), pos.toShortString()));
                return false;
            }
            fill.add(pos);
            needed.merge(entry.getValue().getBlock(), 1, Integer::sum);
        }
        if (fill.isEmpty()) return false;
        if (!player.getAbilities().instabuild) {
            for (var need : needed.entrySet()) {
                int have = count(player, need.getKey().asItem()) + returned.getOrDefault(need.getKey(), 0);
                if (have < need.getValue()) {
                    message(player, Component.translatable("message.draconicnext.energy_core.assembly_short", need.getValue() - have, need.getKey().getName()));
                    return false;
                }
            }
        }
        clearQueue.clear();
        clearQueue.addAll(clear);
        buildQueue.clear();
        buildQueue.addAll(fill);
        builder = player;
        return true;
    }
    /** True while an assembly started by a player is still placing blocks. */
    public boolean assembling() { return builder != null; }
    private static boolean shellMaterial(BlockState state) {
        var blocks = DraconicNext.content().blocks;
        return state.is(Blocks.REDSTONE_BLOCK) || state.is(blocks.get("draconium_block").get()) || state.is(blocks.get("draconic_block").get());
    }
    /** Assembly edits blocks far from the core the player opened, so each position is checked on its own. */
    private boolean mayChange(ServerPlayer player, BlockPos pos) { return player.mayBuild() && level.mayInteract(player, pos); }
    private static MutableComponent protectedAt(BlockPos pos) {
        return Component.translatable("message.draconicnext.energy_core.assembly_protected", pos.toShortString());
    }
    private static boolean buildable(BlockState state) { return state.isAir() || state.canBeReplaced(); }
    private static void message(ServerPlayer player, MutableComponent message) {
        if (player.connection != null) player.sendSystemMessage(message.withStyle(ChatFormatting.RED));
    }
    private void stopAssembly(MutableComponent reason) {
        if (builder != null && reason != null) message(builder, reason);
        builder = null;
        clearQueue.clear();
        buildQueue.clear();
    }
    private void assemblyStep() {
        if (builder == null) return;
        if (builder.isRemoved() || builder.level() != level || controller.phase() != Phase.IDLE) { stopAssembly(null); return; }
        int actions = 0;
        // Misplaced shell materials come out first, so everything they return is available for the build.
        while (actions < ASSEMBLY_RATE && !clearQueue.isEmpty()) {
            BlockPos pos = clearQueue.poll();
            BlockState target = materials().get(pos), current = level.getBlockState(pos);
            if (target == null || current.is(target.getBlock()) || !shellMaterial(current)) continue;
            if (!mayChange(builder, pos)) { stopAssembly(protectedAt(pos)); return; }
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            if (!builder.getAbilities().instabuild) builder.getInventory().placeItemBackInInventory(new ItemStack(current.getBlock().asItem()), false, net.minecraft.util.Prediction.SERVER_ONLY);
            var sound = current.getSounds(level);
            sound.breakSound().ifPresent(event -> level.playSound(null, pos, event, SoundSource.BLOCKS, (sound.volume() + 1) / 2, sound.pitch() * 0.9F));
            actions++;
        }
        while (actions < ASSEMBLY_RATE && !buildQueue.isEmpty()) {
            BlockPos pos = buildQueue.poll();
            BlockState target = materials().get(pos);
            if (target == null) continue;
            var current = level.getBlockState(pos);
            if (current.is(target.getBlock())) continue;
            if (!mayChange(builder, pos)) { stopAssembly(protectedAt(pos)); return; }
            if (!buildable(current)) { stopAssembly(Component.translatable("ecore.de.assemble_error_expected_air.txt", pos.toShortString())); return; }
            if (!builder.getAbilities().instabuild && !take(builder, target.getBlock().asItem())) {
                stopAssembly(Component.translatable("ecore.de.assemble_missing_required.txt", target.getBlock().getName()));
                return;
            }
            level.setBlock(pos, target, 3);
            var sound = target.getSounds(level);
            sound.placeSound().ifPresent(event -> level.playSound(null, pos, event, SoundSource.BLOCKS, (sound.volume() + 1) / 2, sound.pitch() * 0.9F));
            actions++;
        }
        if (clearQueue.isEmpty() && buildQueue.isEmpty()) {
            if (builder.connection != null) builder.sendSystemMessage(Component.translatable("message.draconicnext.energy_core.assembled").withStyle(ChatFormatting.GREEN), true);
            builder = null;
        }
    }
    private static int count(ServerPlayer player, Item item) {
        int total = 0;
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (!stack.isEmpty() && stack.is(item)) total += stack.getCount();
        }
        return total;
    }
    private static boolean take(ServerPlayer player, Item item) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (!stack.isEmpty() && stack.is(item)) { stack.shrink(1); inventory.setChanged(); return true; }
        }
        return false;
    }

    // endregion
    // region Ticking

    public static void tick(Level level, BlockPos pos, BlockState state, EnergyCoreBlockEntity core) {
        long gameTick = level.getGameTime();
        var controller = core.controller;
        boolean valid = true;
        if (controller.phase() == Phase.FORMING) {
            int formed = (int) Math.round(controller.formingProgress() * EnergyCoreController.FORMING_TICKS);
            if ((formed + 1) % FORMING_CHECK == 0) valid = core.shellComplete() && !core.locateStabilizers().isEmpty();
        }
        Phase before = controller.phase();
        if (controller.tick(valid) == EnergyCoreController.Event.FORMED) core.form();
        else if (before == Phase.FORMING && controller.phase() == Phase.IDLE) { core.stabilizers.clear(); core.sync(); }
        if (controller.phase() == Phase.ONLINE && !core.validateSlice(gameTick)) core.deactivate(null);
        // The core block hides while the sphere forms and runs.
        boolean shown = controller.phase() != Phase.IDLE;
        BlockState current = level.getBlockState(pos);
        if (current.hasProperty(EnergyStructureBlock.FORMED) && current.getValue(EnergyStructureBlock.FORMED) != shown) {
            level.setBlock(pos, current.setValue(EnergyStructureBlock.FORMED, shown), 3);
        }
        core.assemblyStep();

        long amount = core.energy().amount();
        double delta = core.lastTickEnergy < 0 ? 0 : (double) amount - core.lastTickEnergy;
        core.flowAverage += (delta - core.flowAverage) / 10;
        core.lastTickEnergy = amount;
        int signal = controller.active() ? controller.signal() : 0;
        if (signal != core.lastSignal) {
            core.lastSignal = signal;
            level.updateNeighbourForOutputSignal(pos, state.getBlock());
        }
        if (core.lastSyncedEnergy != amount && gameTick - core.lastSyncTick >= ENERGY_SYNC) core.sync();
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, EnergyCoreBlockEntity core) {
        var controller = core.controller;
        // Forming animation runs locally; the server announces completion.
        if (controller.phase() == Phase.FORMING && controller.formingProgress() < (EnergyCoreController.FORMING_TICKS - 1D) / EnergyCoreController.FORMING_TICKS) {
            controller.tick(true);
        }
        if (controller.phase() == Phase.IDLE) return;
        core.stabilizerSparks(level, pos);
        if (controller.phase() == Phase.ONLINE) core.pushOutPlayers(level, pos);
    }
    /** Sparks stream from each stabilizer into the core, more of them the fuller it is, in the core's charge colour. */
    private void stabilizerSparks(Level level, BlockPos pos) {
        var random = level.getRandom();
        long capacity = energy().limits().capacity();
        double fill = capacity <= 0 ? 0 : energy().amount() / (double) capacity;
        double chance = 0.12 + 0.5 * fill * controller.formingProgress();
        int colour = 0xFF000000 | EnergyCoreColour.at((float) fill, controller.tier(), this.colour);
        boolean large = controller.stabilizerRule().large();
        Vec3 centre = Vec3.atCenterOf(pos);
        double radius = controller.shellRadius() * 0.4;
        for (var entry : stabilizers.entrySet()) {
            if (random.nextDouble() > chance) continue;
            Vec3 from = Vec3.atCenterOf(entry.getKey());
            double spread = large ? 1.2 : 0.3, a = random.nextDouble() * Math.PI * 2;
            double u = Math.cos(a) * spread, v = Math.sin(a) * spread;
            from = switch (entry.getValue()) {
                case X -> from.add(0, u, v);
                case Y -> from.add(u, 0, v);
                case Z -> from.add(u, v, 0);
            };
            Vec3 to = centre.add((random.nextDouble() - 0.5) * radius, (random.nextDouble() - 0.5) * radius, (random.nextDouble() - 0.5) * radius);
            level.addParticle(CustomParticleOptions.effect(CustomParticleOptions.Kind.ENERGY, colour, large ? 1.6F : 1F, to, 0),
                    from.x, from.y, from.z, 0, 0, 0);
        }
    }
    /** The local player cannot walk into the core sphere: inward motion is cancelled and they are eased out. */
    private void pushOutPlayers(Level level, BlockPos pos) {
        double radius = controller.shellRadius() + 0.6 + 0.25;
        Vec3 centre = Vec3.atCenterOf(pos);
        for (var player : level.players()) {
            if (!player.isLocalPlayer()) continue;
            Vec3 eye = player.position().add(0, player.getBbHeight() / 2, 0);
            Vec3 offset = eye.subtract(centre);
            double distance = offset.length();
            if (distance >= radius || distance < 1.0E-3) continue;
            Vec3 normal = offset.scale(1 / distance);
            Vec3 motion = player.getDeltaMovement();
            double inward = motion.dot(normal);
            if (inward < 0) player.setDeltaMovement(motion.subtract(normal.scale(inward)));
            player.move(MoverType.PLAYER, normal.scale((radius - distance) * 0.15));
        }
    }

    // endregion
    // region Persistence

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide()) {
            lastSyncedEnergy = energy().amount();
            lastSyncTick = level.getGameTime();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
    }
    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) { deactivate(pos); super.preRemoveSideEffects(pos, state); }
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        var snapshot = controller.snapshot();
        output.putInt("schema", snapshot.schema());
        output.putInt("tier", snapshot.tier());
        output.putString("phase", snapshot.phase().name());
        output.putInt("forming", snapshot.formingTicks());
        output.putLong("energy", snapshot.energy().amount());
        int[] data = new int[stabilizers.size() * 4]; int index = 0;
        for (var entry : stabilizers.entrySet()) {
            data[index++] = entry.getKey().getX(); data[index++] = entry.getKey().getY(); data[index++] = entry.getKey().getZ();
            data[index++] = entry.getValue().ordinal();
        }
        output.putIntArray("stabilizers", data);
        output.putBoolean("build_guide", buildGuide);
        if (colour >= 0) output.putInt("colour", colour);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        int tier = Math.clamp(input.getIntOr("tier", 1), 1, EnergyCoreController.MAX_TIER);
        var limits = rules(tier).energy().limits();
        long amount = Math.clamp(input.getLongOr("energy", 0), 0, limits.capacity());
        boolean current = input.getIntOr("schema", 1) == EnergyCoreState.SCHEMA;
        Phase phase = Phase.IDLE;
        int forming = 0;
        if (current) {
            try { phase = Phase.valueOf(input.getStringOr("phase", Phase.IDLE.name())); } catch (IllegalArgumentException unknown) { phase = Phase.IDLE; }
            forming = Math.clamp(input.getIntOr("forming", 0), 0, EnergyCoreController.FORMING_TICKS);
            if (phase == Phase.ONLINE) forming = EnergyCoreController.FORMING_TICKS;
            if (phase == Phase.IDLE) forming = 0;
        }
        stabilizers.clear();
        int[] data = current ? input.getIntArray("stabilizers").orElse(new int[0]) : new int[0];
        if (data.length % 4 == 0) {
            for (int i = 0; i < data.length; i += 4) {
                if (data[i + 3] < 0 || data[i + 3] > 2) { stabilizers.clear(); break; }
                stabilizers.put(new BlockPos(data[i], data[i + 1], data[i + 2]), Direction.Axis.values()[data[i + 3]]);
            }
        }
        // An online core whose claims did not survive comes back idle; its parts restore themselves.
        if (phase == Phase.ONLINE && stabilizers.isEmpty()) { phase = Phase.IDLE; forming = 0; }
        controller.restore(new EnergyCoreState(EnergyCoreState.SCHEMA, tier, phase, forming, new EnergyState(amount, limits)));
        buildGuide = input.getBooleanOr("build_guide", false);
        colour = input.getIntOr("colour", -1);
        if (colour < -1 || colour > 0xFFFFFF) colour = -1;
        validationCursor = 0;
    }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) { return saveWithoutMetadata(registries); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    // endregion
}
