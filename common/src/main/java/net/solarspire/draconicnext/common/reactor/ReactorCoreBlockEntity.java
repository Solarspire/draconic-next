package net.solarspire.draconicnext.common.reactor;

import net.minecraft.core.HolderGetter;
import net.solarspire.draconicnext.api.energy.*;
import net.solarspire.draconicnext.api.reactor.*;
import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import java.util.*;

/**
 * World adapter of the reactor controller: structure discovery, block intrusion, containment failure, explosions,
 * comparator sources and energy views. All reactor physics lives in the replaceable core.
 */
public final class ReactorCoreBlockEntity extends BlockEntity {
    /** Stabilizers and injectors bind from 4 up to (but not including) this many blocks from the core. */
    public static final int COMPONENT_MAX_DISTANCE = 16;
    private final ReactorController controller = DraconicNext.core().createReactor(
            DraconicNext.config().tweaks().reactorOutputMultiplier(), DraconicNext.config().tweaks().reactorFuelUsageMultiplier());
    /** Component offsets from the core, indexed by the direction from core to component. */
    private final BlockPos[] components = new BlockPos[6];
    private Direction.Axis stabilizerAxis = Direction.Axis.Y;
    private final Map<BlockPos, Integer> intrusions = new HashMap<>();
    private ReactorController.Rates rates = ReactorController.Rates.NONE;
    private int tick, explosionCountdown = -1;
    private ExplosionPlan explosion;
    private ReactorBlast detonation;
    private ReactorState lastSynced;
    /** Ticks since the large explosion started; the core stays (invisible) until the explosion effect has played. */
    private int detonationAge = -1;
    private boolean detonationApplied;
    /** Saved: the large blast has begun. A core reloaded with this set is removed without a second blast. */
    private boolean detonationStarted;
    /** Length of the client detonation effect; the core block stays (invisible) until it has played. */
    public static final int DETONATION_EFFECT_TICKS = 230;
    public ReactorCoreBlockEntity(BlockPos pos, BlockState state) { super(DraconicNext.content().reactor.coreEntity.get(), pos, state); }
    public ReactorController controller() { return controller; }
    public ReactorController.Rates rates() { return rates; }
    public int explosionCountdown() { return explosionCountdown; }
    public boolean structureValid() { return controller.snapshot().structureValid(); }
    public int detonationAge() { return detonationAge; }
    /** The axis the four stabilizers sit around (the collapse's accretion ring lies in their plane). */
    public Direction.Axis stabilizerAxis() { return stabilizerAxis; }
    /** Large explosion radius, used by the client explosion effect. */
    public int explosionRadius() { return controller.explosionRadius(DraconicNext.config().tweaks().reactorExplosionScale()); }

    // region Client presentation (client only, never saved)
    public float coreAnimation, shieldAnimation, shieldAnimationState, shaderAnimationState, extractAnimationState;
    public int clientTicks;
    /** Client effects (looping core sound); installed by {@code ReactorClient} so this class never loads client classes. */
    public static java.util.function.Consumer<ReactorCoreBlockEntity> clientEffects = core -> {};
    public static void clientTick(Level level, BlockPos pos, BlockState state, ReactorCoreBlockEntity core) {
        var reactor = core.controller.snapshot();
        core.clientTicks++;
        if (core.detonationAge >= 0) core.detonationAge++;
        // The fuse counts down between syncs too, for the fuse particles (ReactorParticleEffects).
        else if (reactor.phase() == ReactorPhase.BEYOND_HOPE && core.explosionCountdown > 0) core.explosionCountdown--;
        // Animation speed follows the reaction; while priming or cooling, the core stirs with its heat.
        core.shaderAnimationState = (float) switch (reactor.phase()) {
            case RUNNING, STOPPING -> Math.clamp(0.15 + 0.85 * reactor.flux(), 0, 1);
            case BEYOND_HOPE -> 1;
            default -> Math.clamp((reactor.temperature() - ReactorState.AMBIENT) / 2000D, 0, 1) * 0.4;
        };
        core.coreAnimation += core.shaderAnimationState;
        double field = reactor.maxContainment() <= 0 ? 0 : reactor.containment() / reactor.maxContainment();
        float target = (float) Math.clamp(field * 4, 0, 1);
        // A stressed field sags now and then; a failed one sputters. Dips are eased so the beams pulse, never blink out.
        var random = level.getRandom();
        if (reactor.phase() == ReactorPhase.BEYOND_HOPE) {
            // In the stellar collapse the failed field gutters more often and deeper as the core tightens.
            int window = ReactorCollapsePayload.COLLAPSE_TICKS;
            float collapse = core.explosionCountdown >= 0 && core.explosionCountdown <= window ? 1F - core.explosionCountdown / (float) window : 0;
            int odds = Math.max(2, 6 - Math.round(collapse * 4));
            target = random.nextInt(odds) == 0 ? (0.25F + 0.3F * random.nextFloat()) * (1 - 0.8F * collapse) : 1;
        }
        else if (target > 0 && random.nextFloat() < reactor.stress() * 0.3) target *= 0.5F;
        core.shieldAnimationState += (target - core.shieldAnimationState) * 0.35F;
        if (target == 0 && core.shieldAnimationState < 0.01F) core.shieldAnimationState = 0;
        core.shieldAnimation += core.shieldAnimationState;
        double fill = reactor.maxReservoir() <= 0 ? 1 : reactor.reservoir() / (double) reactor.maxReservoir();
        core.extractAnimationState = switch (reactor.phase()) {
            case RUNNING, STOPPING -> (float) Math.clamp((1 - fill) * 2 * Math.min(1, reactor.flux() * 2), 0, 1);
            case BEYOND_HOPE -> 1;
            default -> 0;
        };
        clientEffects.accept(core);
    }
    /** The formed component on a side, if it still faces the core. */
    public ReactorComponentBlockEntity componentAt(Direction fromCore) {
        if (level == null) return null;
        var component = component(fromCore.get3DDataValue());
        return component != null && component.facing() == fromCore.getOpposite() ? component : null;
    }
    // endregion

    // region Structure
    void poke(ReactorComponentBlockEntity component, Direction fromCore) {
        if (structureValid()) {
            int index = fromCore.get3DDataValue();
            if (component.injector() && !component.bound() && (components[index] == null || worldPosition.offset(components[index]).equals(worldPosition))) {
                components[index] = component.getBlockPos().subtract(worldPosition);
                component.bind(worldPosition);
            }
            validateStructure();
        } else attemptInitialization();
        sync();
    }
    private void attemptInitialization() {
        if (!findComponents() || !checkStabilizerAxis() || !bindComponents()) return;
        controller.setStructureValid(true);
        updateActiveState();
    }
    private ReactorComponentBlockEntity component(int index) {
        if (components[index] == null) return null;
        BlockPos pos = worldPosition.offset(components[index]);
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof ReactorComponentBlockEntity component ? component : null;
    }
    private boolean findComponents() {
        int stabilizers = 0;
        for (Direction direction : Direction.values()) {
            components[direction.get3DDataValue()] = null;
            for (int distance = 4; distance < COMPONENT_MAX_DISTANCE; distance++) {
                BlockPos search = worldPosition.relative(direction, distance);
                if (!level.hasChunkAt(search) || level.getBlockState(search).isAir()) continue;
                if (level.getBlockEntity(search) instanceof ReactorComponentBlockEntity component && component.facing() == direction.getOpposite()) {
                    components[direction.get3DDataValue()] = search.subtract(worldPosition);
                    if (!component.injector()) stabilizers++;
                }
                break;
            }
        }
        return stabilizers == 4;
    }
    private static List<Direction> around(Direction.Axis axis) {
        return Arrays.stream(Direction.values()).filter(direction -> direction.getAxis() != axis).toList();
    }
    private boolean checkStabilizerAxis() {
        for (Direction.Axis axis : Direction.Axis.values()) {
            boolean valid = around(axis).stream().allMatch(direction -> {
                var component = component(direction.get3DDataValue());
                return component != null && !component.injector() && component.facing() == direction.getOpposite();
            });
            if (valid) { stabilizerAxis = axis; return true; }
        }
        return false;
    }
    private boolean bindComponents() {
        int stabilizers = 0;
        for (int index = 0; index < 6; index++) {
            var component = component(index);
            if (component == null) continue;
            component.bind(worldPosition);
            if (!component.injector()) stabilizers++;
        }
        return stabilizers == 4;
    }
    /** True while the formed structure is intact; components in unloaded chunks are assumed present. */
    boolean validateStructure() {
        if (!structureValid()) return false;
        for (Direction direction : around(stabilizerAxis)) {
            var offset = components[direction.get3DDataValue()];
            if (offset == null) return false;
            BlockPos pos = worldPosition.offset(offset);
            if (!level.hasChunkAt(pos)) return true;
            if (!(level.getBlockEntity(pos) instanceof ReactorComponentBlockEntity stabilizer) || stabilizer.injector()
                    || !worldPosition.equals(stabilizer.corePos())) return false;
        }
        for (int index = 0; index < 6; index++) {
            var component = component(index);
            if (component != null && !component.bound() && component.facing() == Direction.from3DDataValue(index).getOpposite()) component.bind(worldPosition);
        }
        return true;
    }
    void componentBroken(ReactorComponentBlockEntity component, Direction fromCore) {
        var phase = controller.snapshot().phase();
        if (!structureValid() || phase == ReactorPhase.BEYOND_HOPE) return;
        int index = fromCore.get3DDataValue();
        if (component.injector()) {
            if (components[index] != null && worldPosition.offset(components[index]).equals(component.getBlockPos())) components[index] = null;
            sync();
            return;
        }
        var loss = controller.componentLost();
        if (loss == ReactorController.StructureLoss.MINOR_EXPLOSION) minimalBoom();
        else { updateActiveState(); sync(); }
    }
    // endregion

    // region Controls (server authority; the menu validates the player)
    public boolean charge() { return validateStructure() && controller.charge() && changed(); }
    public boolean activate() { return validateStructure() && controller.activate() && changed(); }
    public boolean shutdown() { return controller.shutdown() && changed(); }
    public void toggleFailSafe() { controller.setFailSafe(!controller.snapshot().failSafe()); changed(); }
    /** Moves the drive throttle by {@code delta} (1 = 100 %), snapped to whole percent. */
    public void adjustDrive(double delta) {
        controller.setDrive(Math.round((controller.snapshot().drive() + delta) * 100) / 100D);
        changed();
    }
    private boolean changed() { updateActiveState(); sync(); return true; }
    /** Adds fuel units (1 ingot = 144) while the reactor is cold. Returns false when it does not fit. */
    boolean addFuel(double reactable, double converted) {
        var state = controller.snapshot();
        if (state.phase() != ReactorPhase.COLD && state.phase() != ReactorPhase.INVALID) return false;
        double newReactable = state.fuel() + reactable, newConverted = state.chaos() + converted;
        if (newReactable < -1e-6 || newConverted < -1e-6 || newReactable + newConverted > ReactorController.FUEL_CAPACITY + 1e-6) return false;
        controller.setFuel(Math.max(0, newReactable), Math.max(0, newConverted));
        sync();
        return true;
    }
    /**
     * Stabilizer automation: adds fresh fuel and takes chaos out (negative returns it) in any phase but a failed
     * containment. The regular state sync picks the change up.
     */
    boolean exchange(double fuelIn, double chaosOut) {
        if (!controller.exchange(fuelIn, chaosOut)) return false;
        setChanged();
        return true;
    }
    // endregion

    // region Energy views
    private ReactorState with(ReactorState state, double containment, long reservoir) {
        return new ReactorState(state.schema(), state.phase(), state.structureValid(), state.failSafe(), state.fuel(), state.chaos(), state.temperature(),
                state.flux(), state.drive(), state.stress(), Math.clamp(containment, 0, state.maxContainment()), state.maxContainment(),
                Math.clamp(reservoir, 0, state.maxReservoir()), state.maxReservoir());
    }
    private abstract class ReactorStore implements EnergyStore {
        @Override public EnergyState snapshot() { return new EnergyState(amount(), limits()); }
        @Override public Runnable rollbackPoint() { var state = controller.snapshot(); return () -> { controller.restore(state); setChanged(); }; }
        @Override public void configure(EnergyLimits limits) { throw new UnsupportedOperationException("Reactor limits follow its fuel"); }
    }
    /** Generated energy reservoir, pushed out by stabilizers. */
    EnergyStore reservoirStore() {
        return new ReactorStore() {
            @Override public long amount() { return controller.snapshot().reservoir(); }
            @Override public EnergyLimits limits() { return new EnergyLimits(controller.snapshot().maxReservoir(), 0, Long.MAX_VALUE); }
            @Override public long insert(long requested, boolean simulate) { return 0; }
            @Override public long extract(long requested, boolean simulate) { long moved = controller.extract(requested, simulate); if (!simulate && moved > 0) setChanged(); return moved; }
            @Override public void restore(EnergyState state) { var current = controller.snapshot(); controller.restore(with(current, current.containment(), state.amount())); }
        };
    }
    /** Containment field, charged by injectors. */
    EnergyStore fieldStore() {
        return new ReactorStore() {
            @Override public long amount() { return (long) controller.snapshot().containment(); }
            @Override public EnergyLimits limits() { return new EnergyLimits((long) controller.snapshot().maxContainment(), Long.MAX_VALUE, 0); }
            @Override public long insert(long requested, boolean simulate) { long moved = controller.inject(requested, simulate); if (!simulate && moved > 0) setChanged(); return moved; }
            @Override public long extract(long requested, boolean simulate) { return 0; }
            @Override public void restore(EnergyState state) { var current = controller.snapshot(); controller.restore(with(current, state.amount(), current.reservoir())); }
        };
    }
    // endregion

    public static void tick(Level level, BlockPos pos, BlockState state, ReactorCoreBlockEntity core) {
        // Unloaded or restarted during the blast: the running wave is gone, only the core is left to remove.
        if (core.detonationStarted && core.detonation == null) { level.removeBlock(pos, false); return; }
        core.tick++;
        var result = core.controller.tick();
        var phase = core.controller.snapshot().phase();
        core.rates = result.rates();
        boolean detonating = core.detonationAge >= 0;
        if (!detonating && phase != ReactorPhase.INVALID && phase != ReactorPhase.COLD && phase != ReactorPhase.COOLING) core.checkBlockIntrusions((ServerLevel) level);
        if (result.containmentFailed()) core.failContainment((ServerLevel) level);
        if (phase == ReactorPhase.BEYOND_HOPE) core.updateCritical((ServerLevel) level);
        if (core.isRemoved()) return;
        core.updateActiveState();
        if (!detonating) core.pushEntities((ServerLevel) level);
        if (core.tick % 20 == 0) core.setChanged();
        var snapshot = core.controller.snapshot();
        if (core.tick % 10 == 0 && !snapshot.equals(core.lastSynced)) { core.lastSynced = snapshot; core.sync(); }
    }
    private void updateActiveState() {
        var phase = controller.snapshot().phase();
        boolean active = phase != ReactorPhase.INVALID && phase != ReactorPhase.COLD;
        if (level != null && getBlockState().getValue(ReactorCoreBlock.ACTIVE) != active) level.setBlock(worldPosition, getBlockState().setValue(ReactorCoreBlock.ACTIVE, active), 3);
    }
    /** Pushed server-side so every entity touching the core is moved, not only the local player. */
    private void pushEntities(ServerLevel level) {
        double radius = controller.coreDiameter() / 2 + 0.5;
        var centre = net.minecraft.world.phys.Vec3.atCenterOf(worldPosition);
        for (var entity : level.getEntities((net.minecraft.world.entity.Entity) null, new net.minecraft.world.phys.AABB(centre, centre).inflate(radius + 2))) {
            double distance = Math.min(entity.getEyePosition().distanceTo(centre), entity.position().distanceTo(centre));
            if (distance >= radius) continue;
            double strength = 1D - distance / Math.max(0.1, radius);
            entity.addDeltaMovement(new net.minecraft.world.phys.Vec3(entity.getX() - worldPosition.getX() + 0.5,
                    entity.getY() - worldPosition.getY() + 0.5, entity.getZ() - worldPosition.getZ() + 0.5).scale(strength));
            entity.syncVelocity = true;
        }
    }
    private void checkBlockIntrusions(ServerLevel level) {
        var random = level.getRandom();
        if (tick % 100 == 0) {
            double radius = controller.coreDiameter() * 1.05 / 2;
            int extent = (int) Math.ceil(radius) + 1;
            for (BlockPos pos : BlockPos.betweenClosed(worldPosition.offset(-extent, -extent, -extent), worldPosition.offset(extent, extent, extent))) {
                if (pos.equals(worldPosition) || Math.sqrt(pos.distSqr(worldPosition)) - 0.5 >= radius) continue;
                if (!level.getBlockState(pos).isAir()) intrusions.putIfAbsent(pos.immutable(), 0);
            }
        }
        if (intrusions.isEmpty()) return;
        for (var iterator = intrusions.entrySet().iterator(); iterator.hasNext(); ) {
            var entry = iterator.next();
            BlockPos pos = entry.getKey();
            if (random.nextInt(10) == 0) ReactorPlasma.intrusionEmbers(level, pos, ReactorPlasma.heat(controller.snapshot()));
            entry.setValue(entry.getValue() + 1);
            if (entry.getValue() > 100) {
                iterator.remove();
                var state = level.getBlockState(pos);
                if (state.isAir()) continue;
                level.levelEvent(2001, pos, Block.getId(state));
                level.removeBlock(pos, false);
            }
        }
        if (tick % 20 == 0 || random.nextInt(40) == 0) {
            level.playSound(null, worldPosition, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1, 0.9F + random.nextFloat() * 0.2F);
        }
    }
    private void failContainment(ServerLevel level) {
        for (int index = 0; index < 6; index++) {
            if (components[index] == null) continue;
            BlockPos front = worldPosition.offset(components[index]).relative(Direction.from3DDataValue(index).getOpposite());
            level.explode(null, front.getX() + 0.5, front.getY() + 0.5, front.getZ() + 0.5, 4, true, Level.ExplosionInteraction.BLOCK);
        }
    }
    private void updateCritical(ServerLevel level) {
        var random = level.getRandom();
        if (detonation != null) {
            // The shock front outlives the client effect start; the invisible core carries it until both finish.
            if (!detonationApplied) detonationApplied = detonation.tick();
            if (++detonationAge >= DETONATION_EFFECT_TICKS && detonationApplied) level.removeBlock(worldPosition, false);
            return;
        }
        // Fuse (docs/next/explosion.md): a saved countdown survives reloads; otherwise a fresh 45-75 s fuse starts.
        if (explosionCountdown < 0) explosionCountdown = ReactorBlast.fuseTicks(random);
        if (DraconicNext.config().tweaks().disableLargeReactorBoom()) {
            ReactorBlast.buildUp(level, worldPosition, explosionCountdown);
            announceCollapse(level, 0);
            if (explosionCountdown-- <= 0) {
                ReactorCollapsePayload.broadcast(level, worldPosition, 0, controller.coreDiameter(), 0, true);
                minimalBoom();
            }
            return;
        }
        if (explosion == null) {
            explosion = ReactorBlast.prepare(level, worldPosition, controller.explosionRadius(DraconicNext.config().tweaks().reactorExplosionScale()));
        }
        if (!explosion.planned()) ReactorBlast.plan(explosion);
        ReactorBlast.buildUp(level, worldPosition, explosionCountdown);
        announceCollapse(level, explosion.radius());
        if (explosionCountdown > 0) explosionCountdown--;
        else if (explosion.planned()) {
            detonation = new ReactorBlast(level, worldPosition, explosion);
            detonationAge = 0;
            detonationStarted = true;
            sync();
            ReactorCollapsePayload.broadcast(level, worldPosition, 0, controller.coreDiameter(), explosion.radius(), true);
        }
    }
    /** The stellar collapse reaches far beyond the loaded area (docs/next/explosion.md): announced to the dimension around. */
    private void announceCollapse(ServerLevel level, int blastRadius) {
        int window = ReactorCollapsePayload.COLLAPSE_TICKS + ReactorCollapsePayload.LEAD_TICKS;
        if (explosionCountdown < 0 || explosionCountdown > window) return;
        if (explosionCountdown == window || tick % ReactorCollapsePayload.INTERVAL == 0) {
            ReactorCollapsePayload.broadcast(level, worldPosition, explosionCountdown, controller.coreDiameter(), blastRadius, false);
        }
    }
    private void minimalBoom() {
        if (!(level instanceof ServerLevel server)) return;
        var centre = net.minecraft.world.phys.Vec3.atCenterOf(worldPosition);
        var random = server.getRandom();
        server.removeBlock(worldPosition, false);
        server.explode(null, centre.x, centre.y, centre.z, 8, true, Level.ExplosionInteraction.BLOCK);
        int count = 25 + random.nextInt(25);
        for (int i = 0; i < count; i++) {
            var lava = FallingBlockEntity.fall(server, worldPosition, Blocks.LAVA.defaultBlockState());
            lava.dropItem = false;
            double speed = 0.5 + 2 * random.nextDouble();
            lava.setDeltaMovement((random.nextDouble() - 0.5) * speed, random.nextDouble() / 1.5 * speed, (random.nextDouble() - 0.5) * speed);
        }
        server.setBlock(worldPosition, Blocks.AIR.defaultBlockState(), 3);
    }
    private void sync() { setChanged(); if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2); }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        var state = controller.snapshot();
        output.putInt("schema", state.schema()); output.putString("phase", state.phase().name());
        output.putBoolean("structure_valid", state.structureValid()); output.putBoolean("fail_safe", state.failSafe());
        output.putDouble("fuel", state.fuel()); output.putDouble("chaos", state.chaos());
        output.putDouble("temperature", state.temperature()); output.putDouble("flux", state.flux());
        output.putDouble("drive", state.drive()); output.putDouble("stress", state.stress());
        output.putDouble("containment", state.containment()); output.putDouble("max_containment", state.maxContainment());
        output.putLong("reservoir", state.reservoir()); output.putLong("max_reservoir", state.maxReservoir());
        int[] offsets = new int[24];
        for (int index = 0; index < 6; index++) {
            var offset = components[index];
            offsets[index * 4] = offset == null ? 0 : 1;
            if (offset != null) { offsets[index * 4 + 1] = offset.getX(); offsets[index * 4 + 2] = offset.getY(); offsets[index * 4 + 3] = offset.getZ(); }
        }
        // "components" is vanilla's data component compound; stabilizer offsets use their own key.
        output.putIntArray("component_offsets", offsets);
        output.putString("stabilizer_axis", stabilizerAxis.name());
        output.putInt("explosion_countdown", explosionCountdown);
        output.putBoolean("detonation_started", detonationStarted);
        output.putDouble("generation_rate", rates.generation()); output.putDouble("containment_upkeep", rates.containmentUpkeep());
        output.putDouble("fuel_burn", rates.fuelBurn()); output.putDouble("stress_change", rates.stressChange());
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        controller.restore(readState(input));
        int[] offsets = input.getIntArray("component_offsets").or(() -> input.getIntArray("components")).orElse(new int[0]);
        for (int index = 0; index < 6; index++) {
            components[index] = offsets.length == 24 && offsets[index * 4] == 1
                    ? new BlockPos(offsets[index * 4 + 1], offsets[index * 4 + 2], offsets[index * 4 + 3]) : null;
        }
        try { stabilizerAxis = Direction.Axis.valueOf(input.getStringOr("stabilizer_axis", "Y")); } catch (IllegalArgumentException unknown) { stabilizerAxis = Direction.Axis.Y; }
        explosionCountdown = input.getIntOr("explosion_countdown", -1);
        detonationStarted = input.getBooleanOr("detonation_started", false);
        int savedAge = input.getIntOr("detonation_age", -1);
        // Syncs arrive every half second while the core changes; the client keeps its own count once the effect runs so
        // the waves never step back (and the explosion sound never replays).
        detonationAge = level != null && level.isClientSide() && detonationAge >= 0 && savedAge >= 0 ? Math.max(detonationAge, savedAge) : savedAge;
        rates = input.getIntOr("schema", ReactorState.SCHEMA) == ReactorState.SCHEMA
                ? new ReactorController.Rates(finite(input.getDoubleOr("generation_rate", 0)), finite(input.getDoubleOr("containment_upkeep", 0)),
                        finite(input.getDoubleOr("fuel_burn", 0)), finite(input.getDoubleOr("stress_change", 0)))
                : ReactorController.Rates.NONE;
    }
    private static double finite(double value) { return Double.isFinite(value) ? value : 0; }
    /**
     * Reads the saved reactor. Schema 1 saves (the model before Draconic Next) come back cold with their fuel; unreadable
     * current-schema values fall back to the same cold state rather than failing the chunk. Future schemas are rejected.
     */
    private static ReactorState readState(ValueInput input) {
        int schema = input.getIntOr("schema", ReactorState.SCHEMA);
        boolean structure = input.getBooleanOr("structure_valid", false), failSafe = input.getBooleanOr("fail_safe", false);
        if (schema == ReactorState.LEGACY_SCHEMA) {
            return ReactorState.migrateLegacy(structure, failSafe, input.getDoubleOr("reactable_fuel", 0), input.getDoubleOr("converted_fuel", 0));
        }
        if (schema != ReactorState.SCHEMA) throw new IllegalArgumentException("Unsupported reactor schema: " + schema);
        double fuel = input.getDoubleOr("fuel", 0), chaos = input.getDoubleOr("chaos", 0);
        ReactorPhase phase;
        try { phase = ReactorPhase.valueOf(input.getStringOr("phase", "INVALID")); } catch (IllegalArgumentException unknown) { phase = ReactorPhase.INVALID; }
        try {
            return new ReactorState(schema, phase, structure, failSafe, fuel, chaos, input.getDoubleOr("temperature", ReactorState.AMBIENT),
                    input.getDoubleOr("flux", 0), input.getDoubleOr("drive", ReactorState.DEFAULT_DRIVE), input.getDoubleOr("stress", 0),
                    input.getDoubleOr("containment", 0), input.getDoubleOr("max_containment", 0),
                    input.getLongOr("reservoir", 0), input.getLongOr("max_reservoir", 0));
        } catch (IllegalArgumentException corrupt) {
            return ReactorState.migrateLegacy(structure, failSafe, fuel, chaos);
        }
    }
    @Override protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        var state = controller.snapshot();
        if (state.fuel() + state.chaos() > 0) builder.set(DraconicNext.content().reactor.fuel.get(), new ReactorFuel(state.fuel(), state.chaos()));
    }
    @Override protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        var fuel = components.get(DraconicNext.content().reactor.fuel.get());
        if (fuel != null) controller.setFuel(fuel.reactable(), fuel.converted());
    }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        CompoundTag tag = saveWithoutMetadata(registries);
        // Presentation only: the explosion effect timer is synced but never saved.
        tag.putInt("detonation_age", detonationAge);
        return tag;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
