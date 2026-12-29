package net.solarspire.draconicnext.verification;

import net.solarspire.draconicnext.api.fusion.FusionController;
import net.solarspire.draconicnext.api.tools.ToolUpgrade;
import net.solarspire.draconicnext.api.energy.EnergyCoreController;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.*;
import net.solarspire.draconicnext.common.recipe.*;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.RegistryOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.util.RandomSource;
import net.solarspire.draconicnext.common.tools.ConfigurableItem;
import net.solarspire.draconicnext.common.tools.UpgradableItem;
import net.solarspire.draconicnext.common.tools.FusionTransform;
import net.solarspire.draconicnext.common.item.EnergyItem;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/** Shared development checks; excluded from both production jars. */
public abstract class PortWorldChecks {
    @FunctionalInterface public interface EnergyProbe { long insert(long amount, boolean commit); }
    protected abstract EnergyProbe energy(ServerLevel level, BlockPos pos, Direction side);
    protected abstract EnergyProbe itemEnergy(net.minecraft.world.Container inventory, int slot, boolean extract);
    protected abstract EnergyProbe fluid(ServerLevel level, BlockPos pos, Direction side);
    protected abstract void checkNativeGateTransactions(ServerLevel level, BlockPos energyGate, BlockPos fluidGate);
    /**
     * Loader item transfer on a reactor stabilizer holding exactly one large chaos fragment of chaos: an aborted extraction
     * must leave the core's chaos unchanged, a committed one must take the fragment out.
     */
    protected abstract void checkNativeReactorPort(ServerLevel level, BlockPos stabilizer, java.util.function.DoubleSupplier chaos);
    /**
     * Loader item transfer on a fusion injector holding 64 iron ingots in single item mode: aborted and committed
     * transfers must not destroy any of them, and nothing may be added.
     */
    protected abstract void checkNativeInjectorPort(ServerLevel level, BlockPos injector);
    private int checks;
    protected void require(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
    public int run(ServerLevel level) {
        checks = 0;
        checkConfig();
        ClassicFeatureChecks.run(level, this::require);
        if (DraconicNext.config().tweaks().pack().hardMode()) System.out.println("Hard mode: classic feature checks done, " + checks);
        checkFusion(level);
        checkRelay(level);
        checkGenerator(level);
        checkOres(level);
        checkMaterialTags();
        checkChaosWorldgen(level);
        checkRedstone(level);
        checkPortableEnergy(level);
        checkGear(level);
        checkNetheriteTier(level);
        checkBows(level);
        checkArrowFromInsideHitbox(level);
        checkPylonLens(level);
        checkSpearsAndMace(level);
        checkMenus(level);
        checkDirectCrystals(level);
        checkEnergyCores(level);
        checkEnergyCoreBuilds(level);
        checkLargeStabilizers(level);
        checkCreativeEnergy(level);
        checkParticleGenerator(level);
        checkUtilityItems(level);
        checkTransport(level);
        checkGuardianRecords(level);
        checkGuardianAegis(level);
        checkGuardianLeash(level);
        checkDisenchanter(level);
        checkGrinder(level);
        checkDraconiumChest(level);
        checkDraconiumChestSharedGrid(level);
        checkSpawnerAnchor(level);
        checkEntityDetector(level);
        checkFlowGates(level);
        checkReactorPersistence(level);
        checkReactorPriming(level, 5);
        checkReactorPriming(level, 10);
        checkReactorPriming(level, 15);
        checkReactorItemPort(level);
        checkReactorDetonationReload(level);
        BlastScarChecks.run(level, this::require);
        GearAuditChecks.run(level, this::require);
        return checks;
    }
    /** Reactor core saves round-trip, schema 1 saves load as an offline core with fuel, and legacy comparator names map. */
    private void checkReactorPersistence(ServerLevel level) {
        BlockPos pos = new BlockPos(-96, 220, -96), stabilizerPos = pos.east(5);
        level.setBlock(pos, DraconicNext.content().blocks.get("reactor_core").get().defaultBlockState(), 3);
        var core = (net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity) level.getBlockEntity(pos);
        core.controller().setFuel(2592, 144);
        core.controller().setDrive(1.25);
        var current = core.controller().snapshot();
        var restored = (net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity) BlockEntity.loadStatic(pos, core.getBlockState(),
                core.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
        require(restored != null && restored.controller().snapshot().equals(current), "Reactor state must survive world reload");
        var legacy = core.saveWithFullMetadata(level.registryAccess());
        for (String key : new String[]{"fuel", "chaos", "flux", "drive", "stress", "containment", "max_containment", "reservoir", "max_reservoir"}) legacy.remove(key);
        legacy.putInt("schema", 1); legacy.putString("phase", "RUNNING"); legacy.putBoolean("structure_valid", false); legacy.putBoolean("fail_safe", true);
        legacy.putDouble("reactable_fuel", 3000); legacy.putDouble("converted_fuel", 500); legacy.putDouble("temperature", 6500);
        legacy.putDouble("shield", 1000); legacy.putDouble("max_shield", 2000); legacy.putLong("saturation", 10); legacy.putLong("max_saturation", 20);
        var migrated = (net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity) BlockEntity.loadStatic(pos, core.getBlockState(), legacy, level.registryAccess());
        var state = migrated == null ? null : migrated.controller().snapshot();
        require(state != null && state.schema() == net.solarspire.draconicnext.api.reactor.ReactorState.SCHEMA
                && state.phase() == net.solarspire.draconicnext.api.reactor.ReactorPhase.INVALID && state.fuel() == 3000 && state.chaos() == 500
                && state.failSafe() && state.temperature() == net.solarspire.draconicnext.api.reactor.ReactorState.AMBIENT && state.containment() == 0,
                "Schema 1 reactor saves must load offline with their fuel");
        level.setBlock(stabilizerPos, DraconicNext.content().blocks.get("reactor_stabilizer").get().defaultBlockState(), 3);
        var stabilizer = level.getBlockEntity(stabilizerPos);
        var stabilizerTag = stabilizer.saveWithFullMetadata(level.registryAccess());
        stabilizerTag.putString("signal", "SAT_INV");
        var loaded = (net.solarspire.draconicnext.common.reactor.ReactorComponentBlockEntity) BlockEntity.loadStatic(stabilizerPos, stabilizer.getBlockState(),
                stabilizerTag, level.registryAccess());
        require(loaded != null && loaded.signal() == net.solarspire.draconicnext.api.reactor.ReactorSignal.RESERVOIR_INV, "Legacy comparator modes must map forward");
        level.setBlock(stabilizerPos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }
    /**
     * A formed reactor primed with a creative source under its injector must charge its field and heat up.
     * {@code injectorDistance} is how far below the core the injector sits.
     */
    private void checkReactorPriming(ServerLevel level, int injectorDistance) {
        BlockPos core = new BlockPos(-160 - injectorDistance * 40, 260, -160);
        for (BlockPos clear : BlockPos.betweenClosed(core.offset(-8, -injectorDistance - 2, -8), core.offset(8, 8, 8))) {
            if (!level.getBlockState(clear).isAir()) level.setBlock(clear, Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        var blocks = DraconicNext.content().blocks;
        level.setBlock(core, blocks.get("reactor_core").get().defaultBlockState(), 3);
        var reactor = (net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity) level.getBlockEntity(core);
        reactor.controller().setFuel(15552, 0);
        BlockPos injector = core.below(injectorDistance);
        level.setBlock(injector.below(), blocks.get("creative_rf_source").get().defaultBlockState(), 3);
        level.setBlock(injector, blocks.get("reactor_injector").get().defaultBlockState()
                .setValue(net.solarspire.draconicnext.common.reactor.ReactorComponentBlock.FACING, Direction.UP), 3);
        ((net.solarspire.draconicnext.common.reactor.ReactorComponentBlockEntity) level.getBlockEntity(injector)).pokeCore();
        for (Direction side : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            BlockPos at = core.relative(side, 5);
            level.setBlock(at, blocks.get("reactor_stabilizer").get().defaultBlockState()
                    .setValue(net.solarspire.draconicnext.common.reactor.ReactorComponentBlock.FACING, side.getOpposite()), 3);
            ((net.solarspire.draconicnext.common.reactor.ReactorComponentBlockEntity) level.getBlockEntity(at)).pokeCore();
        }
        var injectorEntity = (net.solarspire.draconicnext.common.reactor.ReactorComponentBlockEntity) level.getBlockEntity(injector);
        require(reactor.structureValid(), "Reactor with four stabilizers must form");
        require(reactor.charge(), "Fuelled reactor must prime");
        var creative = (net.solarspire.draconicnext.common.block.CreativeEnergyBlockEntity) level.getBlockEntity(injector.below());
        for (int tick = 0; tick < 400; tick++) {
            net.solarspire.draconicnext.common.block.CreativeEnergyBlockEntity.tick(level, injector.below(), creative.getBlockState(), creative);
            net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity.tick(level, core, reactor.getBlockState(), reactor);
        }
        var state = reactor.controller().snapshot();
        require(state.containment() > state.maxContainment() * 0.5 && state.temperature() > 500,
                "Primed reactor at injector distance " + injectorDistance + " must charge and heat: bound=" + injectorEntity.bound()
                        + " field=" + Math.round(state.containment()) + "/" + Math.round(state.maxContainment()) + " heat=" + Math.round(state.temperature()));
        for (BlockPos clear : BlockPos.betweenClosed(core.offset(-8, -injectorDistance - 2, -8), core.offset(8, 8, 8))) {
            if (!level.getBlockState(clear).isAir()) level.setBlock(clear, Blocks.AIR.defaultBlockState(), 2 | 16);
        }
    }
    /** Stabilizers as the reactor's item port: chaos fragments out (live view of the core), awakened draconium in. */
    private void checkReactorItemPort(ServerLevel level) {
        BlockPos core = new BlockPos(-160, 260, -480);
        for (BlockPos clear : BlockPos.betweenClosed(core.offset(-8, -8, -8), core.offset(8, 8, 8))) {
            if (!level.getBlockState(clear).isAir()) level.setBlock(clear, Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        var blocks = DraconicNext.content().blocks;
        var items = DraconicNext.content().items;
        level.setBlock(core, blocks.get("reactor_core").get().defaultBlockState(), 3);
        var reactor = (net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity) level.getBlockEntity(core);
        BlockPos injector = core.below(5);
        level.setBlock(injector, blocks.get("reactor_injector").get().defaultBlockState()
                .setValue(net.solarspire.draconicnext.common.reactor.ReactorComponentBlock.FACING, Direction.UP), 3);
        ((net.solarspire.draconicnext.common.reactor.ReactorComponentBlockEntity) level.getBlockEntity(injector)).pokeCore();
        for (Direction side : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            BlockPos at = core.relative(side, 5);
            level.setBlock(at, blocks.get("reactor_stabilizer").get().defaultBlockState()
                    .setValue(net.solarspire.draconicnext.common.reactor.ReactorComponentBlock.FACING, side.getOpposite()), 3);
            ((net.solarspire.draconicnext.common.reactor.ReactorComponentBlockEntity) level.getBlockEntity(at)).pokeCore();
        }
        require(reactor.structureValid(), "Item port reactor must form");
        BlockPos stabilizerPos = core.relative(Direction.NORTH, 5);
        var port = (net.solarspire.draconicnext.common.reactor.ReactorComponentBlockEntity) level.getBlockEntity(stabilizerPos);
        var injectorPort = (net.solarspire.draconicnext.common.reactor.ReactorComponentBlockEntity) level.getBlockEntity(injector);
        java.util.function.DoubleSupplier chaos = () -> reactor.controller().snapshot().chaos();
        net.minecraft.world.item.Item large = items.get("chaos_fragment_large").get(), medium = items.get("chaos_fragment_medium").get(), small = items.get("chaos_fragment_small").get();
        // 1 large + 2 medium + 3 small fragments of chaos.
        reactor.controller().setFuel(4 * 1296, 1296 + 2 * 144 + 3 * 16);
        require(port.getSlotsForFace(Direction.UP).length == 4 && injectorPort.getSlotsForFace(Direction.UP).length == 0, "Stabilizers are item ports, injectors are not");
        require(port.getItem(1).is(large) && port.getItem(1).getCount() == 1 && port.getItem(2).is(medium) && port.getItem(2).getCount() == 2
                && port.getItem(3).is(small) && port.getItem(3).getCount() == 3, "Chaos shows as large, medium and small fragments");
        require(port.canTakeItemThroughFace(1, port.getItem(1), Direction.UP) && !port.canTakeItemThroughFace(0, ItemStack.EMPTY, Direction.UP),
                "Only chaos slots can be pulled");
        ItemStack took = port.removeItem(1, 1);
        require(took.is(large) && took.getCount() == 1 && Math.abs(chaos.getAsDouble() - (2 * 144 + 3 * 16)) < 1e-9 && port.getItem(1).isEmpty(),
                "Pulling a large fragment takes its chaos out of the core");
        // A hopper that cannot move what it took puts the count back on the live stack.
        ItemStack live = port.getItem(2);
        int before = live.getCount();
        require(port.removeItem(2, 1).is(medium) && live.getCount() == before - 1, "Pulling edits the live stack in place");
        live.setCount(before);
        require(port.getItem(2).getCount() == before && Math.abs(chaos.getAsDouble() - (2 * 144 + 3 * 16)) < 1e-9, "A put-back fragment returns its chaos");
        port.setItem(3, ItemStack.EMPTY);
        require(port.getItem(3).isEmpty() && Math.abs(chaos.getAsDouble() - 2 * 144) < 1e-9, "Emptying a chaos slot takes all of it");
        // Fuel goes in through slot 0 and into the core as far as it fits.
        require(port.canPlaceItemThroughFace(0, new ItemStack(items.get("draconic_ingot").get()), Direction.UP)
                && !port.canPlaceItemThroughFace(0, new ItemStack(medium), Direction.UP)
                && !port.canPlaceItemThroughFace(1, new ItemStack(items.get("draconic_ingot").get()), Direction.UP)
                && !injectorPort.canPlaceItem(0, new ItemStack(items.get("draconic_ingot").get())), "Only awakened draconium goes into slot 0 of a stabilizer");
        port.setItem(0, new ItemStack(items.get("draconic_block").get(), 64));
        double fuelBefore = reactor.controller().snapshot().fuel();
        int fits = (int) ((net.solarspire.draconicnext.api.reactor.ReactorController.FUEL_CAPACITY - fuelBefore - chaos.getAsDouble()) / 1296);
        net.solarspire.draconicnext.common.reactor.ReactorComponentBlockEntity.tick(level, stabilizerPos, port.getBlockState(), port);
        require(Math.abs(reactor.controller().snapshot().fuel() - (fuelBefore + fits * 1296D)) < 1e-9 && port.getItem(0).getCount() == 64 - fits && fits > 0,
                "Waiting blocks move into the core up to the installed limit");
        // A hopper's put-back reaches a core that fuel filled up in the meantime.
        var limit = net.solarspire.draconicnext.api.reactor.ReactorController.FUEL_CAPACITY;
        reactor.controller().setFuel(limit - 16, 16);
        ItemStack lastSmall = port.getItem(3);
        require(port.removeItem(3, 1).is(small) && reactor.controller().exchange(16, 0), "A pull makes room that fuel takes");
        lastSmall.setCount(1);
        require(port.getItem(3).getCount() == 1 && Math.abs(chaos.getAsDouble() - 16) < 1e-9, "A put-back into a full core is never lost");
        // A failed core offers no chaos (it refuses every exchange).
        reactor.controller().setFuel(4 * 1296, 1296);
        var cold = reactor.controller().snapshot();
        reactor.controller().restore(new net.solarspire.draconicnext.api.reactor.ReactorState(cold.schema(),
                net.solarspire.draconicnext.api.reactor.ReactorPhase.BEYOND_HOPE, cold.structureValid(), cold.failSafe(), cold.fuel(), cold.chaos(),
                cold.temperature(), cold.flux(), cold.drive(), cold.stress(), cold.containment(), cold.maxContainment(), cold.reservoir(), cold.maxReservoir()));
        require(port.getItem(1).isEmpty() && port.removeItem(1, 1).isEmpty() && Math.abs(chaos.getAsDouble() - 1296) < 1e-9, "A failed core offers no chaos");
        reactor.controller().restore(cold);
        // Native loader transfer: aborted pulls give the chaos back.
        reactor.controller().setFuel(4 * 1296, 1296);
        checkNativeReactorPort(level, stabilizerPos, chaos);
        // Breaking a stabilizer drops only the waiting fuel, never the chaos view (no duplication).
        reactor.controller().setFuel(4 * 1296, 1296);
        int waiting = port.getItem(0).getCount();
        // A hopper put-back still pending when the stabilizer breaks reaches the core first.
        ItemStack lastLarge = port.getItem(1);
        require(port.removeItem(1, 1).is(large), "The large fragment is pulled");
        lastLarge.setCount(1);
        // Items left by an earlier run of the persistent test world must not count.
        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(stabilizerPos).inflate(3))
                .forEach(net.minecraft.world.entity.Entity::discard);
        level.destroyBlock(stabilizerPos, true);
        var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(stabilizerPos).inflate(3));
        require(drops.stream().noneMatch(e -> e.getItem().is(large) || e.getItem().is(medium) || e.getItem().is(small))
                && drops.stream().filter(e -> e.getItem().is(items.get("draconic_block").get())).mapToInt(e -> e.getItem().getCount()).sum() == waiting
                && Math.abs(chaos.getAsDouble() - 1296) < 1e-9, "A broken stabilizer drops its waiting fuel only: waiting=" + waiting + " chaos=" + chaos.getAsDouble()
                + " drops=" + drops.stream().map(e -> e.getItem().toString()).toList());
        drops.forEach(net.minecraft.world.entity.Entity::discard);
        for (BlockPos clear : BlockPos.betweenClosed(core.offset(-8, -8, -8), core.offset(8, 8, 8))) {
            if (!level.getBlockState(clear).isAir()) level.setBlock(clear, Blocks.AIR.defaultBlockState(), 2 | 16);
        }
    }
    public static void preparePlayerFlowGate(net.minecraft.server.level.ServerPlayer player, boolean fluid) {
        var server = player.level().getServer();
        int x = fluid ? 8 : 0;
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tp @a " + (x + .5) + " 260 2.5");
        var gate = (FlowGateBlockEntity) player.level().getBlockEntity(new BlockPos(x, 260, 0));
        gate.configure(9_000_000_000L, Long.MAX_VALUE);
        net.solarspire.draconicnext.common.menu.MachineMenu.open(player, gate,
                fluid ? net.solarspire.draconicnext.common.menu.MachineMenu.Kind.FLUID_GATE : net.solarspire.draconicnext.common.menu.MachineMenu.Kind.FLUX_GATE);
    }
    public static boolean playerFlowGatePassed(net.minecraft.server.level.ServerPlayer player, boolean fluid) {
        var gate = (FlowGateBlockEntity) player.level().getBlockEntity(new BlockPos(fluid ? 8 : 0, 260, 0));
        return gate.controller().low() == 1234 && gate.controller().high() == 9_000_000_001L;
    }
    private void checkConfig() {
        var defaults = net.solarspire.draconicnext.common.config.DEConfig.DEFAULTS;
        require(net.solarspire.draconicnext.common.config.DEConfig.parse("{}").equals(defaults), "Empty configuration must use legacy defaults");
        var partial = net.solarspire.draconicnext.common.config.DEConfig.parse("{\"tweaks\":{\"grinderEnergyPerHeart\":5,\"futureKey\":1}}");
        require(partial.tweaks().grinderEnergyPerHeart() == 5 && partial.tweaks().reactorOutputMultiplier() == 1, "Partial configuration must keep defaults and ignore unknown keys");
        require(defaults.tweaks().reactorCollapseSkyRadius() == 10_000
                && net.solarspire.draconicnext.common.config.DEConfig.parse("{\"tweaks\":{\"reactorCollapseSkyRadius\":0}}").tweaks().reactorCollapseSkyRadius() == 0,
                "The reactor collapse sky radius must default to 10000 blocks and accept 0");
        require(net.solarspire.draconicnext.common.config.DEConfig.parse(net.solarspire.draconicnext.common.config.DEConfig.write(partial)).equals(partial), "Written configuration must round-trip");
        for (String invalid : new String[]{"{", "{\"tweaks\":{\"grinderEnergyPerHeart\":-1}}", "{\"tweaks\":{\"reactorExplosionScale\":11}}", "{\"tweaks\":{\"reactorOutputMultiplier\":\"x\"}}"}) {
            boolean rejected = false;
            try { net.solarspire.draconicnext.common.config.DEConfig.parse(invalid); } catch (IllegalArgumentException expected) { rejected = true; }
            require(rejected, "Invalid configuration must be rejected: " + invalid);
        }
        require(DraconicNext.config() != null, "Bootstrap must publish a configuration snapshot");
    }
    private void checkFlowGates(ServerLevel level) {
        var content = DraconicNext.content();
        var pos = new BlockPos(0, 260, 0); var targetPos = pos.east();
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(pos, content.blocks.get("flux_gate").get().defaultBlockState().setValue(FlowGateBlock.FACING, Direction.EAST), 3);
        level.setBlock(targetPos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(targetPos, content.blocks.get("energy_infuser").get().defaultBlockState(), 3);
        var gate = (FlowGateBlockEntity) level.getBlockEntity(pos); var target = (EnergyInfuserBlockEntity) level.getBlockEntity(targetPos);
        gate.configure(1000, 4000);
        require(energy(level, pos, Direction.NORTH) == null && energy(level, pos, Direction.EAST).insert(1000, true) == 0, "Flux gate must accept only through rear face");
        var handler = energy(level, pos, Direction.WEST);
        var before = gate.controller().snapshotBudget();
        require(handler.insert(2000, false) == 1000 && target.energy().amount() == 0 && gate.controller().snapshotBudget().equals(before), "Aborted native flux transaction must roll back target energy and tick budget");
        require(handler.insert(700, true) == 700 && handler.insert(700, true) == 300 && handler.insert(1, true) == 0,
                "Repeated flux insertions must share one tick budget");
        require(target.energy().amount() == 1000, "Flux gate must forward exactly its committed rate");
        level.setBlock(pos.above(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        long now = level.getGameTime();
        require(gate.signal() == 15 && handler.insert(9000, true) == 0 && target.energy().amount() == 1000, "A rising signal must not raise the limit within the same tick");
        require(gate.controller().available(now + 1, 15, 9000, 1) == 1401 && gate.controller().available(now + 11, 15, 9000, 1) == 4000,
                "Soft start must rise by a tenth of the target per tick and settle on the target");
        level.setBlock(pos.above(), Blocks.AIR.defaultBlockState(), 3);
        require(gate.controller().available(now + 1, 0, 9000, 1) == 1000, "Flux tick budget must reset next tick");
        require(gate.configure(1000, 4000, net.solarspire.draconicnext.api.machine.FlowGateController.Response.SWITCH)
                && gate.controller().target(1) == 4000 && gate.controller().target(0) == 1000, "Switch response must jump to the high rate at any signal");
        require(gate.configure(1000, 4000, net.solarspire.draconicnext.api.machine.FlowGateController.Response.INVERTED)
                && gate.controller().target(0) == 4000 && gate.controller().target(15) == 1000, "Inverted response must mirror the curve");
        var restored = (FlowGateBlockEntity) BlockEntity.loadStatic(pos, gate.getBlockState(), gate.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
        require(restored.controller().low() == 1000 && restored.controller().high() == 4000
                && restored.controller().response() == net.solarspire.draconicnext.api.machine.FlowGateController.Response.INVERTED, "Flow rates and response must survive NBT reload");
        gate.configure(1000, 4000, net.solarspire.draconicnext.api.machine.FlowGateController.Response.SMOOTH);
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DEFlowCheck"), net.minecraft.server.level.ClientInformation.createDefault());
        player.setPos(.5, 260, 2.5);
        var menu = net.solarspire.draconicnext.common.menu.MachineMenu.forMachine(net.solarspire.draconicnext.common.menu.MachineMenu.Kind.FLUX_GATE, 1, player.getInventory(), gate);
        player.containerMenu = menu;
        require(menu.configureFlow(player, 9_000_000_000L, Long.MAX_VALUE) && menu.energy() == 9_000_000_000L && menu.capacity() == Long.MAX_VALUE, "Flow menu must preserve full signed-long rate values");
        require(!menu.configureFlow(player, -1, 2), "Flow menu must reject negative rates");
        var loot = net.minecraft.world.level.block.Block.getDrops(gate.getBlockState(), level, pos, gate);
        var settings = loot.getFirst().get(content.flowSettings.get());
        require(settings != null && settings.low() == 9_000_000_000L && settings.high() == Long.MAX_VALUE
                && settings.response() == net.solarspire.draconicnext.api.machine.FlowGateController.Response.SMOOTH, "Gate drops must preserve user-configured rates and response");
        player.setPos(100, 260, 100);
        require(!menu.configureFlow(player, 1, 1), "Remote flow configuration must be rejected");
        // Two neighboring gates pointing at each other must terminate all queries and insertions.
        level.setBlock(targetPos, content.blocks.get("flux_gate").get().defaultBlockState().setValue(FlowGateBlock.FACING, Direction.WEST), 3);
        ((FlowGateBlockEntity) level.getBlockEntity(targetPos)).configure(1000, 1000);
        require(energy(level, pos, Direction.WEST).insert(10, true) == 0, "Cyclic flux gates must terminate without recursion or fabricated energy");
        level.setBlock(targetPos, content.blocks.get("energy_infuser").get().defaultBlockState(), 3);
        var fluidPos = new BlockPos(8, 260, 0); var cauldronPos = fluidPos.east();
        level.setBlock(fluidPos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(fluidPos, content.blocks.get("fluid_gate").get().defaultBlockState().setValue(FlowGateBlock.FACING, Direction.EAST), 3);
        level.setBlock(cauldronPos, Blocks.CAULDRON.defaultBlockState(), 3);
        var fluidGate = (FlowGateBlockEntity) level.getBlockEntity(fluidPos); fluidGate.configure(1000, 2000);
        require(fluid(level, fluidPos, Direction.EAST) == null && fluid(level, fluidPos, Direction.NORTH) == null, "Fluid gate must expose only input face");
        var fluidHandler = fluid(level, fluidPos, Direction.WEST);
        var fluidBefore = fluidGate.controller().snapshotBudget();
        require(fluidHandler != null && fluidHandler.insert(2000, false) == 1000 && level.getBlockState(cauldronPos).is(Blocks.CAULDRON)
                && fluidGate.controller().snapshotBudget().equals(fluidBefore), "Aborted fluid transfer must restore native cauldron and gate budget");
        require(fluidHandler.insert(2000, true) == 1000 && level.getBlockState(cauldronPos).is(Blocks.WATER_CAULDRON), "Fluid gate must forward one native bucket using millibucket rate");
        level.setBlock(cauldronPos, Blocks.CAULDRON.defaultBlockState(), 3);
        require(fluidHandler.insert(1000, true) == 0 && level.getBlockState(cauldronPos).is(Blocks.CAULDRON), "Fluid gate must enforce rate across multiple transfers in same tick");
        checkNativeGateTransactions(level, pos, fluidPos);
    }
    public static void preparePlayerGrinder(net.minecraft.server.level.ServerPlayer player) {
        var server = player.level().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tp @a 0.5 250 2.5");
        net.solarspire.draconicnext.common.menu.MachineMenu.open(player, (GrinderBlockEntity) player.level().getBlockEntity(new BlockPos(0, 250, 0)),
                net.solarspire.draconicnext.common.menu.MachineMenu.Kind.GRINDER);
    }
    private void checkGrinder(ServerLevel level) {
        var content = DraconicNext.content();
        var pos = new BlockPos(0, 250, 0);
        var chunk = new net.minecraft.world.level.ChunkPos(0, 0);
        var loaded = level.getChunkSource().addTicketAndLoadWithRadius(net.minecraft.server.level.TicketType.FORCED, chunk, 2);
        level.getServer().managedBlock(loaded::isDone); loaded.join(); level.waitForEntities(chunk, 2);
        try {
            var fixture = new net.minecraft.world.phys.AABB(-12, 246, -12, 12, 255, 12);
            for (var entity : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, fixture))
                if (!(entity instanceof net.minecraft.world.entity.player.Player)) entity.discard();
            for (var entity : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, fixture)) entity.discard();
            for (Direction face : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
                // XP gathered by the previous facing (and earlier runs) still sits on the machine.
                for (var stale : level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, fixture)) stale.discard();
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(pos, content.blocks.get("grinder").get().defaultBlockState().setValue(GrinderBlock.FACING, face), 3);
                var machine = (GrinderBlockEntity) level.getBlockEntity(pos);
                var box = machine.killBox();
                var center = net.minecraft.world.phys.Vec3.atCenterOf(pos.relative(face, 4));
                require(box.contains(center) && !box.contains(net.minecraft.world.phys.Vec3.atCenterOf(pos)) && !box.contains(net.minecraft.world.phys.Vec3.atCenterOf(pos.relative(face.getOpposite())))
                        && box.getXsize() * box.getYsize() * box.getZsize() == 9 * 5 * 8, "Grinder facing must select its 9x5x8 work area entirely in front");
                var target = net.minecraft.world.entity.EntityTypes.COW.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                target.setPos(center); target.setNoAi(true); target.setNoGravity(true); level.addFreshEntity(target);
                var immune = net.minecraft.world.entity.EntityTypes.COW.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                immune.setPos(center.add(1, 0, 0)); immune.setNoAi(true); immune.setInvulnerable(true); level.addFreshEntity(immune);
                var behind = net.minecraft.world.entity.EntityTypes.COW.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                behind.setPos(net.minecraft.world.phys.Vec3.atCenterOf(pos.relative(face.getOpposite(), 4))); behind.setNoAi(true); level.addFreshEntity(behind);
                var orb = new net.minecraft.world.entity.ExperienceOrb(level, center.x, center.y, center.z, 5); level.addFreshEntity(orb);
                var fake = DraconicNext.platform().grinderPlayer(level);
                var otherLevel = level.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
                require(fake != DraconicNext.platform().grinderPlayer(otherLevel) && fake.level() == level, "Native grinder fake players must be scoped to their dimension");
                long receive = machine.inputEnergy().limits().receive();
                require(energy(level, pos, Direction.UP).insert(receive * 2, false) == receive && machine.energy().amount() == 0, "Grinder input simulation must retain charge");
                require(energy(level, pos, Direction.DOWN).insert(receive * 2, true) == receive, "Grinder native input must enforce receive rate");
                require(machine.inputEnergy().extract(1, false) == 0, "Grinder external port cannot extract charge");
                GrinderBlockEntity.tick(level, pos, machine.getBlockState(), machine);
                require(!target.isAlive() && target.getLastHurtByPlayer() == fake && target.getLastDamageSource().getEntity() == fake,
                        "Native grinder damage must kill and preserve player loot attribution");
                require(immune.isAlive() && behind.isAlive(), "Grinder must protect invulnerable entities and entities behind machine");
                require(machine.energy().amount() == receive - machine.controller().strikeCost(10) && machine.lastKills() == 1, "Grinder cow kill must cost its strike price");
                var gathered = level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, new net.minecraft.world.phys.AABB(pos).inflate(2.5));
                // Vanilla merges equal orbs into one entity with a count, so weigh each orb by it.
                int gatheredXp = gathered.stream().mapToInt(gatheredOrb -> gatheredOrb.getValue()
                        * Math.max(1, ((net.solarspire.draconicnext.common.machines.mixin.ExperienceOrbCountAccessor) (Object) gatheredOrb).de$getCount())).sum();
                require(orb.isRemoved() && gatheredXp == 5,
                        "Grinder sweep must gather work-area XP onto the machine (orb removed " + orb.isRemoved() + ", gathered " + gatheredXp
                                + " in " + gathered.size() + " orbs, facing " + face + ")");
                require(level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, fixture).stream().anyMatch(drop -> drop.getItem().is(Items.BEEF)), "Grinder must use native mob loot table");
                GrinderBlockEntity.tick(level, pos, machine.getBlockState(), machine);
                require(machine.energy().amount() == receive - machine.controller().strikeCost(10), "Grinder must rest between sweeps");
                target.discard(); immune.discard(); behind.discard();
                level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, fixture).forEach(net.minecraft.world.entity.Entity::discard);
            }
            var machine = (GrinderBlockEntity) level.getBlockEntity(pos);
            var capacitor = (net.solarspire.draconicnext.common.item.CapacitorItem) content.items.get("wyvern_capacitor").get();
            var charged = new ItemStack(capacitor); var store = capacitor.energy(charged);
            store.restore(new net.solarspire.draconicnext.api.energy.EnergyState(100_000, store.limits()));
            require(machine.canPlaceItem(0, charged) && !machine.canPlaceItem(0, new ItemStack(Items.DIAMOND)), "Grinder accepts energy items only");
            machine.setItem(0, charged);
            level.setBlock(pos.above(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
            long before = machine.energy().amount();
            var protectedMob = net.minecraft.world.entity.EntityTypes.COW.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            protectedMob.setPos(net.minecraft.world.phys.Vec3.atCenterOf(pos.relative(Direction.WEST, 4))); protectedMob.setNoAi(true); level.addFreshEntity(protectedMob);
            GrinderBlockEntity.tick(level, pos, machine.getBlockState(), machine);
            require(protectedMob.isAlive() && !machine.active() && !machine.getBlockState().getValue(GrinderBlock.ACTIVE), "Redstone must suppress grinder damage and active state");
            long drained = machine.inputEnergy().limits().receive();
            require(machine.energy().amount() == before + drained && capacitor.energy(machine.getItem(0)).amount() == 100_000 - drained, "Grinder must atomically discharge native energy item even while redstone disabled");
            var restored = (GrinderBlockEntity) BlockEntity.loadStatic(pos, machine.getBlockState(), machine.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
            require(restored.energy().amount() == machine.energy().amount() && capacitor.energy(restored.getItem(0)).amount() == 100_000 - drained, "Grinder inventory and energy must survive NBT reload");
            var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DEGrinderCheck"), net.minecraft.server.level.ClientInformation.createDefault());
            player.setPos(.5, 250, 2.5);
            var menu = net.solarspire.draconicnext.common.menu.MachineMenu.forMachine(net.solarspire.draconicnext.common.menu.MachineMenu.Kind.GRINDER, 1, player.getInventory(), machine);
            require(menu.energy() == machine.energy().amount() && menu.capacity() == machine.energy().limits().capacity() && !menu.active(), "Grinder native menu must expose energy and redstone state");
            protectedMob.discard(); level.setBlock(pos.above(), Blocks.AIR.defaultBlockState(), 3); machine.setItem(0, ItemStack.EMPTY);
        } finally { level.getChunkSource().removeTicketWithRadius(net.minecraft.server.level.TicketType.FORCED, chunk, 2); }
    }
    /** Health left after the client dislocator check: a ten-block jump costs one charge and one health of strain. */
    public static final float DISLOCATOR_HEALTH = 19;
    /** Prepare a real connected player for the native client use-item packet check. */
    public static void preparePlayerDislocator(net.minecraft.server.level.ServerPlayer player) {
        var server = player.level().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tp @a 0.5 230 0.5");
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        player.setHealth(20); player.setNoGravity(true);
        player.getFoodData().setFoodLevel(17); player.getFoodData().setSaturation(0);
        var stack = new ItemStack(DraconicNext.content().items.get("dislocator").get());
        stack.set(DraconicNext.content().dislocatorDestination.get(),
                new net.solarspire.draconicnext.common.item.DislocatorDestination(player.level().dimension(), .5, 220, .5, 0, 0));
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
        player.inventoryMenu.broadcastChanges();
    }
    public static boolean playerDislocatorPassed(net.minecraft.server.level.ServerPlayer player) {
        return Math.abs(player.getY() - 220) < .01 && player.getHealth() == DISLOCATOR_HEALTH
                && player.getMainHandItem().getDamageValue() == 1;
    }
    public static void preparePlayerPedestal(net.minecraft.server.level.ServerPlayer player) {
        var level = player.level();
        var pos = new BlockPos(0, 219, 3);
        level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(pos, DraconicNext.content().blocks.get("dislocator_pedestal").get().defaultBlockState(), 3);
        var pedestal = (DislocatorPedestalBlockEntity) level.getBlockEntity(pos);
        var stack = new ItemStack(DraconicNext.content().items.get("dislocator").get());
        stack.set(DraconicNext.content().dislocatorDestination.get(),
                new net.solarspire.draconicnext.common.item.DislocatorDestination(level.dimension(), 10.5, 220, .5, 0, 0));
        pedestal.setItem(0, stack);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY); player.inventoryMenu.broadcastChanges();
    }
    public static boolean playerPedestalPassed(net.minecraft.server.level.ServerPlayer player) {
        var pedestal = (DislocatorPedestalBlockEntity) player.level().getBlockEntity(new BlockPos(0, 219, 3));
        // Pedestal travel spends one charge of the resting dislocator and no health.
        return Math.abs(player.getX() - 10.5) < .01 && player.getHealth() == DISLOCATOR_HEALTH && pedestal.getItem(0).getDamageValue() == 1;
    }
    public static void preparePlayerDisenchanter(net.minecraft.server.level.ServerPlayer player) {
        var server = player.level().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tp @a 0.5 240 2.5");
        player.giveExperienceLevels(30 - player.experienceLevel);
        net.solarspire.draconicnext.common.menu.MachineMenu.open(player, (DisenchanterBlockEntity) player.level().getBlockEntity(new BlockPos(0, 240, 0)),
                net.solarspire.draconicnext.common.menu.MachineMenu.Kind.DISENCHANTER);
    }
    public static boolean playerDisenchanterPassed(net.minecraft.server.level.ServerPlayer player) {
        var machine = (DisenchanterBlockEntity) player.level().getBlockEntity(new BlockPos(0, 240, 0));
        var sharpness = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS);
        int cost = DisenchanterBlockEntity.cost(sharpness, 3, DraconicNext.config().tweaks().disenchanterCostMultiplier());
        return player.experienceLevel == 30 - cost && machine.getItem(0).getEnchantments().isEmpty() && machine.getItem(1).isEmpty()
                && machine.getItem(2).getOrDefault(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS, net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY).getLevel(sharpness) == 3;
    }
    /** The recipe viewer payload (docs/next/fusion.md section 12) carries every loaded fusion recipe intact. */
    private void checkFusionRecipeSync(ServerLevel level) {
        var type = DraconicNext.content().fusionType.get();
        List<net.minecraft.world.item.crafting.RecipeHolder<net.solarspire.draconicnext.common.recipe.FusionRecipe>> loaded = new java.util.ArrayList<>();
        for (var holder : level.recipeAccess().getRecipes()) {
            if (holder.value().getType() == type && holder.value() instanceof net.solarspire.draconicnext.common.recipe.FusionRecipe recipe) {
                loaded.add(new net.minecraft.world.item.crafting.RecipeHolder<>(holder.id(), recipe));
            }
        }
        require(loaded.size() > 50, "Fusion recipes must be loaded for the recipe viewer sync, found " + loaded.size());
        var codec = net.solarspire.draconicnext.common.recipe.FusionRecipesPayload.STREAM_CODEC;
        // Datapack sync sends this payload before tags: every ingredient must travel as plain item IDs (a holder set
        // header of size + 1), never as a tag reference (header 0) the client could not resolve yet.
        for (var holder : loaded) {
            RegistryFriendlyByteBuf single = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            try {
                FusionRecipe.STREAM_CODEC.encode(single, holder.value());
                requireDirectItems(single, "catalyst of " + holder.id().identifier());
                single.readVarInt();
                int size = single.readVarInt();
                for (int slot = 0; slot < size; slot++) requireDirectItems(single, "ingredient " + slot + " of " + holder.id().identifier());
            } finally { single.release(); }
        }
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        try {
            codec.encode(buffer, new net.solarspire.draconicnext.common.recipe.FusionRecipesPayload(loaded));
            require(buffer.readableBytes() < 1 << 20, "Fusion recipe sync must fit one custom payload, was " + buffer.readableBytes() + " bytes");
            var decoded = codec.decode(buffer).recipes();
            require(decoded.size() == loaded.size() && buffer.readableBytes() == 0, "Fusion recipe sync must decode every recipe before client tags arrive");
            for (int i = 0; i < loaded.size(); i++) {
                var sent = loaded.get(i).value(); var received = decoded.get(i).value();
                require(decoded.get(i).id().equals(loaded.get(i).id()) && received.tier() == sent.tier() && received.energy() == sent.energy()
                        && received.ingredients().size() == sent.ingredients().size() && received.catalystCount() == sent.catalystCount()
                        && received.transform().equals(sent.transform()) && ItemStack.matches(received.result(), sent.result())
                        && received.catalyst().items().map(net.minecraft.core.Holder::value).toList().equals(sent.catalyst().items().map(net.minecraft.core.Holder::value).toList()),
                        "Fusion recipe sync must round-trip " + loaded.get(i).id().identifier());
                for (int slot = 0; slot < sent.ingredients().size(); slot++) {
                    require(received.ingredients().get(slot).items().map(net.minecraft.core.Holder::value).toList()
                                    .equals(sent.ingredients().get(slot).items().map(net.minecraft.core.Holder::value).toList()),
                            "Fusion recipe sync must preserve ingredient " + slot + " of " + loaded.get(i).id().identifier());
                }
            }
        } finally { buffer.release(); }
    }
    /** Reads one encoded holder set and requires the direct (item ID list) form. */
    private void requireDirectItems(RegistryFriendlyByteBuf buffer, String what) {
        int header = buffer.readVarInt();
        require(header > 0, "Fusion recipe sync must send resolved items, not a tag, for the " + what);
        for (int i = 1; i < header; i++) buffer.readVarInt();
    }
    private void checkFusion(ServerLevel level) {
        checkFusionRecipeSync(level);
        checkFusionGear(level);
        // docs/next/fusion.md; the test recipe needs 128 FE in total, so each of the two basic injectors holds 64.
        BlockPos corePos = new BlockPos(0, 80, 0), first = corePos.offset(4, 0, 0), second = corePos.offset(-4, 0, 0);
        // Reset only the dedicated test world's small machine layout before each run.
        for (BlockPos pos : BlockPos.betweenClosed(corePos.offset(-5, -1, -1), corePos.offset(5, 1, 1))) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(corePos, DraconicNext.content().blocks.get("fusion_crafting_core").get().defaultBlockState(), 3);
        level.setBlock(first, DraconicNext.content().blocks.get("fusion_crafting_injector_basic").get().defaultBlockState().setValue(FusionBlock.FACING, Direction.WEST), 3);
        level.setBlock(second, DraconicNext.content().blocks.get("fusion_crafting_injector_basic").get().defaultBlockState().setValue(FusionBlock.FACING, Direction.UP), 3);
        FusionCoreBlockEntity core = (FusionCoreBlockEntity) level.getBlockEntity(corePos);
        FusionInjectorBlockEntity a = (FusionInjectorBlockEntity) level.getBlockEntity(first), b = (FusionInjectorBlockEntity) level.getBlockEntity(second);
        core.setItem(0, new ItemStack(DraconicNext.content().items.get("draconic_core").get()));
        a.setItem(0, new ItemStack(Items.IRON_INGOT)); b.setItem(0, new ItemStack(Items.GOLD_INGOT));
        require(a.energy().insert(64, false) == 0, "Idle injector must reject energy");
        // Out of focus: an injector facing away from the core does not take part.
        require(!core.startCrafting() && core.comparatorOutput() == 0, "An injector facing away from the core must not participate");
        level.setBlock(second, level.getBlockState(second).setValue(FusionBlock.FACING, Direction.EAST), 3);
        b = (FusionInjectorBlockEntity) level.getBlockEntity(second);
        if (b.isEmpty()) b.setItem(0, new ItemStack(Items.GOLD_INGOT));
        require(core.comparatorOutput() == 1, "Comparator reports a startable craft");
        // Line of sight: a full block between injector and core hides it.
        level.setBlock(corePos.offset(2, 0, 0), Blocks.STONE.defaultBlockState(), 3);
        require(!core.startCrafting(), "A blocked line of sight must exclude the injector");
        level.setBlock(corePos.offset(2, 0, 0), Blocks.AIR.defaultBlockState(), 3);
        require(core.startCrafting(), "Data-pack fusion recipe must start with registered machines");
        require(core.phase() == FusionController.Phase.CHARGING, "A started craft charges first");
        // The client animation (docs/next/fusion.md section 11) reads phase, participants and plan from the update tag.
        require(core.participants().size() == 2 && new java.util.HashSet<>(core.participants()).equals(java.util.Set.of(first, second)),
                "Both focused injectors take part in the craft");
        var updateTag = core.getUpdateTag(level.registryAccess());
        updateTag.putString("id", net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(core.getType()).toString());
        var clientView = (FusionCoreBlockEntity) BlockEntity.loadStatic(corePos, core.getBlockState(), updateTag, level.registryAccess());
        require(clientView != null && clientView.clientPhase() == FusionController.Phase.CHARGING && clientView.participants().equals(core.participants())
                && clientView.plan() != null && clientView.plan().recipeTier() == core.plan().recipeTier()
                && clientView.plan().injectorTier() == core.plan().injectorTier(), "The update tag carries the phase, participants and plan the animation reads");
        // Vanilla's block event packet carries the id and value as unsigned bytes: the progress event must survive that.
        for (var phase : FusionController.Phase.values()) for (int permille : new int[]{-5, 0, 3, 500, 999, 1000, 1500}) {
            int[] event = FusionCoreBlockEntity.progressEvent(phase, permille);
            int[] decoded = FusionCoreBlockEntity.decodeProgress(event[0] & 0xFF, event[1] & 0xFF);
            require(event[0] == (event[0] & 0xFF) && event[1] == (event[1] & 0xFF) && decoded != null && decoded[0] == phase.ordinal()
                    && Math.abs(decoded[1] - Math.clamp(permille, 0, 1000)) < 4, "Fusion progress events survive byte packets (" + phase + " " + permille + ")");
        }
        require(FusionCoreBlockEntity.decodeProgress(FusionCoreBlockEntity.EVENT_COMPLETE, 1) == null
                && FusionCoreBlockEntity.decodeProgress(FusionCoreBlockEntity.EVENT_ABORT, 1) == null, "Completion and abort are not progress events");
        require(FusionCoreBlockEntity.fusingStage(0) == FusionCoreBlockEntity.STAGE_LIFT
                && FusionCoreBlockEntity.fusingStage(FusionCoreBlockEntity.LIFT_END) == FusionCoreBlockEntity.STAGE_ORBIT
                && FusionCoreBlockEntity.fusingStage(.5F) == FusionCoreBlockEntity.STAGE_ORBIT
                && FusionCoreBlockEntity.fusingStage(FusionCoreBlockEntity.CONVERGE_START) == FusionCoreBlockEntity.STAGE_CONVERGE
                && FusionCoreBlockEntity.fusingStage(1) == FusionCoreBlockEntity.STAGE_CONVERGE, "Fusing stages split at lift-off and convergence");
        require(a.ownerPhase() == FusionController.Phase.CHARGING && a.chargeFraction() == 0 && core.chargedInjectors() == 0,
                "Claimed injectors report the charging craft and an empty share");
        BlockPos competitorPos = corePos.offset(0, 0, 1);
        level.setBlock(competitorPos, DraconicNext.content().blocks.get("fusion_crafting_core").get().defaultBlockState(), 3);
        FusionCoreBlockEntity competitor = (FusionCoreBlockEntity) level.getBlockEntity(competitorPos);
        competitor.setItem(0, core.getItem(0).copy());
        require(!competitor.startCrafting(), "Two cores cannot claim the same active injectors");
        competitor.clearContent();
        level.setBlock(competitorPos, Blocks.AIR.defaultBlockState(), 3);
        require(energy(level, first, Direction.WEST) == null, "Injector front face must reject energy connections");
        var nativeEnergy = energy(level, first, Direction.UP);
        require(nativeEnergy != null, "Injector must expose loader energy on other faces");
        long budget = b.energy().limits().receive();
        nativeEnergy.insert(1, false);
        require(a.energy().amount() == 0 && a.energy().limits().receive() == budget, "Aborted energy insertion must preserve injector charge and intake budget");
        for (int i = 0; i < 64; i++) {
            nativeEnergy.insert(1, true);
            b.energy().insert(1, false);
            if (i == 31) {
                // Half of every share: per-injector charge (the orbs' brightness) and overall progress agree.
                require(a.chargeFraction() == .5F && b.chargeFraction() == .5F, "Injector charge fraction is the share charged");
                FusionCoreBlockEntity.tick(level, corePos, core.getBlockState(), core);
                require(core.phase() == FusionController.Phase.CHARGING && core.progressPermille() == 500 && core.chargedInjectors() == 0,
                        "Charging progress is the energy charged over the craft energy");
            }
        }
        require(a.chargeFraction() == 1F && core.chargedInjectors() == 2, "Full shares count as charged injectors");
        require(a.energy().insert(1, false) == 0, "Charge stops at the injector share");
        require(b.energy().limits().receive() == budget - 64, "Intake is a per-tick budget across all insertions");
        FusionCoreBlockEntity.tick(level, corePos, core.getBlockState(), core);
        require(core.phase() == FusionController.Phase.FUSING, "Full shares begin fusing");
        require(a.sealed() && !a.canTakeItem(a, 0, a.getItem(0)), "Fusing seals the injectors");
        require(a.ownerPhase() == FusionController.Phase.FUSING, "Injectors report the fusing craft");
        for (int i = 0; i < 10; i++) FusionCoreBlockEntity.tick(level, corePos, core.getBlockState(), core);
        require(a.charge() < 64 && a.charge() > 0, "Fusing drains the injectors progressively");
        int savedPermille = core.progressPermille();
        long savedCharge = a.charge();
        var coreTag = core.saveWithFullMetadata(level.registryAccess());
        var aTag = a.saveWithFullMetadata(level.registryAccess());
        var bTag = b.saveWithFullMetadata(level.registryAccess());
        core.setRemoved(); a.setRemoved(); b.setRemoved();
        core = (FusionCoreBlockEntity) BlockEntity.loadStatic(corePos, level.getBlockState(corePos), coreTag, level.registryAccess());
        a = (FusionInjectorBlockEntity) BlockEntity.loadStatic(first, level.getBlockState(first), aTag, level.registryAccess());
        b = (FusionInjectorBlockEntity) BlockEntity.loadStatic(second, level.getBlockState(second), bTag, level.registryAccess());
        level.setBlockEntity(core); level.setBlockEntity(a); level.setBlockEntity(b);
        require(core.phase() == FusionController.Phase.FUSING && core.progressPermille() == savedPermille && a.charge() == savedCharge,
                "Fusion state and injector charge must survive NBT reload");
        for (int i = 0; i < 100 && core.active(); i++) FusionCoreBlockEntity.tick(level, corePos, core.getBlockState(), core);
        require(!core.active() && core.getItem(1).is(Items.DIAMOND) && core.getItem(1).getCount() == 1, "Fusion must produce output exactly once after reload");
        require(core.getItem(0).isEmpty() && a.isEmpty() && b.isEmpty(), "Fusion must consume catalyst and ingredients");
        require(a.charge() == 0 && b.charge() == 0, "Successful fusion must consume injector charge");
        require(core.comparatorOutput() == 15, "Comparator reports waiting output");
        // Abort while charging keeps the remaining items and the charge.
        core.setItem(0, new ItemStack(DraconicNext.content().items.get("draconic_core").get()));
        a.setItem(0, new ItemStack(Items.IRON_INGOT)); b.setItem(0, new ItemStack(Items.GOLD_INGOT));
        require(core.startCrafting(), "Second fusion should start with compatible output");
        a.energy().insert(1, false); b.setItem(0, ItemStack.EMPTY);
        FusionCoreBlockEntity.tick(level, corePos, core.getBlockState(), core);
        require(!core.active() && !core.getItem(0).isEmpty() && !a.isEmpty() && a.charge() == 1, "Abort while charging must preserve items and charge");
        // Abort while fusing loses only the energy drained so far.
        b.setItem(0, new ItemStack(Items.GOLD_INGOT));
        require(core.startCrafting(), "Third fusion should start");
        a.energy().insert(64, false); b.energy().insert(64, false);
        for (int i = 0; i < 31; i++) FusionCoreBlockEntity.tick(level, corePos, core.getBlockState(), core);
        require(core.phase() == FusionController.Phase.FUSING, "Third fusion is fusing");
        level.setBlock(corePos.offset(-2, 0, 0), Blocks.STONE.defaultBlockState(), 3);
        for (int i = 0; i < 6 && core.active(); i++) FusionCoreBlockEntity.tick(level, corePos, core.getBlockState(), core);
        level.setBlock(corePos.offset(-2, 0, 0), Blocks.AIR.defaultBlockState(), 3);
        require(!core.active() && !a.isEmpty() && !b.isEmpty() && core.getItem(1).getCount() == 1, "Abort while fusing must keep the items");
        require(a.charge() > 0 && a.charge() < 64 && !a.sealed(), "Abort while fusing keeps the undrained charge and unseals");
        var input = new FusionInput(core.getItem(0), java.util.List.of(new ItemStack(Items.IRON_INGOT), new ItemStack(Items.GOLD_INGOT)), java.util.List.of(0, 0));
        var recipe = level.recipeAccess().getRecipeFor(DraconicNext.content().fusionType.get(), input, level).orElseThrow().value();
        var ops = RegistryOps.create(JsonOps.INSTANCE, level.registryAccess());
        var encoded = FusionRecipe.CODEC.codec().encodeStart(ops, recipe).getOrThrow();
        require(FusionRecipe.CODEC.codec().parse(ops, encoded).getOrThrow().matches(input, level), "Fusion recipe JSON codec must round-trip registry ingredients");
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        try {
            FusionRecipe.STREAM_CODEC.encode(buffer, recipe);
            require(FusionRecipe.STREAM_CODEC.decode(buffer).matches(input, level), "Fusion recipe network codec must round-trip");
        } finally { buffer.release(); }
        checkInjectorModes(level, corePos.offset(3, 1, 0));
    }
    /** Used gear must match tier-up recipes, and the real four-injector craft must keep its components. */
    private void checkFusionGear(ServerLevel level) {
        int copies = 0, crafts = 0;
        for (var holder : level.recipeAccess().getRecipes()) {
            if (!(holder.value() instanceof FusionRecipe recipe) || recipe.transform().isEmpty()
                    || recipe.transform().get().kind() != FusionTransform.Kind.COPY_CATALYST) continue;
            copies++;
            ItemStack catalyst = usedFusionGear(level, new ItemStack(recipe.catalyst().items().findFirst().orElseThrow()));
            FusionInput input = fusionInput(recipe, catalyst);
            require(recipe.matching(input) != null, "Component-bearing catalyst must match " + holder.id().identifier());
            ItemStack result = recipe.assemble(input);
            require(result.getItem() == recipe.result().getItem(), "Copy transform must produce " + holder.id().identifier());
            checkFusionComponents(catalyst, result, holder.id().identifier().toString());
            require(recipe.matching(new FusionInput(catalyst, input.injectors(), input.tiers().stream().map(tier -> tier - 1).toList())) == null,
                    "Tier-up recipe must reject lower-tier injectors: " + holder.id().identifier());
            String path = holder.id().identifier().getPath();
            if (List.of("armor/draconic_chest", "tools/draconic_pick", "armor/draconic_bow").contains(path)) {
                String output = switch (path) {
                    case "armor/draconic_chest" -> "draconic_chest";
                    case "tools/draconic_pick" -> "draconic_pick";
                    default -> "draconic_bow";
                };
                checkFusionGearCraft(level, recipe, input, output);
                crafts++;
            }
        }
        require(copies >= 13 && crafts == 3, "Every copy recipe and the chest, pick and bow multiblocks must be checked, found " + copies + "/" + crafts);
        ItemStack catalyst = usedFusionGear(level, new ItemStack(DraconicNext.content().items.get("draconic_pick").get()));
        UpgradableItem.setLevel(catalyst, ToolUpgrade.RF_CAPACITY, 0);
        UpgradableItem.setLevel(catalyst, ToolUpgrade.DIG_SPEED, 1);
        for (int upgradeLevel = 1; upgradeLevel <= 4; upgradeLevel++) {
            var holder = level.recipeAccess().byKey(ResourceKey.create(Registries.RECIPE, DraconicNext.id("tools/upgrade_rf_cap_" + upgradeLevel))).orElseThrow();
            FusionRecipe recipe = (FusionRecipe) holder.value();
            FusionInput input = fusionInput(recipe, catalyst);
            // Current gear caps at III (docs/next/gear.md); the retained IV recipes must still respect that cap.
            require((recipe.matching(input) != null) == (upgradeLevel <= 3), "Upgrade key matching must respect the gear cap at level " + upgradeLevel);
            if (upgradeLevel == 4) require(recipe.transform().orElseThrow().check(catalyst) == net.solarspire.draconicnext.api.tools.ToolRules.UpgradeCheck.LEVEL_TOO_HIGH,
                    "Level IV must be blocked by the documented gear cap");
            ItemStack result = recipe.assemble(input);
            require(result.getItem() == catalyst.getItem() && result.getCount() == 1 && UpgradableItem.level(result, ToolUpgrade.RF_CAPACITY) == upgradeLevel
                    && UpgradableItem.level(result, ToolUpgrade.DIG_SPEED) == 1, "Upgrade key must upgrade the catalyst, not produce its template key, at level " + upgradeLevel);
            require(result.get(DraconicNext.content().portableEnergy.get()).equals(catalyst.get(DraconicNext.content().portableEnergy.get()))
                    && result.getEnchantments().equals(catalyst.getEnchantments()), "Upgrade key must keep energy and enchantments at level " + upgradeLevel);
            require(recipe.matching(fusionInput(recipe, result)) == null, "Already applied upgrade must not match level " + upgradeLevel);
            if (upgradeLevel > 1) {
                ItemStack missingPrevious = catalyst.copy();
                UpgradableItem.setLevel(missingPrevious, ToolUpgrade.RF_CAPACITY, upgradeLevel - 2);
                require(recipe.matching(fusionInput(recipe, missingPrevious)) == null, "Upgrade key must require the previous level for " + upgradeLevel);
            }
            require(input.injectors().stream().filter(recipe::keeps).count() == 1, "Only the upgrade key must be returned at level " + upgradeLevel);
            catalyst = result;
        }
    }
    private ItemStack usedFusionGear(ServerLevel level, ItemStack stack) {
        if (stack.getItem() instanceof UpgradableItem item && item.validUpgrades(stack).contains(ToolUpgrade.RF_CAPACITY)) {
            UpgradableItem.setLevel(stack, ToolUpgrade.RF_CAPACITY, 1);
        }
        if (stack.getItem() instanceof EnergyItem item) require(item.energy(stack).insert(12_345, false) == 12_345, "Used fusion gear must carry energy");
        stack.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING), 1);
        return stack;
    }
    private static FusionInput fusionInput(FusionRecipe recipe, ItemStack catalyst) {
        return new FusionInput(catalyst, recipe.ingredients().stream().map(ingredient -> new ItemStack(ingredient.items().findFirst().orElseThrow())).toList(),
                recipe.ingredients().stream().map(ingredient -> recipe.tier()).toList());
    }
    private void checkFusionComponents(ItemStack catalyst, ItemStack result, String recipe) {
        require(java.util.Objects.equals(result.get(DraconicNext.content().portableEnergy.get()), catalyst.get(DraconicNext.content().portableEnergy.get()))
                || !(catalyst.getItem() instanceof EnergyItem), "Fusion must carry energy for " + recipe);
        require(UpgradableItem.upgrades(result).equals(UpgradableItem.upgrades(catalyst)), "Fusion must carry upgrades for " + recipe);
        require(result.getEnchantments().equals(catalyst.getEnchantments()) && !result.getEnchantments().isEmpty(), "Fusion must carry enchantments for " + recipe);
    }
    private void checkFusionGearCraft(ServerLevel level, FusionRecipe recipe, FusionInput input, String output) {
        require(recipe.tier() == 2 && recipe.ingredients().size() == 4, "Gear tier-up must use four draconic injectors for " + output);
        BlockPos corePos = new BlockPos(0, 80, 32);
        for (BlockPos pos : BlockPos.betweenClosed(corePos.offset(-5, -1, -5), corePos.offset(5, 1, 5))) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(corePos, DraconicNext.content().blocks.get("fusion_crafting_core").get().defaultBlockState(), 3);
        var core = (FusionCoreBlockEntity) level.getBlockEntity(corePos);
        core.setItem(0, input.catalyst().copy());
        List<FusionInjectorBlockEntity> injectors = new java.util.ArrayList<>();
        for (Direction direction : List.of(Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH)) {
            BlockPos pos = corePos.relative(direction, 4);
            level.setBlock(pos, DraconicNext.content().blocks.get("fusion_crafting_injector_draconic").get().defaultBlockState()
                    .setValue(FusionBlock.FACING, direction.getOpposite()), 3);
            var injector = (FusionInjectorBlockEntity) level.getBlockEntity(pos);
            injector.setItem(0, input.injectors().get(injectors.size()).copy());
            injectors.add(injector);
        }
        require(core.preview().status() == FusionCoreBlockEntity.CAN_CRAFT, "Used gear must have a startable server preview for " + output);
        checkFusionComponents(input.catalyst(), core.preview().output(), output + " preview");
        require(core.startCrafting() && core.participants().size() == 4 && core.plan().recipeTier() == 2 && core.plan().injectorTier() == 2,
                "Four draconic injectors must start " + output);
        checkFusionComponents(input.catalyst(), core.preview().output(), output + " active preview");
        long gameTime = level.getGameTime();
        var levelData = (net.minecraft.world.level.storage.ServerLevelData) level.getLevelData();
        try {
            for (int tick = 0; tick < 200 && core.active(); tick++) {
                levelData.setGameTime(gameTime + tick + 1);
                for (var injector : injectors) {
                    var supply = energy(level, injector.getBlockPos(), Direction.UP);
                    require(supply != null, "Draconic injector must expose loader energy for " + output);
                    supply.insert(recipe.energy(), true);
                }
                FusionCoreBlockEntity.tick(level, corePos, core.getBlockState(), core);
            }
        } finally { levelData.setGameTime(gameTime); }
        require(!core.active() && core.getItem(1).is(DraconicNext.content().items.get(output).get()) && core.getItem(1).getCount() == 1,
                "Real fusion controller must complete " + output);
        checkFusionComponents(input.catalyst(), core.getItem(1), output);
        require(core.getItem(0).isEmpty() && injectors.stream().allMatch(injector -> injector.isEmpty() && injector.charge() == 0 && !injector.sealed()),
                "Gear fusion must consume catalyst, ingredients and energy exactly once for " + output);
        for (int tick = 0; tick < 5; tick++) FusionCoreBlockEntity.tick(level, corePos, core.getBlockState(), core);
        require(core.getItem(1).getCount() == 1, "Completed gear fusion must not repeat for " + output);
    }
    /** Sneak-use toggles single item mode: one item instead of a stack (docs/next/fusion.md section 9). */
    private void checkInjectorModes(ServerLevel level, BlockPos pos) {
        level.setBlock(pos, DraconicNext.content().blocks.get("fusion_crafting_injector_basic").get().defaultBlockState(), 3);
        var injector = (FusionInjectorBlockEntity) level.getBlockEntity(pos);
        require(!injector.singleItem() && injector.getMaxStackSize() == 64, "Injectors start with single item mode inactive");
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DEInjectorCheck"), net.minecraft.server.level.ClientInformation.createDefault());
        ItemStack held = new ItemStack(Items.IRON_INGOT, 16);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, held);
        injector.use(player, held);
        require(injector.getItem(0).getCount() == 16 && held.isEmpty(), "Without single item mode the injector takes the whole held stack");
        injector.clearContent();
        require(injector.toggleSingleItem() && injector.singleItem() && injector.getMaxStackSize() == 1, "Toggling activates single item mode");
        held = new ItemStack(Items.IRON_INGOT, 16);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, held);
        injector.use(player, held);
        require(injector.getItem(0).getCount() == 1 && held.getCount() == 15, "Single item mode takes one item");
        var tag = injector.saveWithFullMetadata(level.registryAccess());
        var reloaded = (FusionInjectorBlockEntity) BlockEntity.loadStatic(pos, level.getBlockState(pos), tag, level.registryAccess());
        require(reloaded != null && reloaded.singleItem(), "Single item mode survives a reload");
        tag.remove("single_item");
        tag.putInt("item_limit", 16);
        reloaded = (FusionInjectorBlockEntity) BlockEntity.loadStatic(pos, level.getBlockState(pos), tag, level.registryAccess());
        require(reloaded != null && !reloaded.singleItem(), "Old item limits above one load with single item mode inactive");
        tag.putInt("item_limit", 1);
        reloaded = (FusionInjectorBlockEntity) BlockEntity.loadStatic(pos, level.getBlockState(pos), tag, level.registryAccess());
        require(reloaded != null && reloaded.singleItem(), "An old item limit of one loads as single item mode");
        require(!injector.toggleSingleItem() && injector.getMaxStackSize() == 64, "Toggling again deactivates single item mode");
        // A stack stored before single item mode survives loader transfers and only shrinks; hoppers cannot add to it.
        injector.setItem(0, new ItemStack(Items.IRON_INGOT, 64));
        require(injector.toggleSingleItem(), "Single item mode over a full stack");
        ItemStack stored = injector.getItem(0);
        injector.setItem(0, stored.copy());
        injector.setItem(0, stored);
        require(injector.getItem(0).getCount() == 64, "Writing the held stack back keeps it whole");
        checkNativeInjectorPort(level, pos);
        injector.setItem(0, new ItemStack(Items.IRON_INGOT, 1));
        ItemStack refused = net.minecraft.world.level.block.entity.HopperBlockEntity.addItem(null, injector, new ItemStack(Items.IRON_INGOT), Direction.UP);
        require(refused.getCount() == 1 && injector.getItem(0).getCount() == 1, "A hopper cannot stack a second item in single item mode");
        require(!injector.toggleSingleItem(), "Back to stacks");
        require(injector.ownerPhase() == FusionController.Phase.IDLE && injector.chargeFraction() == 0, "A free injector reports no craft and no share");
        injector.clearContent();
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }
    private void checkRelay(ServerLevel level) {
        BlockPos pos = new BlockPos(0, 90, 0), targetPos = pos.offset(4, 0, 0);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3); level.setBlock(targetPos, Blocks.AIR.defaultBlockState(), 3);
        var block = DraconicNext.content().blocks.get("relay_crystal_basic").get();
        level.setBlock(pos, block.defaultBlockState(), 3); level.setBlock(targetPos, block.defaultBlockState(), 3);
        CrystalBlockEntity source = (CrystalBlockEntity) level.getBlockEntity(pos), target = (CrystalBlockEntity) level.getBlockEntity(targetPos);
        require(DraconicNext.core().linkRelays(source.controller(), target.controller()), "Placed relay crystals must link");
        long capacity = source.energy().limits().capacity();
        source.energy().restore(new net.solarspire.draconicnext.api.energy.EnergyState(capacity, source.energy().limits()));
        CrystalBlockEntity.tick(level, pos, source.getBlockState(), source);
        require(target.energy().amount() > 0 && target.energy().amount() <= source.controller().linkRate()
                && source.energy().amount() + target.energy().amount() == capacity, "Placed relay tick must pour within the link rate and conserve energy");
        require(source.linkTransfer(target.controller().position()) > 0, "Relay must meter the energy sent over a link");
        var restored = (CrystalBlockEntity) BlockEntity.loadStatic(pos, source.getBlockState(), source.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
        require(restored.controller().snapshot().equals(source.controller().snapshot()), "Relay NBT must preserve charge and links");
        // Older or malformed saves load: charge clamped, self/far/duplicate/excess links dropped.
        var old = source.saveWithFullMetadata(level.registryAccess());
        old.putInt("schema", 1);
        old.putLong("energy", Long.MAX_VALUE);
        int[] links = new int[3 * 12];
        for (int i = 0; i < 12; i++) { links[i * 3] = i == 0 ? 0 : i == 1 ? 500 : i; links[i * 3 + 1] = 90; links[i * 3 + 2] = 0; }
        old.putIntArray("links", links);
        old.putIntArray("flows", new int[]{255, 255});
        var migrated = (CrystalBlockEntity) BlockEntity.loadStatic(pos, source.getBlockState(), old, level.registryAccess());
        require(migrated != null && migrated.energy().amount() == capacity && migrated.controller().links().size() == migrated.controller().maxLinks()
                && !migrated.controller().links().contains(migrated.controller().position()) && migrated.flows().length == 0, "Old crystal data must load clamped");
    }
    private void checkDraconiumChest(ServerLevel level) {
        var machines = net.solarspire.draconicnext.common.machines.MachinesContent.get();
        BlockPos pos = new BlockPos(16, 250, 16);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(pos, machines.chest.get().defaultBlockState(), 3);
        var chest = (net.solarspire.draconicnext.common.machines.DraconiumChestBlockEntity) level.getBlockEntity(pos);
        int lane = net.solarspire.draconicnext.common.machines.DraconiumChestBlockEntity.FIRST_FURNACE;
        require(chest.canPlaceItem(lane, new ItemStack(Items.IRON_ORE)) && !chest.canPlaceItem(lane, new ItemStack(Items.DIAMOND)), "Smelter lanes accept only smeltable items");
        chest.setItem(net.solarspire.draconicnext.common.machines.DraconiumChestBlockEntity.CORE, new ItemStack(machines.item("wyvern_core")));
        chest.setItem(lane, new ItemStack(Items.IRON_ORE, 3));
        var limits = chest.energy().limits();
        chest.energy().restore(new net.solarspire.draconicnext.api.energy.EnergyState(limits.capacity(), limits));
        for (int tick = 0; tick < 260; tick++) net.solarspire.draconicnext.common.machines.DraconiumChestBlockEntity.serverTick(level, pos, chest.getBlockState(), chest);
        int ingots = 0;
        for (int slot = 0; slot < net.solarspire.draconicnext.common.machines.DraconiumChestBlockEntity.CHEST_SLOTS; slot++)
            if (chest.getItem(slot).is(Items.IRON_INGOT)) ingots += chest.getItem(slot).getCount();
        var profile = DraconicNext.core().machineRules().smelterProfile(1);
        require(chest.getItem(lane).isEmpty() && ingots == 6, "Wyvern-core smelter must smelt the lane and double ore output");
        require(chest.energy().amount() <= limits.capacity() - 3 * profile.energyPerItem() && chest.heat() > 0, "Smelter must charge energy per item and heat up");
        var restored = (net.solarspire.draconicnext.common.machines.DraconiumChestBlockEntity) BlockEntity.loadStatic(pos, chest.getBlockState(),
                chest.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
        require(restored.heat() == chest.heat() && restored.energy().amount() == chest.energy().amount(), "Smelter heat and energy must survive NBT reload");
        chest.clearContent();
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }
    /** Two players share the chest's crafting grid: a result is only ever paid for by ingredients still in it. */
    private void checkDraconiumChestSharedGrid(ServerLevel level) {
        var machines = net.solarspire.draconicnext.common.machines.MachinesContent.get();
        BlockPos pos = new BlockPos(24, 250, 16);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(pos, machines.chest.get().defaultBlockState(), 3);
        var chest = (net.solarspire.draconicnext.common.machines.DraconiumChestBlockEntity) level.getBlockEntity(pos);
        var players = new net.minecraft.server.level.ServerPlayer[2];
        var menus = new net.solarspire.draconicnext.common.machines.DraconiumChestMenu[2];
        for (int i = 0; i < 2; i++) {
            // The second viewer takes results, which needs a player with a (dummy) connection.
            players[i] = i == 1 ? DraconicNext.platform().grinderPlayer(level) : new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                    new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DEChestCheck"), net.minecraft.server.level.ClientInformation.createDefault());
            players[i].getInventory().clearContent();
            players[i].setPos(pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5);
            menus[i] = net.solarspire.draconicnext.common.machines.DraconiumChestMenu.forChest(i + 1, players[i].getInventory(), chest);
        }
        var a = menus[0];
        var b = menus[1];
        int grid = net.solarspire.draconicnext.common.machines.DraconiumChestMenu.GRID, result = net.solarspire.draconicnext.common.machines.DraconiumChestMenu.RESULT;
        for (var input : new net.minecraft.world.inventory.ContainerInput[]{net.minecraft.world.inventory.ContainerInput.PICKUP,
                net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, net.minecraft.world.inventory.ContainerInput.SWAP,
                net.minecraft.world.inventory.ContainerInput.THROW}) {
            a.getSlot(grid).set(new ItemStack(Items.OAK_LOG));
            b.broadcastChanges();
            require(b.getSlot(result).getItem().is(Items.OAK_PLANKS), "Another viewer's result follows the shared grid");
            a.getSlot(grid).set(ItemStack.EMPTY);
            // B clicks before its menu has ticked again.
            b.clicked(result, 0, input, players[1]);
            require(b.getCarried().isEmpty() && players[1].getInventory().isEmpty() && b.getSlot(result).getItem().isEmpty()
                    && chest.getItem(0).isEmpty(), "A stale result cannot be taken by " + input);
        }
        a.getSlot(grid).set(new ItemStack(Items.OAK_LOG, 2));
        b.broadcastChanges();
        b.clicked(result, 0, net.minecraft.world.inventory.ContainerInput.PICKUP, players[1]);
        require(b.getCarried().is(Items.OAK_PLANKS) && b.getCarried().getCount() == 4 && a.getSlot(grid).getItem().getCount() == 1,
                "A current result is taken and paid for");
        b.setCarried(ItemStack.EMPTY);
        b.clicked(result, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, players[1]);
        int planks = 0;
        for (int slot = 0; slot < players[1].getInventory().getContainerSize(); slot++)
            if (players[1].getInventory().getItem(slot).is(Items.OAK_PLANKS)) planks += players[1].getInventory().getItem(slot).getCount();
        a.broadcastChanges();
        require(planks == 4 && a.getSlot(grid).getItem().isEmpty() && a.getSlot(result).getItem().isEmpty(), "Shift-click crafts once per ingredient");
        players[1].getInventory().clearContent();
        chest.clearContent();
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }
    /** The spawner's anchor lives on the mob and leaves mobs kept for another reason alone. */
    private void checkSpawnerAnchor(ServerLevel level) {
        var mobs = new net.minecraft.world.entity.Mob[3];
        for (int i = 0; i < mobs.length; i++) {
            mobs[i] = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(level, net.minecraft.world.entity.EntitySpawnReason.SPAWNER);
            mobs[i].snapTo(24.5, 250, 24.5);
            net.solarspire.draconicnext.common.machines.StabilizedSpawnerBlockEntity.anchor(mobs[i], level.getGameTime());
        }
        mobs[1].setCustomName(net.minecraft.network.chat.Component.literal("kept"));
        mobs[2].setPersistenceRequired();
        for (var mob : mobs) mob.checkDespawn();
        require(!mobs[0].isPersistenceRequired() && mobs[0].entityTags().isEmpty(), "An expired anchor releases the mob");
        require(mobs[1].isPersistenceRequired() && mobs[2].isPersistenceRequired(), "Named or otherwise kept mobs stay persistent");
        // Mobs whose tags were already searched: an anchor that arrives later, by any way, still ends.
        var spawner = "draconicnext.release_at.";
        long now = level.getGameTime();
        for (int way = 0; way < 4; way++) {
            var mob = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(level, net.minecraft.world.entity.EntitySpawnReason.SPAWNER);
            mob.snapTo(24.5, 250, 24.5);
            mob.addTag("other");
            mob.addTag("another");
            mob.checkDespawn();
            mob.checkDespawn();
            require(mob.entityTags().size() == 2, "Foreign tags stay");
            switch (way) {
                case 0 -> net.solarspire.draconicnext.common.machines.StabilizedSpawnerBlockEntity.anchor(mob, now);
                case 1 -> { mob.setPersistenceRequired(); mob.removeTag("other"); mob.addTag(spawner + now); }
                case 2 -> { mob.setPersistenceRequired(); mob.entityTags().add(spawner + now); }
                default -> {
                    var saved = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess());
                    var source = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(level, net.minecraft.world.entity.EntitySpawnReason.SPAWNER);
                    source.snapTo(24.5, 250, 24.5);
                    source.addTag("other");
                    net.solarspire.draconicnext.common.machines.StabilizedSpawnerBlockEntity.anchor(source, now);
                    source.saveWithoutId(saved);
                    mob.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess(), saved.buildResult()));
                }
            }
            require(mob.isPersistenceRequired(), "The anchor keeps the mob, way " + way);
            mob.checkDespawn();
            require(!mob.isPersistenceRequired() && mob.entityTags().stream().noneMatch(tag -> tag.startsWith(spawner)), "A late anchor still ends, way " + way);
        }
        var waiting = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(level, net.minecraft.world.entity.EntitySpawnReason.SPAWNER);
        waiting.snapTo(24.5, 250, 24.5);
        waiting.addTag("other");
        net.solarspire.draconicnext.common.machines.StabilizedSpawnerBlockEntity.anchor(waiting, now + 1000);
        for (int i = 0; i < 3; i++) waiting.checkDespawn();
        require(waiting.isPersistenceRequired() && waiting.entityTags().size() == 2, "An anchor that has not expired stays");
    }
    /** A core saved after its blast began is removed on the next tick after loading, without blasting again. */
    private void checkReactorDetonationReload(ServerLevel level) {
        BlockPos pos = new BlockPos(-800, 200, -800), witness = pos.above(3);
        level.setBlock(pos, DraconicNext.content().blocks.get("reactor_core").get().defaultBlockState(), 3);
        var core = (net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity) level.getBlockEntity(pos);
        var tag = core.saveWithFullMetadata(level.registryAccess());
        tag.putString("phase", "BEYOND_HOPE");
        tag.putDouble("stress", 1);
        tag.putInt("explosion_countdown", 0);
        core = (net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity) BlockEntity.loadStatic(pos, core.getBlockState(), tag, level.registryAccess());
        level.setBlockEntity(core);
        for (int tick = 0; tick < 2000 && core.detonationAge() < 0; tick++)
            net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity.tick(level, pos, level.getBlockState(pos), core);
        require(core.detonationAge() >= 0, "The fuse must end in a blast");
        var saved = core.saveWithFullMetadata(level.registryAccess());
        require(saved.getBooleanOr("detonation_started", false), "A begun blast is saved");
        core = (net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity) BlockEntity.loadStatic(pos, level.getBlockState(pos), saved, level.registryAccess());
        level.setBlockEntity(core);
        level.setBlock(witness, Blocks.OBSIDIAN.defaultBlockState(), 3);
        net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity.tick(level, pos, level.getBlockState(pos), core);
        require(level.getBlockState(pos).isAir() && core.detonationAge() < 0 && level.getBlockState(witness).is(Blocks.OBSIDIAN),
                "A reloaded blasting core is removed without a second blast");
        level.setBlock(witness, Blocks.AIR.defaultBlockState(), 3);
    }
    private void checkEntityDetector(ServerLevel level) {
        var machines = net.solarspire.draconicnext.common.machines.MachinesContent.get();
        BlockPos pos = new BlockPos(-16, 250, 16);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(pos, machines.detector.get().defaultBlockState(), 3);
        var detector = (net.solarspire.draconicnext.common.machines.EntityDetectorBlockEntity) level.getBlockEntity(pos);
        var config = new net.solarspire.draconicnext.api.machines.MachineRules.DetectorConfig(20, 4, 0, 4, false);
        detector.configure(detector.settings().withConfig(config));
        require(detector.settings().config().equals(config), "Detector must accept settings inside its tier limits");
        detector.configure(detector.settings().withConfig(new net.solarspire.draconicnext.api.machines.MachineRules.DetectorConfig(1, 40, 0, 4, false)));
        require(detector.settings().config().scanInterval() == 20 && detector.settings().config().range() == 12, "Basic detector must clamp interval and range");
        detector.configure(detector.settings().withConfig(config));
        long cost = detector.scanCost();
        var limits = detector.energy().limits();
        detector.energy().restore(new net.solarspire.draconicnext.api.energy.EnergyState(cost, limits));
        for (int tick = 0; tick <= config.scanInterval() + 1; tick++)
            net.solarspire.draconicnext.common.machines.EntityDetectorBlockEntity.serverTick(level, pos, detector.getBlockState(), detector);
        require(detector.output() >= 1 && detector.energy().amount() == 0, "A paid scan with threshold zero must emit a signal");
        require(level.getBlockState(pos).getSignal(level, pos, Direction.UP) == detector.output(), "Detector must publish its signal");
        for (int tick = 0; tick <= config.scanInterval() + 1; tick++)
            net.solarspire.draconicnext.common.machines.EntityDetectorBlockEntity.serverTick(level, pos, detector.getBlockState(), detector);
        require(detector.output() == 0, "An unpaid scan must silence the detector");
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }
    private void checkGenerator(ServerLevel level) {
        BlockPos pos = new BlockPos(0, 100, 0), targetPos = pos.offset(0, 0, 1);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3); level.setBlock(targetPos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(pos, DraconicNext.content().blocks.get("generator").get().defaultBlockState(), 3);
        level.setBlock(targetPos, DraconicNext.content().blocks.get("relay_crystal_basic").get().defaultBlockState(), 3);
        GeneratorBlockEntity generator = (GeneratorBlockEntity) level.getBlockEntity(pos);
        CrystalBlockEntity target = (CrystalBlockEntity) level.getBlockEntity(targetPos);
        require(generator.canPlaceItem(0, new ItemStack(Items.COAL)) && !generator.canPlaceItem(0, new ItemStack(Items.DIAMOND)), "Generator inventory must validate native furnace fuels");
        generator.setItem(0, new ItemStack(Items.COAL));
        GeneratorBlockEntity.tick(level, pos, generator.getBlockState(), generator);
        require(generator.isEmpty() && generator.energy().amount() == 0, "Refueling must consume one fuel item before generation starts");
        var reference = DraconicNext.core().createGenerator();
        reference.refuel(level.fuelValues().burnDuration(new ItemStack(Items.COAL)));
        long expected = 0;
        for (int i = 0; i < 40; i++) {
            GeneratorBlockEntity.tick(level, pos, generator.getBlockState(), generator);
            expected += reference.tick(false);
        }
        require(expected > 0 && generator.heat() == reference.heat(), "Generator must warm up while burning");
        require(generator.energy().amount() + target.energy().amount() == expected && target.energy().amount() > 0, "Generator must export its produced energy through the native neighbor handler without duplication");
        var saved = generator.saveWithFullMetadata(level.registryAccess());
        generator.setRemoved();
        generator = (GeneratorBlockEntity) BlockEntity.loadStatic(pos, level.getBlockState(pos), saved, level.registryAccess());
        level.setBlockEntity(generator);
        long before = generator.energy().amount() + target.energy().amount();
        GeneratorBlockEntity.tick(level, pos, generator.getBlockState(), generator);
        require(generator.energy().amount() + target.energy().amount() == before + reference.tick(false), "Generator must resume burning saved fuel and heat after reload");
        var capability = energy(level, pos, Direction.UP);
        require(capability != null && capability.insert(1, false) == 0, "Generator must expose extraction-only energy");
    }
    /** Draconic Next chaos worldgen wiring: End biome hook, comet structure and the fight-time obelisk in a real level. */
    private void checkChaosWorldgen(ServerLevel level) {
        ServerLevel end = level.getServer().getLevel(net.minecraft.world.level.Level.END);
        var island = net.solarspire.draconicnext.common.world.WorldContent.CHAOS_ISLAND_PLACED;
        var endFeatures = end.getBiome(new BlockPos(0, 64, 0)).value().getGenerationSettings().features();
        require(endFeatures.stream().flatMap(net.minecraft.core.HolderSet::stream).anyMatch(holder -> holder.is(island)), "Loader biome hook must attach chaos island generation in the end");
        var comet = ResourceKey.create(Registries.STRUCTURE, DraconicNext.id("ender_comet"));
        require(level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(comet).isPresent(), "Ender comet structure must be registered from data");
        BlockPos seat = new BlockPos(16, 290, 0);
        var plan = DraconicNext.core().worldgenRules().guardianObelisk(level.getSeed() ^ seat.asLong());
        net.solarspire.draconicnext.common.world.ChaosIslandFeature.generateGuardianObelisk(level, seat, RandomSource.create(1));
        for (var block : plan) {
            var state = level.getBlockState(seat.offset(block.dx(), block.dy(), block.dz()));
            require(state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN) || state.is(Blocks.IRON_BARS) || state.is(Blocks.IRON_TRAPDOOR) || state.is(DraconicNext.content().blocks.get("infused_obsidian").get()),
                    "Guardian obelisk must place its planned blocks");
        }
        require(level.getBlockState(seat.above()).isAir() && level.getBlockState(seat.above(3)).isAir(), "Guardian obelisk must leave the crystal space open");
        for (var block : plan) level.setBlock(seat.offset(block.dx(), block.dy(), block.dz()), Blocks.AIR.defaultBlockState(), 3);
        // Caged variant: every wall bar must link to the bars and posts beside it, leaving no gap to shoot through.
        var rules = DraconicNext.core().worldgenRules();
        BlockPos cagedSeat = seat;
        for (int step = 1; !rules.obeliskCaged(level.getSeed() ^ cagedSeat.asLong()); step++) cagedSeat = seat.east(step * 16);
        var cage = rules.guardianObelisk(level.getSeed() ^ cagedSeat.asLong());
        net.solarspire.draconicnext.common.world.ChaosIslandFeature.generateGuardianObelisk(level, cagedSeat, RandomSource.create(1));
        for (var block : cage) {
            if (block.material() != net.solarspire.draconicnext.api.world.WorldgenRules.ObeliskMaterial.CAGE_BARS) continue;
            BlockPos at = cagedSeat.offset(block.dx(), block.dy(), block.dz());
            var bars = level.getBlockState(at);
            require(bars.is(Blocks.IRON_BARS), "Cage bars must be placed");
            for (var direction : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                var neighbour = level.getBlockState(at.relative(direction));
                if (neighbour.is(Blocks.IRON_BARS) || neighbour.is(Blocks.OBSIDIAN)) {
                    require(bars.getValue(net.minecraft.world.level.block.CrossCollisionBlock.PROPERTY_BY_DIRECTION.get(direction)), "Cage bars must connect to their neighbours");
                }
            }
        }
        for (var block : cage) level.setBlock(cagedSeat.offset(block.dx(), block.dy(), block.dz()), Blocks.AIR.defaultBlockState(), 3);
    }
    /** The shared tags other mods use to find draconium. */
    private void checkMaterialTags() {
        for (String[] entry : new String[][]{{"dusts/draconium", "draconium_dust"}, {"dusts", "draconium_dust"},
                {"ingots/draconium", "draconium_ingot"}, {"ingots/awakened_draconium", "draconic_ingot"}, {"ingots", "draconic_ingot"},
                {"nuggets/draconium", "draconium_nugget"}, {"nuggets/awakened_draconium", "awakened_nugget"}, {"nuggets", "awakened_nugget"},
                {"storage_blocks/draconium", "draconium_block"}, {"storage_blocks/awakened_draconium", "draconic_block"}, {"storage_blocks", "draconic_block"},
                {"ores/draconium", "draconium_ore"}, {"ores", "nether_draconium_ore"}, {"ores", "end_draconium_ore"}}) {
            var id = net.minecraft.resources.Identifier.fromNamespaceAndPath("c", entry[0]);
            var stack = new ItemStack(DraconicNext.content().items.get(entry[1]).get());
            require(stack.is(net.minecraft.tags.TagKey.create(Registries.ITEM, id)), entry[1] + " must be in the item tag " + id);
            if (entry[0].startsWith("ores") || entry[0].startsWith("storage_blocks")) {
                require(DraconicNext.content().blocks.get(entry[1]).get().defaultBlockState().is(net.minecraft.tags.TagKey.create(Registries.BLOCK, id)),
                        entry[1] + " must be in the block tag " + id);
            }
        }
    }
    private void checkOres(ServerLevel level) {
        ItemStack ordinary = new ItemStack(Items.DIAMOND_PICKAXE), silk = ordinary.copy(), fortune = ordinary.copy();
        var enchantments = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        silk.enchant(enchantments.getOrThrow(Enchantments.SILK_TOUCH), 1);
        fortune.enchant(enchantments.getOrThrow(Enchantments.FORTUNE), 3);
        for (String name : new String[]{"draconium_ore", "nether_draconium_ore", "end_draconium_ore"}) {
            var ore = DraconicNext.content().blocks.get(name).get();
            var normal = net.minecraft.world.level.block.Block.getDrops(ore.defaultBlockState(), level, new BlockPos(0, 110, 0), null, null, ordinary);
            require(normal.size() == 1 && normal.getFirst().is(DraconicNext.content().items.get("draconium_dust").get())
                    && normal.getFirst().getCount() >= 3 && normal.getFirst().getCount() <= 4, "Ore loot drops 3-4 dust without fortune");
            var silkDrops = net.minecraft.world.level.block.Block.getDrops(ore.defaultBlockState(), level, new BlockPos(0, 110, 0), null, null, silk);
            require(silkDrops.size() == 1 && silkDrops.getFirst().is(ore.asItem()) && silkDrops.getFirst().getCount() == 1, "Silk touch must preserve each ore variant");
            var lucky = net.minecraft.world.level.block.Block.getDrops(ore.defaultBlockState(), level, new BlockPos(0, 110, 0), null, null, fortune);
            require(lucky.size() == 1 && lucky.getFirst().getCount() >= 3 && lucky.getFirst().getCount() <= 10, "Fortune III adds 0-2 dust per level");
        }
        for (var entry : java.util.Map.of("overworld", net.minecraft.world.level.Level.OVERWORLD,
                "nether", net.minecraft.world.level.Level.NETHER, "end", net.minecraft.world.level.Level.END).entrySet()) {
            ServerLevel dimension = level.getServer().getLevel(entry.getValue());
            var key = ResourceKey.create(Registries.PLACED_FEATURE, DraconicNext.id("draconium_" + entry.getKey()));
            var features = dimension.getBiome(new BlockPos(0, 64, 0)).value().getGenerationSettings().features();
            require(features.stream().flatMap(net.minecraft.core.HolderSet::stream).anyMatch(holder -> holder.is(key)), "Loader biome hook must attach draconium generation in " + entry.getKey());
        }
        BlockPos center = new BlockPos(32, 110, 0);
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-8, -8, -8), center.offset(8, 8, 8))) level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
        var configured = level.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE)
                .getOrThrow(ResourceKey.create(Registries.CONFIGURED_FEATURE, DraconicNext.id("draconium_overworld"))).value();
        for (int x = 1; x <= 2; x++) for (int z = -1; z <= 0; z++) {
            net.minecraft.world.level.levelgen.Heightmap.primeHeightmaps(level.getChunk(x, z),
                    java.util.EnumSet.of(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG));
        }
        // Small veins can roll empty (vanilla ore behaviour), so try a few seeds for one that places.
        boolean placed = false;
        for (long seed = 262; seed < 262 + 16 && !placed; seed++) placed = configured.place(level, level.getChunkSource().getGenerator(), RandomSource.create(seed), center);
        require(placed, "Shared configured ore feature must place a vein");
        int ores = 0;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-8, -8, -8), center.offset(8, 8, 8))) {
            if (level.getBlockState(pos).is(DraconicNext.content().blocks.get("draconium_ore").get())) ores++;
        }
        require(ores > 0 && ores <= 9, "Ore feature must replace stone with a bounded draconium vein");
    }
    private void checkRedstone(ServerLevel level) {
        BlockPos potPos = new BlockPos(0, 120, 0), rainPos = potPos.offset(4, 0, 0);
        var potentiometer = DraconicNext.content().blocks.get("potentiometer").get();
        level.setBlock(potPos.below(), Blocks.STONE.defaultBlockState(), 3);
        var setting = potentiometer.defaultBlockState().setValue(PotentiometerBlock.POWER, 13);
        level.setBlock(potPos, setting, 3);
        require(setting.canSurvive(level, potPos), "Potentiometer must attach to a sturdy support");
        for (Direction direction : Direction.values()) {
            require(setting.getSignal(level, potPos, direction) == 13 && setting.getDirectSignal(level, potPos, direction) == 13,
                    "Potentiometer must publish selected weak and strong power on every side");
        }
        var drops = net.minecraft.world.level.block.Block.getDrops(setting, level, potPos, null);
        require(drops.size() == 1 && drops.getFirst().get(net.minecraft.core.component.DataComponents.BLOCK_STATE)
                .properties().get("power").equals("13"), "Potentiometer loot must preserve its configured power");
        level.setBlock(potPos.below(), Blocks.AIR.defaultBlockState(), 3);
        require(level.getBlockState(potPos).isAir(), "Removing support must remove potentiometer");
        var sensor = DraconicNext.content().blocks.get("rain_sensor").get();
        level.setBlock(rainPos.above(), Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(rainPos, sensor.defaultBlockState(), 3);
        try {
            level.getServer().setWeatherParameters(0, 200, true, false); level.setRainLevel(1);
            awaitLighting(level, rainPos);
            level.getBlockState(rainPos).tick(level, rainPos, RandomSource.create(262));
            boolean rainBiome = level.precipitationAt(rainPos.above()) == net.minecraft.world.level.biome.Biome.Precipitation.RAIN;
            require(level.getBlockState(rainPos).getSignal(level, rainPos, Direction.DOWN) == (rainBiome ? 15 : 0), "Exposed rain sensor must follow rain falling on it");
            level.setBlock(rainPos.above(), Blocks.STONE.defaultBlockState(), 3);
            awaitLighting(level, rainPos);
            level.getBlockState(rainPos).tick(level, rainPos, RandomSource.create(262));
            require(level.getBlockState(rainPos).getSignal(level, rainPos, Direction.DOWN) == 0, "Covering rain sensor must deactivate it");
            level.setBlock(rainPos.above(), Blocks.AIR.defaultBlockState(), 3);
            level.getServer().setWeatherParameters(200, 0, false, false); level.setRainLevel(0);
            level.getBlockState(rainPos).tick(level, rainPos, RandomSource.create(262));
            require(!level.getBlockState(rainPos).getValue(RainSensorBlock.ACTIVE), "Dry weather must leave rain sensor inactive");
        } finally {
            level.getServer().setWeatherParameters(200, 0, false, false); level.setRainLevel(0);
        }
    }
    private void awaitLighting(ServerLevel level, BlockPos pos) {
        // canSeeSky reads skylight; roof edits reach the threaded light engine asynchronously.
        var light = level.getChunkSource().getLightEngine();
        var pending = light.waitForPendingTasks(pos.getX() >> 4, pos.getZ() >> 4)
                .orTimeout(10, java.util.concurrent.TimeUnit.SECONDS);
        level.getServer().managedBlock(() -> { light.tryScheduleUpdate(); return pending.isDone(); });
        pending.join();
    }
    /** Gear upgrade budget, lenient component decoding and capacitor capacity keys (docs/next/gear.md). */
    private void checkGear(ServerLevel level) {
        var items = DraconicNext.content().items;
        var tools = net.solarspire.draconicnext.common.tools.ToolsContent.get();
        var pick = (net.solarspire.draconicnext.common.tools.ToolItem) items.get("wyvern_pick").get();
        var stack = new ItemStack(pick);
        // Netherite base: gear is fire resistant and armor toughness / knock back resistance never fall below netherite's.
        for (var entry : items.entrySet()) {
            var gear = entry.getValue().get();
            boolean armor = gear instanceof net.solarspire.draconicnext.common.armor.DraconicArmorItem;
            if (!armor && !(gear instanceof net.solarspire.draconicnext.common.tools.ToolItem)
                    && !(gear instanceof net.solarspire.draconicnext.common.armor.DraconicBowItem)) continue;
            var gearStack = new ItemStack(gear);
            require(gearStack.has(net.minecraft.core.component.DataComponents.DAMAGE_RESISTANT), entry.getKey() + " is fire resistant like netherite");
            if (!armor) continue;
            double toughness = 0, knockback = 0;
            for (var modifier : gearStack.getOrDefault(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS,
                    net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY).modifiers()) {
                if (modifier.attribute().is(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS.unwrapKey().orElseThrow())) toughness += modifier.modifier().amount();
                if (modifier.attribute().is(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE.unwrapKey().orElseThrow())) knockback += modifier.modifier().amount();
            }
            require(toughness >= 3.0 && knockback >= 0.1 - 1e-6, entry.getKey() + " has at least netherite toughness and knock back resistance");
        }
        require(pick.capacity(stack) == 4_000_000 && !pick.powered(stack), "Fresh wyvern pickaxe is empty with the original 4M capacity");
        var digSpeed = net.solarspire.draconicnext.api.tools.ToolUpgrade.DIG_SPEED;
        var digArea = net.solarspire.draconicnext.api.tools.ToolUpgrade.DIG_AOE;
        var capacity = net.solarspire.draconicnext.api.tools.ToolUpgrade.RF_CAPACITY;
        net.solarspire.draconicnext.common.tools.UpgradableItem.setLevel(stack, digSpeed, 2);
        net.solarspire.draconicnext.common.tools.UpgradableItem.setLevel(stack, digArea, 2);
        var next = new net.solarspire.draconicnext.common.tools.FusionTransform(
                net.solarspire.draconicnext.common.tools.FusionTransform.Kind.UPGRADE, java.util.Optional.of(capacity), 1);
        require(next.accepts(stack), "Like the original, every upgrade can reach its cap: no upgrade budget");
        var stone = Blocks.STONE.defaultBlockState();
        require(pick.getDestroySpeed(stack, stone) == 1F && !pick.isCorrectToolForDrops(stack, stone), "An empty pickaxe digs and harvests like a bare hand");
        stack.set(DraconicNext.content().portableEnergy.get(), net.solarspire.draconicnext.common.item.PortableEnergyData.EMPTY.withEnergy(1_000_000));
        require(pick.powered(stack) && pick.maxDigRadius(stack) == 2 && pick.maxDigDepth(stack) == 1, "Wyvern dig area: radius up to the dig area level, one layer");
        require(pick.getDestroySpeed(stack, stone) == 36F && pick.isCorrectToolForDrops(stack, stone), "Wyvern pickaxe at dig speed II mines at 12 x 3");
        var staff = (net.solarspire.draconicnext.common.tools.ToolItem) items.get("draconic_staff_of_power").get();
        var staffStack = new ItemStack(staff);
        net.solarspire.draconicnext.common.tools.UpgradableItem.setLevel(staffStack, digSpeed, 3);
        net.solarspire.draconicnext.common.tools.UpgradableItem.setLevel(staffStack, digArea, 3);
        staffStack.set(DraconicNext.content().portableEnergy.get(), net.solarspire.draconicnext.common.item.PortableEnergyData.EMPTY.withEnergy(1_000_000));
        require(staff.getDestroySpeed(staffStack, stone) == 240F && staff.maxDigRadius(staffStack) == 5 && staff.maxDigDepth(staffStack) == 12,
                "A maxed Staff of Power mines at 60 x 4 over up to 11x11x12");
        checkArmorShield(level, items);
        var ops = RegistryOps.create(JsonOps.INSTANCE, level.registryAccess());
        var oldShield = com.google.gson.JsonParser.parseString("{\"points\": 5.5, \"entropy\": 40}");
        require(net.solarspire.draconicnext.common.armor.ShieldData.CODEC.parse(ops, oldShield).getOrThrow().points() == 5.5F,
                "Older shield data with entropy still loads");
        var oldConfig = com.google.gson.JsonParser.parseString("{\"selected\": 4, \"profiles\": [{}, {}, {}, {}, {\"name\": \"x\"}]}");
        var config = net.solarspire.draconicnext.common.tools.ToolData.Config.CODEC.parse(ops, oldConfig).getOrThrow();
        require(config.selected() == 3 && config.profiles().size() == 4, "Older five-profile configurations load clamped");
        var capacitor = (net.solarspire.draconicnext.common.item.CapacitorItem) items.get("draconic_capacitor").get();
        var cell = new ItemStack(capacitor);
        net.solarspire.draconicnext.common.tools.UpgradableItem.setLevel(cell, capacity, 2);
        require(capacitor.energy(cell).limits().capacity() == 700_000_000 && cell.get(tools.upgrades.get()) != null, "Capacitor capacity key");
    }
    /**
     * Every mining tool is at least netherite tier (docs/next/gear.md, netherite base): for every block in the registry,
     * wherever the netherite tool of the same kind harvests or digs faster than a hand, the charged Draconic tool does
     * too. The pickaxes and the Staff of Power then really break obsidian-class blocks with drops, treat reinforced
     * deepslate like a netherite pickaxe does, and survive fire and lava.
     */
    private void checkNetheriteTier(ServerLevel level) {
        var items = DraconicNext.content().items;
        var netherite = java.util.Map.of("pickaxe", Items.NETHERITE_PICKAXE, "shovel", Items.NETHERITE_SHOVEL, "axe", Items.NETHERITE_AXE,
                "sword", Items.NETHERITE_SWORD, "hoe", Items.NETHERITE_HOE);
        String[][] pairs = {{"wyvern_pick", "pickaxe"}, {"draconic_pick", "pickaxe"}, {"draconic_staff_of_power", "pickaxe"},
                {"wyvern_shovel", "shovel"}, {"draconic_shovel", "shovel"}, {"draconic_staff_of_power", "shovel"},
                {"wyvern_axe", "axe"}, {"draconic_axe", "axe"}, {"draconic_staff_of_power", "axe"},
                {"wyvern_sword", "sword"}, {"draconic_sword", "sword"}, {"draconic_hoe", "hoe"}};
        for (String[] pair : pairs) {
            var tool = (net.solarspire.draconicnext.common.tools.ToolItem) items.get(pair[0]).get();
            var stack = new ItemStack(tool);
            tool.setStored(stack, tool.capacity(stack));
            var reference = new ItemStack(netherite.get(pair[1]));
            var short_ = new java.util.ArrayList<String>();
            for (var block : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
                var state = block.defaultBlockState();
                float speed = reference.getDestroySpeed(state);
                if (reference.isCorrectToolForDrops(state) && !stack.isCorrectToolForDrops(state) || speed > 1 && stack.getDestroySpeed(state) < speed) {
                    short_.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).toString());
                }
            }
            require(short_.isEmpty(), pair[0] + " harvests and digs at least like a netherite " + pair[1] + "; short on " + short_);
        }
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DEPickCheck"), net.minecraft.server.level.ClientInformation.createDefault());
        BlockPos pos = new BlockPos(-48, 236, 96);
        player.setPos(pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5);
        player.setXRot(90);
        var reinforced = Blocks.REINFORCED_DEEPSLATE.defaultBlockState();
        var netheritePick = new ItemStack(Items.NETHERITE_PICKAXE);
        for (String name : new String[]{"wyvern_pick", "draconic_pick", "draconic_staff_of_power"}) {
            var tool = (net.solarspire.draconicnext.common.tools.ToolItem) items.get(name).get();
            var stack = new ItemStack(tool);
            tool.setStored(stack, tool.capacity(stack));
            require(!stack.canBeHurtBy(level.damageSources().lava()) && !stack.canBeHurtBy(level.damageSources().inFire()), name + " survives lava and fire");
            require(!stack.isCorrectToolForDrops(reinforced) && stack.getDestroySpeed(reinforced) == netheritePick.getDestroySpeed(reinforced),
                    name + " digs reinforced deepslate like a netherite pickaxe (hand speed, no drop)");
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
            for (var block : List.of(Blocks.OBSIDIAN, Blocks.CRYING_OBSIDIAN, Blocks.ANCIENT_DEBRIS, Blocks.RESPAWN_ANCHOR, Blocks.NETHERITE_BLOCK)) {
                level.setBlock(pos, block.defaultBlockState(), 3);
                long before = tool.stored(stack);
                boolean broken = player.gameMode.destroyBlock(pos);
                var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(1.5));
                boolean dropped = drops.stream().anyMatch(drop -> drop.getItem().is(block.asItem()));
                drops.forEach(net.minecraft.world.entity.Entity::discard);
                require(broken && level.getBlockState(pos).isAir() && dropped && tool.stored(stack) == before - tool.operationCost(),
                        name + " breaks and harvests " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block) + " for one operation");
            }
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }
    /** A maxed draconic set holds the original 2048 shield points; a strong shield or the last stand survive lethal hits (docs/next/gear.md section 5). */
    private void checkArmorShield(ServerLevel level, java.util.Map<String, java.util.function.Supplier<net.minecraft.world.item.Item>> items) {
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DEArmorCheck"), net.minecraft.server.level.ClientInformation.createDefault());
        player.setPos(.5, 215, .5);
        player.getAbilities().instabuild = false; player.getAbilities().invulnerable = false;
        float total = 0;
        for (String name : new String[]{"draconic_boots", "draconic_legs", "draconic_chest", "draconic_helm"}) {
            var armor = (net.solarspire.draconicnext.common.armor.DraconicArmorItem) items.get(name).get();
            var piece = new ItemStack(armor);
            net.solarspire.draconicnext.common.tools.UpgradableItem.setLevel(piece, net.solarspire.draconicnext.api.tools.ToolUpgrade.SHIELD_CAPACITY, 3);
            net.solarspire.draconicnext.common.armor.EquipmentEnergy.set(piece, armor.capacity(piece));
            net.solarspire.draconicnext.common.armor.DraconicArmorItem.setShield(piece, net.solarspire.draconicnext.common.armor.ShieldData.of(armor.shieldCapacity(piece)));
            total += armor.shieldCapacity(piece);
            player.setItemSlot(armor.slot(), piece);
        }
        require(Math.abs(total - 2048) < 0.01F, "A maxed draconic set holds 2048 shield points");
        require(player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).getItem() instanceof net.solarspire.draconicnext.common.armor.DraconicArmorItem chest
                && chest.capacity(player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST)) == 16_000_000, "Draconic armor holds 16M per piece");
        // A headless player cannot take vanilla damage, so the lethal-hit hook is checked directly.
        var generic = level.damageSources().generic();
        player.setHealth(1);
        require(net.solarspire.draconicnext.common.armor.ArmorHandler.onLethal(player, generic) && player.getHealth() == 10,
                "A shield above 500 points keeps its wearer alive at 10 health");
        net.solarspire.draconicnext.common.armor.ArmorPlayer.of(player).de$setShieldsDisabled(true);
        long energy = net.solarspire.draconicnext.common.armor.ArmorSummary.of(player).energy;
        require(net.solarspire.draconicnext.common.armor.ArmorHandler.onLethal(player, generic) && player.getHealth() == 1
                && net.solarspire.draconicnext.common.armor.ArmorSummary.of(player).energy == energy - 10_000_000, "The last stand spends 10M FE to leave 1 health");
    }
    /**
     * Bow auto fire looses the arrow the tick the draw is full and lets go, as the original bow did; the held use button
     * then nocks the next arrow (simulated here by using the bow again). Letting go of a partial draw looses a weaker
     * shot, and an empty bow refuses to draw (docs/next/gear.md section 4). Ticks are stepped by hand the way the game
     * updates a used item: onUseTick, then one tick off the use counter.
     */
    /** An arrow loosed from inside a mob's hitbox (point blank into the guardian) must still hit it. */
    /** Spear components and lunge levels per tier, the Lunge IV awakening, a lunge push, and the mace smash bonus. */
    private void checkSpearsAndMace(ServerLevel level) {
        var items = DraconicNext.content().items;
        var wyvern = new ItemStack(items.get("wyvern_spear").get());
        var draconic = new ItemStack(items.get("draconic_spear").get());
        require(wyvern.getItem() instanceof net.solarspire.draconicnext.common.tools.DraconicSpearItem
                && draconic.getItem() instanceof net.solarspire.draconicnext.common.tools.DraconicSpearItem, "Spears are spear items");
        require(draconic.has(net.minecraft.core.component.DataComponents.KINETIC_WEAPON) && draconic.has(net.minecraft.core.component.DataComponents.PIERCING_WEAPON)
                && draconic.getUseAnimation() == net.minecraft.world.item.ItemUseAnimation.SPEAR, "Spears charge and jab like vanilla spears");
        var wyvernSpear = (net.solarspire.draconicnext.common.tools.DraconicSpearItem) wyvern.getItem();
        var draconicSpear = (net.solarspire.draconicnext.common.tools.DraconicSpearItem) draconic.getItem();
        require(wyvernSpear.maxLunge(wyvern) == 1 && draconicSpear.maxLunge(draconic) == 3, "Wyvern spears lunge at I, draconic up to III");
        ConfigurableItem.set(draconic, "lungeLevel", 4);
        require(ConfigurableItem.integer(draconic, "lungeLevel") == 3, "Lunge IV stays locked until awakened");
        draconic.set(net.solarspire.draconicnext.common.tools.ToolsContent.get().lungeAwakened.get(), net.minecraft.util.Unit.INSTANCE);
        ConfigurableItem.set(draconic, "lungeLevel", 4);
        require(draconicSpear.maxLunge(draconic) == 4 && ConfigurableItem.integer(draconic, "lungeLevel") == 4, "An awakened spear reaches Lunge IV");
        require(!UpgradableItem.upgrades(draconic).levels().containsKey("attack_aoe")
                && !draconicSpear.validUpgrades(draconic).contains(net.solarspire.draconicnext.api.tools.ToolUpgrade.ATTACK_AOE), "Spears take no sweep upgrade");

        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DESpearCheck"), net.minecraft.server.level.ClientInformation.createDefault());
        player.setPos(4.5, 232, 4.5);
        player.setYRot(0); player.setXRot(0);
        var spear = new ItemStack(items.get("draconic_spear").get());
        draconicSpear.setStored(spear, draconicSpear.capacity(spear));
        ConfigurableItem.set(spear, "lungeLevel", 3);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, spear);
        player.getFoodData().setFoodLevel(3);
        player.setDeltaMovement(Vec3.ZERO);
        draconicSpear.lunge(player, spear);
        double push = player.getDeltaMovement().horizontalDistance();
        require(Math.abs(push - DraconicNext.core().toolRules().lungeImpulse(3)) < 1e-6, "A draconic Lunge III pushes along the look (" + push + ")");
        require(player.getDeltaMovement().z > 0, "Lunges push the way the player looks");
        var wyvernHeld = new ItemStack(items.get("wyvern_spear").get());
        wyvernSpear.setStored(wyvernHeld, wyvernSpear.capacity(wyvernHeld));
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, wyvernHeld);
        player.setDeltaMovement(Vec3.ZERO);
        wyvernSpear.lunge(player, wyvernHeld);
        require(player.getDeltaMovement().lengthSqr() == 0, "A hungry player cannot lunge with a wyvern spear");
        player.getFoodData().setFoodLevel(20);
        wyvernSpear.lunge(player, wyvernHeld);
        require(Math.abs(player.getDeltaMovement().horizontalDistance() - DraconicNext.core().toolRules().lungeImpulse(1)) < 1e-6, "A fed player lunges at I");

        var maceStack = new ItemStack(items.get("draconic_mace").get());
        var mace = (net.solarspire.draconicnext.common.tools.DraconicMaceItem) maceStack.getItem();
        mace.setStored(maceStack, mace.capacity(maceStack));
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, maceStack);
        var target = net.minecraft.world.entity.EntityTypes.COW.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        target.setPos(4.5, 232, 6.5);
        player.fallDistance = 10;
        float bonus = mace.getAttackDamageBonus(target, (float) mace.attackDamage(maceStack), player.damageSources().playerAttack(player));
        require(Math.abs(bonus - DraconicNext.core().toolRules().smashDamage(10)) < 1e-3, "A ten block smash adds its bonus (" + bonus + ")");
        player.fallDistance = 1;
        require(mace.getAttackDamageBonus(target, 1F, player.damageSources().playerAttack(player)) == 0, "A weak hit from the ground is no smash or skyfall");
        require(!net.solarspire.draconicnext.common.tools.MaceStrikes.foe(player, player), "The wielder is never its own foe");
        target.discard();
    }
    /** A pylon's glass becomes its lens; without the pylon the lens turns back into glass. */
    private void checkPylonLens(ServerLevel level) {
        BlockPos pylonPos = new BlockPos(10, 232, 10);
        var lensBlock = DraconicNext.content().blocks.get("energy_pylon_lens").get();
        level.setBlock(pylonPos, DraconicNext.content().blocks.get("energy_pylon").get().defaultBlockState(), 3);
        level.setBlock(pylonPos.above(), Blocks.GLASS.defaultBlockState(), 3);
        var pylon = (EnergyPylonBlockEntity) level.getBlockEntity(pylonPos);
        EnergyPylonBlockEntity.tick(level, pylonPos, level.getBlockState(pylonPos), pylon);
        require(level.getBlockState(pylonPos.above()).is(lensBlock) && pylon.lens() == 1, "A pylon turns the glass above it into its lens");
        require(level.getBlockState(pylonPos).getValue(EnergyStructureBlock.LENS) == EnergyStructureBlock.LensSide.UP, "The pylon shows its active face toward the lens");
        require(net.solarspire.draconicnext.common.block.PylonLensBlock.pylon(level, pylonPos.above()).equals(pylonPos), "The lens finds its pylon");
        level.setBlock(pylonPos, Blocks.AIR.defaultBlockState(), 3);
        require(level.getBlockState(pylonPos.above()).is(Blocks.GLASS), "Without its pylon the lens turns back into glass");
        level.setBlock(pylonPos.above(), Blocks.AIR.defaultBlockState(), 3);
    }
    private void checkArrowFromInsideHitbox(ServerLevel level) {
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DEArrowCheck"), net.minecraft.server.level.ClientInformation.createDefault());
        player.setPos(4.5, 232, 4.5);
        var stack = new ItemStack(DraconicNext.content().items.get("draconic_bow").get());
        var target = net.minecraft.world.entity.EntityTypes.COW.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        target.setPos(4.5, 232, 4.5); target.setNoAi(true); target.setNoGravity(true);
        level.addFreshEntity(target);
        float health = target.getHealth();
        var arrow = new net.solarspire.draconicnext.common.armor.CustomArrow(level, player, stack,
                net.solarspire.draconicnext.common.armor.BowShot.of(stack));
        arrow.setPos(target.getX(), target.getY() + target.getBbHeight() / 2, target.getZ());
        arrow.setDeltaMovement(3, 0, 0);
        level.addFreshEntity(arrow);
        for (int i = 0; i < 3 && !arrow.isRemoved(); i++) arrow.tick();
        require(target.getHealth() < health || target.isDeadOrDying(), "An arrow loosed from inside a hitbox must hit (health " + target.getHealth() + "/" + health + ", arrow removed " + arrow.isRemoved() + " at " + arrow.position() + ")");
        target.discard();
        if (!arrow.isRemoved()) arrow.discard();
    }
    private void checkBows(ServerLevel level) {
        var items = DraconicNext.content().items;
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DEBowCheck"), net.minecraft.server.level.ClientInformation.createDefault());
        player.setPos(.5, 215, .5); player.setXRot(-80);
        player.getAbilities().instabuild = false;
        var bow = (net.solarspire.draconicnext.common.armor.DraconicBowItem) items.get("draconic_bow").get();
        var stack = new ItemStack(bow);
        net.solarspire.draconicnext.common.tools.ConfigurableItem.set(stack, "bowFireArrow", 1);
        net.solarspire.draconicnext.common.tools.ConfigurableItem.set(stack, "bowAutoFire", 1);
        var shot = net.solarspire.draconicnext.common.armor.BowShot.of(stack);
        require(shot.autoFire() && shot.energyArrow() && shot.drawTicks() == 10 && shot.speedPercent() == 200, "Fresh draconic bow: 10 tick draw, velocity slider at its maximum");
        net.solarspire.draconicnext.common.armor.EquipmentEnergy.set(stack, shot.energyCost() * 10);
        player.setItemInHand(hand, stack);
        require(bow.use(level, player, hand) instanceof net.minecraft.world.InteractionResult.Success && player.isUsingItem(), "A charged bow starts drawing");
        require(holdBow(level, player, 10) == 0 && player.isUsingItem(), "No shot before the 10 tick draw is full");
        require(holdBow(level, player, 1) == 1 && !player.isUsingItem(), "Auto fire looses on the full draw and lets go");
        for (int i = 0; i < 3; i++) {
            require(bow.use(level, player, hand) instanceof net.minecraft.world.InteractionResult.Success, "The held use button nocks the next arrow");
            require(holdBow(level, player, 40) == 1, "Every held draw looses one arrow");
        }
        require(bow.stored(stack) == shot.energyCost() * 6, "Every automatic shot pays the full energy cost");
        bow.use(level, player, hand);
        holdBow(level, player, 5);
        int before = bowArrows(level, player);
        player.releaseUsingItem();
        require(bowArrows(level, player) == before + 1 && !player.isUsingItem(), "Letting go mid-draw looses a partial shot");
        bow.use(level, player, hand);
        holdBow(level, player, 0);
        long stored = bow.stored(stack);
        player.releaseUsingItem();
        require(bowArrows(level, player) == before + 1 && bow.stored(stack) == stored, "A draw under a tenth looses nothing and costs nothing");
        net.solarspire.draconicnext.common.tools.UpgradableItem.setLevel(stack, net.solarspire.draconicnext.api.tools.ToolUpgrade.DRAW_SPEED, 2);
        require(net.solarspire.draconicnext.common.armor.BowShot.of(stack).drawTicks() == 3, "Draw speed II draws in 3 ticks");
        net.solarspire.draconicnext.common.tools.UpgradableItem.setLevel(stack, net.solarspire.draconicnext.api.tools.ToolUpgrade.DRAW_SPEED, 3);
        net.solarspire.draconicnext.common.armor.EquipmentEnergy.set(stack, shot.energyCost() * 2);
        int shots = 0;
        while (bow.use(level, player, hand) instanceof net.minecraft.world.InteractionResult.Success && shots < 10) shots += holdBow(level, player, 3);
        require(shots == 2 && !player.isUsingItem(), "A 1 tick draw fires every held draw until the energy runs out, then the bow refuses to draw");
        net.solarspire.draconicnext.common.armor.EquipmentEnergy.set(stack, shot.energyCost() * 10);
        net.solarspire.draconicnext.common.tools.ConfigurableItem.set(stack, "bowAutoFire", 0);
        bow.use(level, player, hand);
        require(holdBow(level, player, 40) == 0 && player.isUsingItem(), "Without auto fire a drawn bow waits for release");
        clearBowArrows(level, player);
        player.releaseUsingItem();
        var arrows = level.getEntities(net.solarspire.draconicnext.common.armor.ArmorContent.get().arrow.get(), player.getBoundingBox().inflate(8), arrow -> true);
        require(arrows.size() == 1 && arrows.getFirst().isCritArrow() && arrows.getFirst().getDeltaMovement().length() > 8.9,
                "A full manual draw shoots a critical arrow at three times the slider speed");
        var wyvern = new ItemStack(items.get("wyvern_bow").get());
        net.solarspire.draconicnext.common.tools.ConfigurableItem.set(wyvern, "bowAutoFire", 1);
        net.solarspire.draconicnext.common.armor.EquipmentEnergy.set(wyvern, 1_000_000);
        player.getInventory().clearContent();
        player.setItemInHand(hand, wyvern);
        require(wyvern.use(level, player, hand) instanceof net.minecraft.world.InteractionResult.Fail, "A wyvern bow without arrows refuses to draw");
        player.getInventory().add(new ItemStack(Items.ARROW));
        wyvern.use(level, player, hand);
        require(holdBow(level, player, 50) == 1 && !player.isUsingItem() && !player.getInventory().contains(item -> item.is(Items.ARROW)),
                "Auto fire spends the last arrow");
        require(wyvern.use(level, player, hand) instanceof net.minecraft.world.InteractionResult.Fail, "Then the bow refuses to draw");
        clearBowArrows(level, player);
    }
    private void clearBowArrows(ServerLevel level, net.minecraft.server.level.ServerPlayer player) {
        for (var arrow : level.getEntities(net.solarspire.draconicnext.common.armor.ArmorContent.get().arrow.get(), player.getBoundingBox().inflate(8), arrow -> true)) arrow.discard();
    }
    private int holdBow(ServerLevel level, net.minecraft.server.level.ServerPlayer player, int ticks) {
        int before = bowArrows(level, player);
        for (int i = 0; i < ticks && player.isUsingItem(); i++) {
            player.getUseItem().onUseTick(level, player, player.getUseItemRemainingTicks());
            ((net.solarspire.draconicnext.common.armor.mixin.LivingEntityUseAccessor) player)
                    .draconicnext$setUseItemRemaining(player.getUseItemRemainingTicks() - 1);
        }
        return bowArrows(level, player) - before;
    }
    private int bowArrows(ServerLevel level, net.minecraft.server.level.ServerPlayer player) {
        return level.getEntities(net.solarspire.draconicnext.common.armor.ArmorContent.get().arrow.get(), player.getBoundingBox().inflate(8), arrow -> true).size();
    }
    private void checkPortableEnergy(ServerLevel level) {
        var item = (net.solarspire.draconicnext.common.item.CapacitorItem) DraconicNext.content().items.get("wyvern_capacitor").get();
        var inventory = new net.minecraft.world.SimpleContainer(new ItemStack(item));
        var input = itemEnergy(inventory, 0, false);
        require(input != null && input.insert(1_000_000, false) == 1_000_000, "Capacitor must expose simulated or transactional item energy");
        require(item.energy(inventory.getItem(0)).amount() == 0, "Aborted item charging must preserve empty capacitor");
        require(input.insert(1_000_000, true) == 1_000_000 && item.energy(inventory.getItem(0)).amount() == 1_000_000, "Committed item charging must update component");
        var output = itemEnergy(inventory, 0, true);
        require(output.insert(123_456, false) == 123_456 && item.energy(inventory.getItem(0)).amount() == 1_000_000, "Aborted item extraction must restore component");
        require(output.insert(123_456, true) == 123_456 && item.energy(inventory.getItem(0)).amount() == 876_544, "Committed item extraction must conserve charge");
        var component = DraconicNext.content().portableEnergy.get();
        var data = new net.solarspire.draconicnext.common.item.PortableEnergyData(876_544, 3, 2);
        inventory.getItem(0).set(component, data);
        var ops = RegistryOps.create(JsonOps.INSTANCE, level.registryAccess());
        var encoded = ItemStack.CODEC.encodeStart(ops, inventory.getItem(0)).getOrThrow();
        var decoded = ItemStack.CODEC.parse(ops, encoded).getOrThrow();
        require(decoded.get(component).equals(data) && item.energy(decoded).limits().capacity() == 140_000_000, "Item codec must preserve energy, mode and upgrade");
        var buffer = Unpooled.buffer();
        try {
            net.solarspire.draconicnext.common.item.PortableEnergyData.STREAM_CODEC.encode(buffer, data);
            require(net.solarspire.draconicnext.common.item.PortableEnergyData.STREAM_CODEC.decode(buffer).equals(data), "Portable energy component must round-trip on network");
        } finally { buffer.release(); }
        inventory.setItem(0, new ItemStack(Items.DIAMOND));
        require(input.insert(1, true) == 0 && inventory.getItem(0).is(Items.DIAMOND), "Cached item handler must reject a replaced item");
        BlockPos pos = new BlockPos(0, 130, 0);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(pos, DraconicNext.content().blocks.get("energy_infuser").get().defaultBlockState(), 3);
        var infuser = (EnergyInfuserBlockEntity) level.getBlockEntity(pos);
        infuser.setItem(0, new ItemStack(item));
        var rules = DraconicNext.core().machineRules();
        long receive = rules.infuserReceive();
        require(energy(level, pos, Direction.UP).insert(receive * 2, true) == receive, "Infuser must accept native block energy up to its input rate");
        EnergyInfuserBlockEntity.tick(level, pos, infuser.getBlockState(), infuser);
        long first = item.energy(infuser.getItem(0)).amount();
        require(first > 0 && first <= rules.infuserRate(0) && infuser.energy().amount() + first == receive && infuser.charging() && infuser.spin() == 1,
                "Infuser must start at its spin-up rate and conserve energy");
        var saved = infuser.saveWithFullMetadata(level.registryAccess());
        infuser.setRemoved();
        infuser = (EnergyInfuserBlockEntity) BlockEntity.loadStatic(pos, level.getBlockState(pos), saved, level.registryAccess());
        level.setBlockEntity(infuser);
        require(infuser.spin() == 1, "Infuser spin must survive NBT reload");
        EnergyInfuserBlockEntity.tick(level, pos, infuser.getBlockState(), infuser);
        long second = item.energy(infuser.getItem(0)).amount() - first;
        require(second > 0 && second <= rules.infuserRate(1) && infuser.energy().amount() + first + second == receive, "Infuser inventory and charge must resume across NBT reload");
        infuser.setItem(0, new ItemStack(Items.DIAMOND));
        long held = infuser.energy().amount();
        EnergyInfuserBlockEntity.tick(level, pos, infuser.getBlockState(), infuser);
        require(infuser.energy().amount() == held && !infuser.charging(), "Unsupported infuser items must not consume energy");
    }
    private void checkMenus(ServerLevel level) {
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DEPortCheck"), net.minecraft.server.level.ClientInformation.createDefault());
        var inventory = player.getInventory();
        var pos = new BlockPos(0, 100, 0);
        var generator = (GeneratorBlockEntity) level.getBlockEntity(pos);
        player.setPos(0.5, 100, 2.5);
        var menu = net.solarspire.draconicnext.common.menu.MachineMenu.forMachine(
                net.solarspire.draconicnext.common.menu.MachineMenu.Kind.GENERATOR, 1, inventory, generator);
        require(menu.stillValid(player), "Machine menu must accept a nearby player");
        require(menu.capacity() == generator.energy().limits().capacity() && menu.energy() == generator.energy().amount(), "Menu data must reconstruct 64-bit energy values");
        require(!menu.clickMenuButton(player, 0) && !menu.clickMenuButton(player, -1), "Non-fusion menus must reject control buttons");
        inventory.setItem(9, new ItemStack(Items.COAL, 3));
        require(!menu.quickMoveStack(player, 1).isEmpty() && generator.getItem(0).is(Items.COAL)
                && generator.getItem(0).getCount() == 3 && inventory.getItem(9).isEmpty(), "Shift-click must move fuel into generator exactly once");
        inventory.setItem(9, new ItemStack(Items.DIAMOND));
        require(menu.quickMoveStack(player, 1).isEmpty() && inventory.getItem(9).is(Items.DIAMOND), "Shift-click must reject invalid machine inputs");
        require(!menu.quickMoveStack(player, 0).isEmpty() && generator.isEmpty(), "Shift-click must retrieve machine contents");
        player.setPos(100, 100, 100);
        require(!menu.stillValid(player), "Machine menu must close beyond interaction range");
    }
    private void checkDirectCrystals(ServerLevel level) {
        BlockPos pos = new BlockPos(0, 140, 0), targetPos = pos.west();
        var direct = DraconicNext.content().blocks.get("direct_crystal_basic").get();
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(targetPos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(pos, direct.defaultBlockState().setValue(CrystalRelayBlock.FACING, Direction.WEST), 3);
        var crystal = (CrystalBlockEntity) level.getBlockEntity(pos);
        for (Direction side : Direction.values()) require((energy(level, pos, side) != null) == (side == Direction.WEST), "Direct crystal must expose only its attached face");
        var nativePort = energy(level, pos, Direction.WEST);
        long rate = crystal.controller().linkRate();
        require(nativePort.insert(rate * 2, true) == rate, "Input crystal must receive native energy up to its rate");
        require(crystal.externalEnergy(Direction.WEST).extract(1, false) == 0, "Input crystal must reject external extraction");
        level.setBlock(pos, level.getBlockState(pos).setValue(CrystalRelayBlock.OUTPUT, true), 3);
        require(nativePort.insert(1, true) == 0, "Cached crystal handler must respect switched output mode");
        require(crystal.externalEnergy(Direction.WEST).extract(rate / 2, true) == rate / 2 && crystal.energy().amount() == rate, "Output extraction simulation must preserve charge");
        level.setBlock(targetPos, DraconicNext.content().blocks.get("relay_crystal_basic").get().defaultBlockState(), 3);
        var target = (CrystalBlockEntity) level.getBlockEntity(targetPos);
        CrystalBlockEntity.tick(level, pos, crystal.getBlockState(), crystal);
        require(crystal.energy().amount() == 0 && target.energy().amount() == rate, "Output crystal must atomically export to attached native handler");
        require(crystal.controller().role() == net.solarspire.draconicnext.api.crystal.CrystalController.Role.SINK, "Output crystals are sinks");
        level.setBlock(pos, level.getBlockState(pos).setValue(CrystalRelayBlock.OUTPUT, false), 3);
        CrystalBlockEntity.tick(level, pos, crystal.getBlockState(), crystal);
        require(crystal.energy().amount() == rate && target.energy().amount() == 0, "Input crystal must pull from the attached native handler");
        level.setBlock(pos, level.getBlockState(pos).setValue(CrystalRelayBlock.OUTPUT, true), 3);
        var drops = net.minecraft.world.level.block.Block.getDrops(crystal.getBlockState(), level, pos, crystal);
        require(drops.size() == 1 && drops.getFirst().get(net.minecraft.core.component.DataComponents.BLOCK_STATE)
                .properties().get("output").equals("true"), "Direct crystal loot must preserve output mode");
        var restored = (CrystalBlockEntity) BlockEntity.loadStatic(pos, crystal.getBlockState(), crystal.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
        require(restored != null && restored.getBlockState().getValue(CrystalRelayBlock.FACING) == Direction.WEST
                && restored.getBlockState().getValue(CrystalRelayBlock.OUTPUT), "Direct crystal mode and facing must survive reload");
    }
    private void checkEnergyCores(ServerLevel level) {
        for (int tier = 1; tier <= 8; tier++) {
            BlockPos pos = new BlockPos(tier * 48, 160, 0);
            // The check world persists between runs: clear structures and stabilizers left by earlier runs.
            for (BlockPos clear : BlockPos.betweenClosed(pos.offset(-20, -20, -20), pos.offset(20, 20, 20))) {
                if (!level.getBlockState(clear).isAir()) level.setBlock(clear, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
            level.setBlock(pos, DraconicNext.content().blocks.get("energy_storage_core").get().defaultBlockState(), 3);
            var core = (EnergyCoreBlockEntity) level.getBlockEntity(pos);
            require(core.selectTier(tier) && !core.activate(), "Unbuilt core must reject activation at tier " + tier);
            var rule = core.controller().stabilizerRule();
            var axes = new java.util.ArrayList<Direction>(List.of(Direction.EAST, Direction.WEST));
            if (rule.count() >= 4) { axes.add(Direction.SOUTH); axes.add(Direction.NORTH); }
            if (rule.count() == 6) { axes.add(Direction.UP); axes.add(Direction.DOWN); }
            for (Direction direction : Direction.values()) {
                BlockPos centre = pos.relative(direction, rule.minDistance());
                level.setBlock(centre, Blocks.AIR.defaultBlockState(), 3);
                for (var ring : EnergyCoreController.ring(CrystalBlockEntity.grid(centre), axis(direction.getAxis()))) level.setBlock(CrystalBlockEntity.blockPos(ring), Blocks.AIR.defaultBlockState(), 3);
            }
            var materials = new java.util.LinkedHashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
            for (var requirement : core.controller().structure()) {
                var offset = requirement.offset();
                var material = switch (requirement.material()) {
                    case DRACONIUM -> DraconicNext.content().blocks.get("draconium_block").get();
                    case REDSTONE -> Blocks.REDSTONE_BLOCK;
                    case AWAKENED -> DraconicNext.content().blocks.get("draconic_block").get();
                };
                var target = pos.offset(offset.x(), offset.y(), offset.z());
                materials.put(target, material.defaultBlockState()); level.setBlock(target, material.defaultBlockState(), 3);
            }
            var stabilizerBlock = DraconicNext.content().blocks.get("energy_core_stabilizer").get().defaultBlockState();
            for (Direction direction : axes) {
                BlockPos centre = pos.relative(direction, rule.minDistance());
                level.setBlock(centre, stabilizerBlock, 3);
                if (rule.large()) for (var ring : EnergyCoreController.ring(CrystalBlockEntity.grid(centre), axis(direction.getAxis()))) level.setBlock(CrystalBlockEntity.blockPos(ring), stabilizerBlock, 3);
            }
            require(core.stabilizersValid() && core.firstInvalidBlock() == null, "Complete structure must be recognised at tier " + tier);
            require(core.activate() && !core.controller().active() && core.controller().phase() == EnergyCoreController.Phase.FORMING, "Activation must start forming at tier " + tier);
            for (int t = 0; t < EnergyCoreController.FORMING_TICKS; t++) EnergyCoreBlockEntity.tick(level, pos, level.getBlockState(pos), core);
            require(core.controller().active() && core.usable() && !core.selectTier(1), "Complete core must form and lock its tier " + tier);
            require(core.stabilizers().size() == rule.count(), "Formed core must claim its stabilizers");
            for (var entry : materials.entrySet()) {
                require(level.getBlockEntity(entry.getKey()) instanceof EnergyCorePartBlockEntity part
                        && part.belongsTo(pos) && part.original().equals(entry.getValue()), "Formation must retain the exact original block");
            }
            long charge = Math.min(9_000_000_000L, core.energy().limits().capacity());
            core.energy().restore(new net.solarspire.draconicnext.api.energy.EnergyState(charge, core.energy().limits()));
            var saved = core.saveWithFullMetadata(level.registryAccess()); core.setRemoved();
            core = (EnergyCoreBlockEntity) BlockEntity.loadStatic(pos, level.getBlockState(pos), saved, level.registryAccess());
            level.setBlockEntity(core);
            require(core.usable() && core.energy().amount() == charge && core.controller().tier() == tier, "Formed core and 64-bit charge must survive world reload");
            if (tier == 8) {
                var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                        new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DECoreCheck"), net.minecraft.server.level.ClientInformation.createDefault());
                player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.5);
                var menu = net.solarspire.draconicnext.common.menu.MachineMenu.forMachine(
                        net.solarspire.draconicnext.common.menu.MachineMenu.Kind.ENERGY_CORE, 1, player.getInventory(), core);
                require(menu.energy() == charge && menu.capacity() == Long.MAX_VALUE && menu.progress() == 8 && menu.active(), "Core menu must synchronize full 64-bit capacity and charge");
                require(!menu.clickMenuButton(player, 2) && !menu.clickMenuButton(player, 3), "Formed core menu must reject tier changes and unknown controls");
                player.setPos(0, 0, 0);
                require(!menu.clickMenuButton(player, 0) && core.controller().active(), "Remote player must not control core through stale menu");
            }
            if (tier == 8) {
                BlockPos pylonPos = pos.offset(-12, -3, 3);
                level.setBlock(pylonPos, Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(pylonPos.above(), Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(pylonPos, DraconicNext.content().blocks.get("energy_pylon").get().defaultBlockState(), 3);
                var pylon = (EnergyPylonBlockEntity) level.getBlockEntity(pylonPos);
                require(!pylon.selectNextCore(), "Pylon without glass must not connect");
                level.setBlock(pylonPos.above(), Blocks.GLASS.defaultBlockState(), 3);
                require(pylon.selectNextCore() && pylon.energy().amount() == charge, "Glass pylon must select active core in its range");
                EnergyPylonBlockEntity.tick(level, pylonPos, pylon.getBlockState(), pylon);
                require(level.getBlockState(pylonPos.above()).is(DraconicNext.content().blocks.get("energy_pylon_lens").get())
                        && pylon.lens() == 1 && pylon.connectedCore() != null, "A formed pylon turns its glass into the invisible lens and stays linked");
                var nativePort = energy(level, pylonPos, Direction.WEST);
                require(nativePort != null && nativePort.insert(123_456, false) == 123_456 && core.energy().amount() == charge, "Aborted pylon transaction must preserve core charge");
                require(nativePort.insert(123_456, true) == 123_456 && core.energy().amount() == charge + 123_456, "Pylon native input must charge the connected core");
                require(pylon.energy().extract(1, false) == 0, "Input pylon must reject extraction");
                var coreSnapshot = core.energy().snapshot();
                core.energy().restore(new net.solarspire.draconicnext.api.energy.EnergyState(Long.MAX_VALUE / 2, core.energy().limits()));
                require(pylon.getBlockState().getAnalogOutputSignal(level, pylonPos, Direction.NORTH) == 8
                        && level.getBlockState(pos).getAnalogOutputSignal(level, pos, Direction.NORTH) == 8, "Pylon and core comparators must report 1 + 14 x fill");
                core.energy().restore(coreSnapshot);
                level.setBlock(pylonPos, level.getBlockState(pylonPos).setValue(EnergyStructureBlock.OUTPUT, true), 3);
                require(nativePort.insert(1, true) == 0, "Cached native pylon must respect switched mode");
                BlockPos relayPos = pylonPos.west();
                level.setBlock(relayPos, Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(relayPos, DraconicNext.content().blocks.get("relay_crystal_basic").get().defaultBlockState(), 3);
                EnergyPylonBlockEntity.tick(level, pylonPos, pylon.getBlockState(), pylon);
                var relay = (CrystalBlockEntity) level.getBlockEntity(relayPos);
                long received = relay.energy().amount();
                require(received == relay.energy().limits().receive() && core.energy().amount() == charge + 123_456 - received, "Output pylon must export native energy with exact conservation");
                level.setBlock(relayPos, DraconicNext.content().blocks.get("grinder").get().defaultBlockState(), 3);
                EnergyCoreBlockEntity.tick(level, pos, level.getBlockState(pos), core);
                EnergyPylonBlockEntity.tick(level, pylonPos, pylon.getBlockState(), pylon);
                require(level.getBlockEntity(relayPos) instanceof net.solarspire.draconicnext.common.block.EnergyOwner grinder && grinder.energy().amount() > 0,
                        "Output pylon must power an adjacent mob grinder");
                level.setBlock(relayPos, Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(pylonPos.above(), Blocks.AIR.defaultBlockState(), 3);
                require(pylon.energy().extract(1, false) == 0, "Removing glass must disconnect pylon immediately");
            }
            if (tier == 2) {
                // The core bandwidth limits every caller per tick, and rollback points return the budget.
                long bandwidth = core.controller().bandwidth();
                var empty = core.energy().snapshot();
                core.energy().restore(new net.solarspire.draconicnext.api.energy.EnergyState(0, core.energy().limits()));
                EnergyCoreBlockEntity.tick(level, pos, level.getBlockState(pos), core);
                Runnable before = core.energy().rollbackPoint();
                require(core.energy().insert(Long.MAX_VALUE, false) == bandwidth && core.energy().insert(1, true) == 0, "Core input is limited by its bandwidth");
                before.run();
                require(core.energy().amount() == 0 && core.energy().insert(Long.MAX_VALUE, true) == bandwidth, "Rollback restores the bandwidth budget");
                core.energy().restore(empty);
            }
            if (!materials.isEmpty()) {
                BlockPos first = materials.keySet().iterator().next();
                var part = (EnergyCorePartBlockEntity) level.getBlockEntity(first);
                var partTag = part.saveWithFullMetadata(level.registryAccess());
                part.setRemoved();
                part = (EnergyCorePartBlockEntity) BlockEntity.loadStatic(first, level.getBlockState(first), partTag, level.registryAccess());
                level.setBlockEntity(part);
                var drops = net.minecraft.world.level.block.Block.getDrops(part.getBlockState(), level, first, part);
                require(drops.size() == 1 && drops.getFirst().is(materials.get(first).getBlock().asItem()), "Breaking a phased part must drop the original material");
                level.setBlock(first, Blocks.AIR.defaultBlockState(), 3);
                require(!core.controller().active() && level.getBlockState(first).isAir(), "Broken part must deactivate core without resurrecting the removed block");
                materials.remove(first);
            } else core.deactivate(null);
            for (var entry : materials.entrySet()) require(level.getBlockState(entry.getKey()).equals(entry.getValue()), "Deactivation must restore all remaining building materials");
            require(core.energy().amount() > 0 && !core.controller().active(), "Dismantling must retain energy inside inactive core");
            if (tier == 3) {
                // A schema 1 (pre-redesign) core loads idle with its charge clamped and no stabilizer claims.
                var old = core.saveWithFullMetadata(level.registryAccess());
                old.putInt("schema", 1); old.putBoolean("active", true); old.putLong("energy", Long.MAX_VALUE);
                old.putIntArray("stabilizers", new int[]{1, 2, 3, 0, 4, 5, 6, 1, 7, 8, 9, 2, 1, 1, 1, 0});
                var migrated = (EnergyCoreBlockEntity) BlockEntity.loadStatic(pos, level.getBlockState(pos), old, level.registryAccess());
                require(migrated != null && !migrated.controller().active() && migrated.stabilizers().isEmpty()
                        && migrated.energy().amount() == migrated.energy().limits().capacity(), "Old core data must load idle and clamped");
            }
        }
    }
    /**
     * Every tier built the way a player does it: the build guide targets equal the validated positions, Assemble Core
     * builds the shell from a survival inventory (taking out misplaced shell materials first), stabilizers sit at
     * different window distances and axis sets (large rings from tier 6), and the real block entity ticker forms
     * the core and claims (and hides) every stabilizer block.
     */
    private void checkEnergyCoreBuilds(ServerLevel level) {
        var blocks = DraconicNext.content().blocks;
        var stabilizerBlock = blocks.get("energy_core_stabilizer").get().defaultBlockState();
        long[] capacity = {30_000_000L, 240_000_000L, 1_800_000_000L, 12_000_000_000L, 90_000_000_000L, 640_000_000_000L, 4_800_000_000_000L, Long.MAX_VALUE};
        Direction[][] axes = {{Direction.UP, Direction.DOWN, Direction.EAST, Direction.WEST}, {Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH},
                {Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH}, {Direction.EAST, Direction.WEST, Direction.UP, Direction.DOWN},
                {Direction.SOUTH, Direction.NORTH, Direction.UP, Direction.DOWN}, {Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH},
                {Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH}, {Direction.SOUTH, Direction.NORTH, Direction.UP, Direction.DOWN}};
        for (int tier = 1; tier <= 8; tier++) {
            BlockPos pos = new BlockPos(tier * 48, 160, 96);
            for (BlockPos clear : BlockPos.betweenClosed(pos.offset(-20, -20, -20), pos.offset(20, 20, 20))) {
                if (!level.getBlockState(clear).isAir()) level.setBlock(clear, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
            level.setBlock(pos, blocks.get("energy_storage_core").get().defaultBlockState(), 3);
            var core = (EnergyCoreBlockEntity) level.getBlockEntity(pos);
            require(core.selectTier(tier), "Idle core must accept tier " + tier);
            if (tier == 1) {
                // The core colour picked in the core screen: set, saved, and back to the charge colour.
                require(core.colour() == -1 && core.setColour(0x12AB34) && core.colour() == 0x12AB34, "A core colour can be picked");
                var saved = BlockEntity.loadStatic(pos, core.getBlockState(), core.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
                require(saved instanceof EnergyCoreBlockEntity copy && copy.colour() == 0x12AB34, "The core colour survives saving");
                require(core.setColour(-1) && core.colour() == -1, "The core colour returns to the charge colour");
                require(EnergyCoreColour.at(0.5F, 3, -1) == EnergyCoreColour.charge(0.5F, 3)
                        && EnergyCoreColour.at(1F, 3, 0x0000FF) == (51 << 16 | 51 << 8 | 255) && EnergyCoreColour.at(0F, 3, 0x0000FF) == 140,
                        "Custom core colours ramp from a deep shade to a bright tone");
            }
            var controller = core.controller();
            var structure = controller.structure();
            var guide = new java.util.ArrayList<>(core.structureBlocks().entrySet());
            require(guide.size() == structure.size(), "Build guide must list every shell block at tier " + tier);
            java.util.Map<net.minecraft.world.level.block.Block, Integer> counts = new java.util.LinkedHashMap<>();
            for (int i = 0; i < structure.size(); i++) {
                var offset = structure.get(i).offset();
                var expected = switch (structure.get(i).material()) {
                    case DRACONIUM -> blocks.get("draconium_block").get();
                    case REDSTONE -> Blocks.REDSTONE_BLOCK;
                    case AWAKENED -> blocks.get("draconic_block").get();
                };
                require(guide.get(i).getKey().equals(pos.offset(offset.x(), offset.y(), offset.z())) && guide.get(i).getValue().is(expected),
                        "Build guide and assembly targets must equal the validated shell positions at tier " + tier);
                counts.merge(expected, 1, Integer::sum);
            }
            require((core.firstInvalidBlock() == null) == structure.isEmpty(), "Unbuilt shell must be reported at tier " + tier);
            var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                    new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DECoreBuilder"), net.minecraft.server.level.ClientInformation.createDefault());
            player.setPos(pos.getX() + 0.5, pos.getY() + 8, pos.getZ() + 0.5);
            var ticker = level.getBlockState(pos).getTicker(level, DraconicNext.content().energyCoreEntity.get());
            require(ticker != null, "Energy core must tick on the server");
            if (!structure.isEmpty()) {
                if (tier == 8) {
                    // Leftovers of an older layout: shell materials in the wrong places, plus a plant to build over.
                    BlockPos swappedDraconium = null, draconicSpot = null, plantSpot = null;
                    for (var entry : guide) {
                        if (entry.getValue().is(blocks.get("draconium_block").get())) {
                            if (swappedDraconium == null) swappedDraconium = entry.getKey(); else if (plantSpot == null) plantSpot = entry.getKey();
                        }
                        if (draconicSpot == null && entry.getValue().is(blocks.get("draconic_block").get())) draconicSpot = entry.getKey();
                    }
                    level.setBlock(swappedDraconium, blocks.get("draconic_block").get().defaultBlockState(), 3);
                    level.setBlock(draconicSpot, blocks.get("draconium_block").get().defaultBlockState(), 3);
                    level.setBlock(plantSpot, Blocks.SHORT_GRASS.defaultBlockState(), 2 | 16);
                    // Exactly enough once the two misplaced blocks come back: one draconium and one draconic block fewer.
                    counts.merge(blocks.get("draconium_block").get(), -1, Integer::sum);
                    counts.merge(blocks.get("draconic_block").get(), -1, Integer::sum);
                    // A foreign block aborts and builds nothing.
                    BlockPos foreign = guide.getLast().getKey();
                    level.setBlock(foreign, Blocks.STONE.defaultBlockState(), 3);
                    require(!core.startAssembly(player) && !core.assembling(), "Foreign blocks in the layout must abort assembly");
                    level.setBlock(foreign, Blocks.AIR.defaultBlockState(), 3);
                }
                if (tier <= 3) player.getAbilities().instabuild = true;
                else {
                    counts.forEach((block, count) -> player.getInventory().add(new ItemStack(block.asItem(), count)));
                    // One short of a material is refused up front.
                    var first = counts.keySet().iterator().next().asItem();
                    for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
                        if (player.getInventory().getItem(slot).is(first)) { player.getInventory().getItem(slot).shrink(1); break; }
                    }
                    require(!core.startAssembly(player), "Assembly must refuse a short inventory at tier " + tier);
                    player.getInventory().add(new ItemStack(first));
                }
                require(core.startAssembly(player) && core.assembling(), "Assembly must start at tier " + tier);
                for (int t = 0; t < 2000 && core.assembling(); t++) ticker.tick(level, pos, level.getBlockState(pos), core);
                require(!core.assembling() && core.firstInvalidBlock() == null, "Assembly must complete the shell at tier " + tier);
                if (tier > 3) {
                    int left = 0;
                    for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) left += player.getInventory().getItem(slot).getCount();
                    require(left == 0, "Assembly must use exactly the layout's materials at tier " + tier + " (left " + left + ")");
                }
            }
            var rule = controller.stabilizerRule();
            require(rule.count() == axes[tier - 1].length && rule.large() == tier >= 6, "Stabilizer rule must match tier " + tier);
            int distance = rule.minDistance() + (tier % 3) * 3;
            require(distance <= rule.maxDistance(), "Test distance must lie in the stabilizer window");
            require(!core.stabilizersValid() && !core.activate(), "Core without stabilizers must not activate at tier " + tier);
            java.util.List<BlockPos> stabilizerBlocks = new java.util.ArrayList<>();
            for (Direction direction : axes[tier - 1]) {
                BlockPos centre = pos.relative(direction, distance);
                stabilizerBlocks.add(centre);
                if (rule.large()) for (var ring : EnergyCoreController.ring(CrystalBlockEntity.grid(centre), axis(direction.getAxis()))) stabilizerBlocks.add(CrystalBlockEntity.blockPos(ring));
            }
            // All but the last block first: an incomplete arrangement (or ring) is not valid.
            for (int i = 0; i < stabilizerBlocks.size() - 1; i++) level.setBlock(stabilizerBlocks.get(i), stabilizerBlock, 3);
            require(!core.stabilizersValid(), "Incomplete stabilizers must not be valid at tier " + tier);
            level.setBlock(stabilizerBlocks.getLast(), stabilizerBlock, 3);
            // Rings form on their own as their ninth block goes in, across the axis toward the core.
            for (Direction direction : axes[tier - 1]) {
                BlockPos centre = pos.relative(direction, distance);
                var stabilizer = (EnergyStabilizerBlockEntity) level.getBlockEntity(centre);
                require(stabilizer.ringAxis() == (rule.large() ? direction.getAxis() : null) && !stabilizer.member()
                        && level.getBlockState(centre).getValue(EnergyStructureBlock.FORMED) == rule.large(),
                        "Large stabilizers must form by themselves (and single ones stay single) at tier " + tier);
                require(EnergyStructureBlock.stabilizerCore(level, stabilizer) == core, "Using a stabilizer must lead to its core at tier " + tier);
            }
            require(core.stabilizersValid(), "Complete stabilizers must be valid at tier " + tier);
            require(core.activate() && controller.phase() == EnergyCoreController.Phase.FORMING, "Activation must start forming at tier " + tier);
            for (int t = 0; t < EnergyCoreController.FORMING_TICKS + 5 && !controller.active(); t++) ticker.tick(level, pos, level.getBlockState(pos), core);
            require(controller.active() && core.usable() && core.energy().limits().capacity() == capacity[tier - 1],
                    "Core must come online with its capacity at tier " + tier);
            require(core.stabilizers().size() == rule.count(), "Online core must claim its stabilizers at tier " + tier);
            for (BlockPos block : stabilizerBlocks) {
                require(level.getBlockEntity(block) instanceof EnergyStabilizerBlockEntity stabilizer
                        && (stabilizer.member() ? !stabilizer.claimedBy(pos) && EnergyStructureBlock.stabilizerCore(level, stabilizer) == core : stabilizer.claimedBy(pos))
                        && level.getBlockState(block).getValue(EnergyStructureBlock.FORMED) == rule.large(),
                        "The core must claim single stabilizers and ring centres (ring members stay with their centre) at tier " + tier);
            }
            for (var entry : guide) require(level.getBlockEntity(entry.getKey()) instanceof EnergyCorePartBlockEntity part && part.belongsTo(pos),
                    "Shell must phase into core parts at tier " + tier);
            for (int t = 0; t < 20; t++) ticker.tick(level, pos, level.getBlockState(pos), core);
            require(controller.active(), "Online core must stay online while intact at tier " + tier);
            core.deactivate(null);
            require(!controller.active() && core.firstInvalidBlock() == null, "Deactivation must restore the shell at tier " + tier);
            for (BlockPos block : stabilizerBlocks) {
                require(level.getBlockEntity(block) instanceof EnergyStabilizerBlockEntity stabilizer && !stabilizer.claimedBy(pos)
                        && level.getBlockState(block).getValue(EnergyStructureBlock.FORMED) == rule.large(),
                        "Deactivation must release stabilizers and leave rings formed at tier " + tier);
            }
            if (rule.large()) {
                // Breaking a ring member takes the core offline and dissolves that ring.
                require(core.activate(), "Core must reactivate at tier " + tier);
                for (int t = 0; t < EnergyCoreController.FORMING_TICKS + 5 && !controller.active(); t++) ticker.tick(level, pos, level.getBlockState(pos), core);
                require(controller.active(), "Core must come back online at tier " + tier);
                level.setBlock(stabilizerBlocks.get(1), Blocks.AIR.defaultBlockState(), 3);
                require(!controller.active(), "Breaking a ring member must take the core offline at tier " + tier);
                for (int i = 0; i < 9; i++) {
                    if (i == 1) continue;
                    require(level.getBlockEntity(stabilizerBlocks.get(i)) instanceof EnergyStabilizerBlockEntity stabilizer && stabilizer.ringAxis() == null
                            && !stabilizer.member() && !level.getBlockState(stabilizerBlocks.get(i)).getValue(EnergyStructureBlock.FORMED),
                            "A broken ring must dissolve into visible single stabilizers at tier " + tier);
                }
                require(!core.stabilizersValid(), "A dissolved ring must not count as a large stabilizer at tier " + tier);
            }
        }
    }
    /**
     * Large stabilizers on their own: a flat 3x3 of stabilizer blocks forms across each axis without any core around
     * (hidden members pointing at the centre, the centre keeps the axis and survives a reload), a broken member or
     * centre dissolves it, rings with spare blocks prefer the axis toward a nearby core, tiers 1-5 reject formed rings,
     * and using a stabilizer finds the core along its axes or reports none.
     */
    private void checkLargeStabilizers(ServerLevel level) {
        var stabilizerBlock = DraconicNext.content().blocks.get("energy_core_stabilizer").get().defaultBlockState();
        BlockPos base = new BlockPos(0, 160, 192);
        for (BlockPos clear : BlockPos.betweenClosed(base.offset(-24, -20, -20), base.offset(40, 20, 20))) {
            if (!level.getBlockState(clear).isAir()) level.setBlock(clear, Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        int index = 0;
        for (Direction.Axis ringAxis : Direction.Axis.values()) {
            BlockPos centre = base.offset(index++ * 8, 0, 0);
            var ring = EnergyCoreController.ring(CrystalBlockEntity.grid(centre), axis(ringAxis)).stream().map(CrystalBlockEntity::blockPos).toList();
            level.setBlock(centre, stabilizerBlock, 3);
            for (int i = 0; i < ring.size() - 1; i++) level.setBlock(ring.get(i), stabilizerBlock, 3);
            var controller = (EnergyStabilizerBlockEntity) level.getBlockEntity(centre);
            require(controller.ringAxis() == null && !level.getBlockState(centre).getValue(EnergyStructureBlock.FORMED), "Eight blocks must not form a ring");
            level.setBlock(ring.getLast(), stabilizerBlock, 3);
            require(controller.ringAxis() == ringAxis && level.getBlockState(centre).getValue(EnergyStructureBlock.FORMED)
                    && level.getBlockState(centre).getRenderShape() == net.minecraft.world.level.block.RenderShape.INVISIBLE,
                    "A complete 3x3 must form a large stabilizer by itself across " + ringAxis);
            for (BlockPos member : ring) {
                require(level.getBlockEntity(member) instanceof EnergyStabilizerBlockEntity stabilizer && stabilizer.member()
                        && stabilizer.controllerPos().equals(centre) && level.getBlockState(member).getValue(EnergyStructureBlock.FORMED)
                        && level.getBlockState(member).getRenderShape() == net.minecraft.world.level.block.RenderShape.INVISIBLE,
                        "Ring members must hide and point at their centre across " + ringAxis);
                var drops = net.minecraft.world.level.block.Block.getDrops(level.getBlockState(member), level, member, level.getBlockEntity(member));
                require(drops.size() == 1 && drops.getFirst().is(stabilizerBlock.getBlock().asItem()), "A hidden ring member must drop its stabilizer");
            }
            require(EnergyStructureBlock.stabilizerCore(level, (EnergyStabilizerBlockEntity) level.getBlockEntity(ring.getFirst())) == null,
                    "A ring without a core nearby must report no core");
            var reloaded = (EnergyStabilizerBlockEntity) BlockEntity.loadStatic(centre, level.getBlockState(centre),
                    controller.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
            require(reloaded != null && reloaded.ringAxis() == ringAxis, "A formed ring must survive a reload");
            // Breaking a member dissolves the ring; replacing it forms the ring again; breaking the centre dissolves it too.
            level.setBlock(ring.get(3), Blocks.AIR.defaultBlockState(), 3);
            require(controller.ringAxis() == null && !level.getBlockState(centre).getValue(EnergyStructureBlock.FORMED), "Breaking a member must dissolve the ring");
            for (BlockPos member : ring) {
                if (member.equals(ring.get(3))) continue;
                require(level.getBlockEntity(member) instanceof EnergyStabilizerBlockEntity stabilizer && !stabilizer.member()
                        && !level.getBlockState(member).getValue(EnergyStructureBlock.FORMED), "Dissolved ring blocks must be visible single stabilizers again");
            }
            level.setBlock(ring.get(3), stabilizerBlock, 3);
            require(controller.ringAxis() == ringAxis, "Replacing the missing block must form the ring again");
            level.setBlock(centre, Blocks.AIR.defaultBlockState(), 3);
            for (BlockPos member : ring) {
                require(level.getBlockEntity(member) instanceof EnergyStabilizerBlockEntity stabilizer && !stabilizer.member()
                        && !level.getBlockState(member).getValue(EnergyStructureBlock.FORMED), "Breaking the centre must dissolve the ring");
            }
            for (BlockPos member : ring) level.setBlock(member, Blocks.AIR.defaultBlockState(), 3);
        }
        // A tier 6 core and a tier 5 core with formed rings facing them along X and Z.
        for (int tier : new int[]{5, 6}) {
            BlockPos pos = base.offset(tier == 5 ? -4 : 24, 0, 0);
            level.setBlock(pos, DraconicNext.content().blocks.get("energy_storage_core").get().defaultBlockState(), 3);
            var core = (EnergyCoreBlockEntity) level.getBlockEntity(pos);
            require(core.selectTier(tier), "Idle core must accept tier " + tier);
            int distance = core.controller().stabilizerRule().minDistance();
            for (Direction direction : List.of(Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH)) {
                BlockPos centre = pos.relative(direction, distance);
                var ring = EnergyCoreController.ring(CrystalBlockEntity.grid(centre), axis(direction.getAxis())).stream().map(CrystalBlockEntity::blockPos).toList();
                if (direction == Direction.NORTH) {
                    // Two crossing rings complete at once (placed without updates, then used): the one facing the
                    // core wins over the default X-first order, and the spare blocks are taken away again.
                    var spare = new java.util.ArrayList<BlockPos>();
                    for (var offset : EnergyCoreController.ring(CrystalBlockEntity.grid(centre), EnergyCoreController.Axis.X)) {
                        BlockPos block = CrystalBlockEntity.blockPos(offset);
                        if (!ring.contains(block)) spare.add(block);
                    }
                    level.setBlock(centre, stabilizerBlock, 2);
                    for (BlockPos member : ring) level.setBlock(member, stabilizerBlock, 2);
                    for (BlockPos block : spare) level.setBlock(block, stabilizerBlock, 2);
                    require(EnergyStructureBlock.stabilizerCore(level, (EnergyStabilizerBlockEntity) level.getBlockEntity(centre)) == core,
                            "Using a stabilizer that completes a ring must form it and find the core");
                    for (BlockPos block : spare) level.setBlock(block, Blocks.AIR.defaultBlockState(), 3);
                } else {
                    level.setBlock(centre, stabilizerBlock, 3);
                    for (BlockPos member : ring) level.setBlock(member, stabilizerBlock, 3);
                }
                require(((EnergyStabilizerBlockEntity) level.getBlockEntity(centre)).ringAxis() == direction.getAxis(), "Ring must lie across the line to the core");
                require(EnergyStructureBlock.stabilizerCore(level, (EnergyStabilizerBlockEntity) level.getBlockEntity(ring.getFirst())) == core,
                        "Using a ring member must lead to the core the ring faces");
            }
            require(core.stabilizersValid() == (tier >= 6), tier >= 6 ? "Tier 6 must accept formed large stabilizers" : "Tier 5 must reject formed large stabilizers");
            for (BlockPos clear : BlockPos.betweenClosed(pos.offset(-12, -2, -12), pos.offset(12, 2, 12))) {
                if (!level.getBlockState(clear).isAir()) level.setBlock(clear, Blocks.AIR.defaultBlockState(), 3);
            }
        }
        // A single stabilizer leads to the nearest core on its axes.
        BlockPos corePos = base.offset(0, 10, 0), single = corePos.above(6), lonely = corePos.offset(3, 3, 3);
        level.setBlock(corePos, DraconicNext.content().blocks.get("energy_storage_core").get().defaultBlockState(), 3);
        level.setBlock(single, stabilizerBlock, 3);
        level.setBlock(lonely, stabilizerBlock, 3);
        require(EnergyStructureBlock.stabilizerCore(level, (EnergyStabilizerBlockEntity) level.getBlockEntity(single)) == level.getBlockEntity(corePos),
                "A single stabilizer must find the core on its axis");
        require(EnergyStructureBlock.stabilizerCore(level, (EnergyStabilizerBlockEntity) level.getBlockEntity(lonely)) == null,
                "A stabilizer off the core's axes must report no core");
        for (BlockPos clear : List.of(corePos, single, lonely)) level.setBlock(clear, Blocks.AIR.defaultBlockState(), 3);
    }
    private static net.solarspire.draconicnext.api.energy.EnergyCoreController.Axis axis(Direction.Axis axis) {
        return switch (axis) {
            case X -> EnergyCoreController.Axis.X; case Y -> EnergyCoreController.Axis.Y; case Z -> EnergyCoreController.Axis.Z;
        };
    }
    private void checkCreativeEnergy(ServerLevel level) {
        BlockPos pos = new BlockPos(0, 180, 0);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(pos, DraconicNext.content().blocks.get("creative_rf_source").get().defaultBlockState(), 3);
        var source = (CreativeEnergyBlockEntity) level.getBlockEntity(pos);
        for (Direction direction : Direction.values()) {
            var nativePort = energy(level, pos, direction);
            require(nativePort != null && nativePort.insert(Integer.MAX_VALUE, true) == Integer.MAX_VALUE,
                    "Creative source must accept native energy without changing its infinite supply");
            BlockPos neighbor = pos.relative(direction);
            level.setBlock(neighbor, Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(neighbor, DraconicNext.content().blocks.get("relay_crystal_basic").get().defaultBlockState(), 3);
        }
        CreativeEnergyBlockEntity.tick(level, pos, source.getBlockState(), source);
        for (Direction direction : Direction.values()) {
            var relay = (CrystalBlockEntity) level.getBlockEntity(pos.relative(direction));
            require(relay.energy().amount() == relay.energy().limits().receive(), "Creative source must feed every adjacent native receiver at its rate");
        }
        require(source.energy().amount() == Long.MAX_VALUE / 2 && source.energy().limits().capacity() == Long.MAX_VALUE,
                "Creative source output must not consume its infinite supply");
    }
    private void checkDisenchanter(ServerLevel level) {
        BlockPos pos = new BlockPos(0, 240, 0);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3); level.setBlock(pos, DraconicNext.content().blocks.get("diss_enchanter").get().defaultBlockState(), 3);
        var machine = (DisenchanterBlockEntity) level.getBlockEntity(pos);
        var registry = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var sharpness = registry.getOrThrow(Enchantments.SHARPNESS); var unbreaking = registry.getOrThrow(Enchantments.UNBREAKING);
        int selected = registry.getId(sharpness.value());
        var input = new ItemStack(Items.DIAMOND_SWORD); input.enchant(sharpness, 3); input.enchant(unbreaking, 1);
        input.set(net.minecraft.core.component.DataComponents.REPAIR_COST, 17); input.setDamageValue(19);
        require(machine.canPlaceItem(0, input) && !machine.canPlaceItem(0, new ItemStack(Items.DIAMOND_SWORD)) && machine.canPlaceItem(1, new ItemStack(Items.BOOK))
                && !machine.canPlaceItem(2, new ItemStack(Items.BOOK)), "Disenchanter slots must validate enchanted tools, plain books and output access");
        machine.setItem(0, input); machine.setItem(1, new ItemStack(Items.BOOK, 2));
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DEEnchantCheck"), net.minecraft.server.level.ClientInformation.createDefault());
        player.setPos(.5, 240, 2.5); player.getAbilities().instabuild = false;
        var menu = net.solarspire.draconicnext.common.menu.MachineMenu.forMachine(net.solarspire.draconicnext.common.menu.MachineMenu.Kind.DISENCHANTER, 1, player.getInventory(), machine);
        player.containerMenu = menu;
        require(!menu.clickMenuButton(player, selected) && machine.getItem(1).getCount() == 2 && machine.getItem(2).isEmpty(), "Insufficient levels must leave disenchanter inventory unchanged");
        player.experienceLevel = 30;
        require(!menu.clickMenuButton(player, Integer.MAX_VALUE) && !menu.clickMenuButton(player, -1), "Unregistered enchantment menu IDs must be rejected");
        require(menu.clickMenuButton(player, selected), "Valid native disenchanter menu selection must extract requested enchantment");
        var book = machine.getItem(2).getOrDefault(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS, net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
        int paid = 30 - DisenchanterBlockEntity.cost(sharpness, 3, DraconicNext.config().tweaks().disenchanterCostMultiplier());
        require(machine.getItem(2).is(Items.ENCHANTED_BOOK) && book.getLevel(sharpness) == 3 && book.size() == 1 && machine.getItem(1).getCount() == 1 && player.experienceLevel == paid,
                "Extraction must produce one matching book, consume one plain book and charge its level cost");
        require(machine.getItem(0).getEnchantments().getLevel(sharpness) == 0 && machine.getItem(0).getEnchantments().getLevel(unbreaking) == 1
                && machine.getItem(0).getOrDefault(net.minecraft.core.component.DataComponents.REPAIR_COST, 0) == 17 && machine.getItem(0).getDamageValue() == 19,
                "Extraction must preserve other enchantments, item damage and the repair cost while enchantments remain");
        require(!menu.clickMenuButton(player, registry.getId(unbreaking.value())) && player.experienceLevel == paid, "Occupied output must prevent extraction and XP loss");
        var tag = machine.saveWithFullMetadata(level.registryAccess()); machine.setRemoved();
        machine = (DisenchanterBlockEntity) BlockEntity.loadStatic(pos, level.getBlockState(pos), tag, level.registryAccess()); level.setBlockEntity(machine);
        require(machine.getItem(0).getEnchantments().getLevel(unbreaking) == 1 && machine.getItem(2).is(Items.ENCHANTED_BOOK), "Disenchanter components and output must survive NBT reload");
        machine.removeItem(2, 1); player.getAbilities().instabuild = true; player.experienceLevel = 0;
        require(machine.extract(player, registry.getId(unbreaking.value())) && player.experienceLevel == 0 && machine.getItem(0).getEnchantments().isEmpty()
                && machine.getItem(0).getOrDefault(net.minecraft.core.component.DataComponents.REPAIR_COST, 0) == 0, "Creative extraction must skip XP cost and clear final enchantment repair penalty");
        var vanishing = registry.getOrThrow(Enchantments.VANISHING_CURSE);
        var cursed = new ItemStack(Items.DIAMOND_SWORD); cursed.enchant(vanishing, 1);
        machine.setItem(0, cursed); machine.setItem(2, ItemStack.EMPTY);
        require(!machine.extract(player, registry.getId(vanishing.value())) && machine.getItem(2).isEmpty(), "Curses cannot be extracted");
        // Retain a predictable input for the real client selection check.
        var clientInput = new ItemStack(Items.DIAMOND_SWORD); clientInput.enchant(sharpness, 3);
        machine.setItem(0, clientInput); machine.setItem(1, new ItemStack(Items.BOOK)); machine.setItem(2, ItemStack.EMPTY);
        player.getAbilities().mayBuild = false;
        require(!machine.extract(player, selected), "Players without building permission must not extract enchantments");
        player.getAbilities().mayBuild = true; player.setPos(100, 240, 100);
        require(!machine.extract(player, selected), "Remote disenchantment must be rejected");
    }
    /** Transport family (docs/next/transport.md): lenient advanced data, list editing, bound pairs, receptacle portals, pedestal recharge. */
    private void checkTransport(ServerLevel level) {
        var content = DraconicNext.content();
        var transport = net.solarspire.draconicnext.common.transport.TransportContent.get();
        var ops = RegistryOps.create(JsonOps.INSTANCE, level.registryAccess());
        // Older stacks: overlong names, too many entries, an old row/offset selection and an overfull tank must still load.
        var legacyish = new com.google.gson.JsonObject();
        var list = new com.google.gson.JsonArray();
        var destinationJson = net.solarspire.draconicnext.common.item.DislocatorDestination.CODEC.encodeStart(ops,
                new net.solarspire.draconicnext.common.item.DislocatorDestination(level.dimension(), 1.5, 200, 2.5, 0, 0)).getOrThrow();
        for (int i = 0; i < 70; i++) {
            var entry = new com.google.gson.JsonObject();
            entry.addProperty("name", "Destination number " + i + " with a rather long descriptive name");
            entry.add("destination", destinationJson);
            list.add(entry);
        }
        legacyish.add("destinations", list); legacyish.addProperty("row", 4); legacyish.addProperty("offset", 9); legacyish.addProperty("fuel", 9999);
        var decoded = net.solarspire.draconicnext.common.transport.AdvancedDislocatorData.CODEC.parse(ops, legacyish).getOrThrow();
        require(decoded.destinations().size() == 64 && decoded.fuel() == 512 && decoded.selected() == 0
                && decoded.destinations().getFirst().name().length() == 32, "Older advanced dislocator data must load clamped");
        // List editing through the payload handler with a server-side player.
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DETransportCheck"), net.minecraft.server.level.ClientInformation.createDefault());
        player.setPos(.5, 236, .5);
        var advanced = new ItemStack(transport.advancedDislocator.get());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, advanced);
        for (String name : new String[]{"Home", "Mine", "Tower"}) {
            net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.handle(new net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload(
                    net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.Action.ADD, 0, 0, name), player);
        }
        var data = net.solarspire.draconicnext.common.transport.AdvancedDislocatorItem.data(advanced);
        require(data.destinations().size() == 3 && data.selected() == 2 && data.selectedEntry().name().equals("Tower"), "Adding selects the new destination");
        net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.handle(net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.of(
                net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.Action.CYCLE, 0, 1), player);
        require(net.solarspire.draconicnext.common.transport.AdvancedDislocatorItem.data(advanced).selected() == 0, "Cycling wraps past the end");
        net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.handle(net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.of(
                net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.Action.MOVE, 0, 0), player);
        data = net.solarspire.draconicnext.common.transport.AdvancedDislocatorItem.data(advanced);
        require(data.destinations().get(1).name().equals("Home") && data.selected() == 1, "Moving an entry swaps it and the selection follows");
        net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.handle(net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.of(
                net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.Action.LOCK, 1, 1), player);
        net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.handle(net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.of(
                net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.Action.REMOVE, 1, 0), player);
        require(net.solarspire.draconicnext.common.transport.AdvancedDislocatorItem.data(advanced).destinations().size() == 3, "Locked entries cannot be removed");
        net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.handle(net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.of(
                net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload.Action.REMOVE, 2, 0), player);
        data = net.solarspire.draconicnext.common.transport.AdvancedDislocatorItem.data(advanced);
        require(data.destinations().size() == 2 && data.selected() == 1, "Removing keeps the selection index inside the list");
        // Bound pair: using the unbound item yields halves a and b; a half on a pedestal is found from the other half.
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(transport.p2pDislocator.get()));
        transport.p2pDislocator.get().use(level, player, net.minecraft.world.InteractionHand.MAIN_HAND);
        var halfA = player.getMainHandItem();
        ItemStack halfB = ItemStack.EMPTY;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            var candidate = player.getInventory().getItem(slot);
            if (candidate != halfA && candidate.is(transport.boundDislocator.get())) halfB = candidate;
        }
        var linkA = net.solarspire.draconicnext.common.transport.BoundDislocatorItem.link(halfA);
        var linkB = net.solarspire.draconicnext.common.transport.BoundDislocatorItem.link(halfB);
        require(linkA != null && linkB != null && linkA.partnerId().equals(linkB.linkId()) && linkA.linkId().endsWith("/a"), "Pair creation must link halves a and b");
        BlockPos pedestalPos = new BlockPos(3, 236, 3);
        level.setBlock(pedestalPos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(pedestalPos, content.blocks.get("dislocator_pedestal").get().defaultBlockState(), 3);
        var pedestal = (DislocatorPedestalBlockEntity) level.getBlockEntity(pedestalPos);
        pedestal.setItem(0, halfB.copy());
        var arrival = net.solarspire.draconicnext.common.transport.BoundDislocatorItem.resolve(level.getServer(), linkA, player);
        require(arrival != null && arrival.x() == 3.5 && arrival.y() == 237, "A half resting on a pedestal must be found on top of it");
        // Pedestal recharge: a worn basic dislocator regains one charge per interval.
        var worn = new ItemStack(content.items.get("dislocator").get());
        worn.setDamageValue(5);
        pedestal.setItem(0, worn);
        int interval = DraconicNext.core().transportRules().pedestalRechargeInterval();
        for (int tick = 0; tick < interval; tick++) DislocatorPedestalBlockEntity.tick(level, pedestalPos, pedestal.getBlockState(), pedestal);
        require(pedestal.getItem(0).getDamageValue() == 4, "A resting basic dislocator must regain one charge per interval");
        level.setBlock(pedestalPos, Blocks.AIR.defaultBlockState(), 3);
        checkReceptacle(level);
    }
    /** A 3 x 3 portal standing on its receptacle: lights on insertion, goes out under redstone, charges one charge per traveller. */
    private void checkReceptacle(ServerLevel level) {
        var content = DraconicNext.content();
        var transport = net.solarspire.draconicnext.common.transport.TransportContent.get();
        BlockPos base = new BlockPos(8, 228, 8);
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(-1, -1, -3), base.offset(1, 5, 3))) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        var frame = content.blocks.get("infused_obsidian").get().defaultBlockState();
        for (int y = 0; y <= 4; y++) for (int z = -2; z <= 2; z++) {
            boolean opening = y >= 1 && y <= 3 && Math.abs(z) <= 1;
            if (!opening && !(y == 0 && z == 0)) level.setBlock(base.offset(0, y, z), frame, 3);
        }
        level.setBlock(base, transport.receptacle.get().defaultBlockState(), 3);
        var receptacle = (net.solarspire.draconicnext.common.transport.DislocatorReceptacleBlockEntity) level.getBlockEntity(base);
        var dislocator = new ItemStack(content.items.get("dislocator").get());
        dislocator.set(content.dislocatorDestination.get(), new net.solarspire.draconicnext.common.item.DislocatorDestination(level.dimension(), 12.5, 228, 8.5, 0, 0));
        receptacle.setItem(0, dislocator);
        var portal = transport.portal.get();
        require(receptacle.active() && level.getBlockState(base.offset(0, 2, 0)).is(portal) && level.getBlockState(base.offset(0, 3, 1)).is(portal),
                "Inserting a bound dislocator must light the framed portal");
        level.setBlock(base.below(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
        require(!receptacle.active() && level.getBlockState(base.offset(0, 2, 0)).isAir(), "Redstone power must put the portal out");
        level.setBlock(base.below(), Blocks.AIR.defaultBlockState(), 3);
        require(receptacle.active() && level.getBlockState(base.offset(0, 2, 0)).is(portal), "Removing the power must relight the portal");
        var pig = net.minecraft.world.entity.EntityTypes.PIG.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        pig.setPos(base.getX() + .5, base.getY() + 1, base.getZ() + .5); pig.setNoAi(true); level.addFreshEntity(pig);
        receptacle.handleEntity(pig);
        net.solarspire.draconicnext.common.transport.DislocatorReceptacleBlockEntity.tick(level, base, level.getBlockState(base), receptacle);
        require(Math.abs(pig.getX() - 12.5) < .001 && receptacle.getItem(0).getDamageValue() == 1, "Portal travel must move the entity for one charge");
        receptacle.handleEntity(pig);
        net.solarspire.draconicnext.common.transport.DislocatorReceptacleBlockEntity.tick(level, base, level.getBlockState(base), receptacle);
        require(receptacle.getItem(0).getDamageValue() == 1, "Travellers must wait out the re-entry cooldown");
        pig.discard();
        var spent = receptacle.getItem(0).copy();
        spent.setDamageValue(spent.getMaxDamage() - 1);
        receptacle.setItem(0, spent);
        require(!receptacle.active(), "A dislocator on its last charge must not light a portal");
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(-1, -1, -3), base.offset(1, 5, 3))) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }
    /** Draconic Next guardian (docs/next/guardian.md): the aegis takes hits before health, crystal wards break on exposure. */
    private void checkGuardianAegis(ServerLevel level) {
        var content = net.solarspire.draconicnext.common.guardian.GuardianContent.get();
        var guardian = content.guardian.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        require(guardian != null, "Guardian entity must be creatable");
        guardian.snapTo(64.5, 240, 64.5);
        guardian.tickCount = 100;
        float max = guardian.controller().maxShield();
        guardian.setShieldPower(max);
        float health = guardian.getHealth();
        var source = level.damageSources().generic();
        require(guardian.hurtServer(level, source, 100F) && guardian.getShieldPower() < max && guardian.getHealth() == health,
                "Guardian aegis must absorb hits before health");
        guardian.setShieldPower(0F);
        for (int i = 0; i < 40; i++) guardian.controller().observe(1);
        require(guardian.hurtServer(level, source, 100F) && guardian.getHealth() < health && guardian.getHealth() > health - guardian.getMaxHealth() * 0.05F - 0.01F,
                "Guardian health takes capped damage once the aegis is down");
        // 1.12.2 pacing: bolts hold their cruising speed and the laser is charged in three seconds.
        var mouth = new net.minecraft.world.phys.Vec3(64.5, 250, 64.5);
        net.solarspire.draconicnext.common.guardian.GuardianProjectile.fire(level, guardian, mouth, new net.minecraft.world.phys.Vec3(1, 0, 0), null,
                net.solarspire.draconicnext.common.guardian.DraconicGuardian.BOLT_RADIUS, net.solarspire.draconicnext.common.guardian.DraconicGuardian.BOLT_POWER);
        var bolts = level.getEntitiesOfClass(net.solarspire.draconicnext.common.guardian.GuardianProjectile.class, new net.minecraft.world.phys.AABB(mouth, mouth).inflate(2));
        require(bolts.size() == 1, "A guardian bolt must spawn at the mouth");
        var bolt = bolts.getFirst();
        for (int i = 0; i < 5; i++) bolt.tick();
        double boltSpeed = bolt.getDeltaMovement().length();
        require(Math.abs(boltSpeed - net.solarspire.draconicnext.common.guardian.GuardianProjectile.SPEED) < 0.05 && boltSpeed > 2.4,
                "Guardian bolts must hold their cruising speed, got " + boltSpeed);
        bolt.discard();
        guardian.phases().set(net.solarspire.draconicnext.api.guardian.GuardianPhase.SIPHON_LASER);
        require(guardian.isImmune(), "The guardian is immune while it charges the laser");
        for (int i = 0; i < net.solarspire.draconicnext.common.guardian.phase.SiphonLaserPhase.CHARGE && guardian.isImmune(); i++) {
            guardian.phases().current().serverTick(level);
        }
        require(!guardian.isImmune() && net.solarspire.draconicnext.common.guardian.phase.SiphonLaserPhase.CHARGE <= 60,
                "The laser must finish charging within three seconds");
        guardian.discard();
        var crystal = content.crystal.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        require(crystal != null && crystal.ward() > 0, "Guardian crystals start warded");
        crystal.snapTo(70.5, 240, 64.5);
        require(crystal.hurtServer(level, source, crystal.ward() + 1) && crystal.ward() == 0 && !crystal.isRemoved(), "An emptied ward exposes the crystal");
        require(crystal.hurtServer(level, source, 1F) && crystal.isRemoved(), "An exposed crystal breaks on the next hit");
    }
    /**
     * The leash (docs/next/guardian.md section 1.3): ticked through its real flight, the guardian never leaves the arena
     * while it chases a player standing past the edge (barrages, dives, strafes, patrol), and one found far outside
     * flies straight home without ever getting further away.
     */
    private void checkGuardianLeash(ServerLevel level) {
        var content = net.solarspire.draconicnext.common.guardian.GuardianContent.get();
        var guardian = content.guardian.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        require(guardian != null, "Guardian entity must be creatable");
        BlockPos origin = new BlockPos(0, 180, 0);
        guardian.setArenaOrigin(origin);
        guardian.snapTo(60.5, 216, 0.5);
        guardian.tickCount = 100;
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DELeashCheck"), net.minecraft.server.level.ClientInformation.createDefault());
        player.setPos(118.5, 181, 0.5);
        require(guardian.isAgroTarget(player), "The leash check needs a valid target");
        double worst = 0, lowest = Double.MAX_VALUE, highest = -Double.MAX_VALUE;
        var phases = new net.solarspire.draconicnext.api.guardian.GuardianPhase[]{net.solarspire.draconicnext.api.guardian.GuardianPhase.BARRAGE,
                net.solarspire.draconicnext.api.guardian.GuardianPhase.DIVE, net.solarspire.draconicnext.api.guardian.GuardianPhase.STRAFE,
                net.solarspire.draconicnext.api.guardian.GuardianPhase.CIRCLE};
        int tick = 0;
        for (int round = 0; round < 8; round++) {
            guardian.phases().set(net.solarspire.draconicnext.api.guardian.GuardianPhase.CIRCLE);
            guardian.phases().set(phases[round % phases.length]).setTarget(player);
            for (int i = 0; i < 200; i++, tick++) {
                // The player strolls round the outside of the arena, just past the edge.
                double angle = tick * 0.004D;
                player.setPos(origin.getX() + 0.5 + Math.cos(angle) * 118, origin.getY() + 1, origin.getZ() + 0.5 + Math.sin(angle) * 118);
                guardian.aiStep();
                worst = Math.max(worst, net.solarspire.draconicnext.common.guardian.GuardianLeash.horizontal(guardian.position(), origin));
                lowest = Math.min(lowest, guardian.getY() - origin.getY());
                highest = Math.max(highest, guardian.getY() - origin.getY());
            }
        }
        require(worst <= net.solarspire.draconicnext.common.guardian.GuardianLeash.HARD + 0.01,
                "The guardian must stay within the leash while chasing a player past the edge, strayed to " + worst);
        require(lowest >= net.solarspire.draconicnext.common.guardian.GuardianLeash.HARD_FLOOR - 0.01
                && highest <= net.solarspire.draconicnext.common.guardian.GuardianLeash.HARD_CEILING + 0.01,
                "The guardian must keep to the arena's altitude band, flew " + lowest + " to " + highest);
        // Found far outside (a reload, a bad state): straight home, never further out.
        guardian.phases().set(net.solarspire.draconicnext.api.guardian.GuardianPhase.CIRCLE);
        guardian.snapTo(400.5, 216, 0.5);
        guardian.setDeltaMovement(new net.minecraft.world.phys.Vec3(2, 0, 0));
        double start = net.solarspire.draconicnext.common.guardian.GuardianLeash.horizontal(guardian.position(), origin), furthest = start;
        for (int i = 0; i < 600; i++) {
            guardian.aiStep();
            furthest = Math.max(furthest, net.solarspire.draconicnext.common.guardian.GuardianLeash.horizontal(guardian.position(), origin));
        }
        double end = net.solarspire.draconicnext.common.guardian.GuardianLeash.horizontal(guardian.position(), origin);
        require(furthest <= start + 0.01 && end <= net.solarspire.draconicnext.common.guardian.GuardianLeash.RETURN,
                "A guardian found far outside must fly home, went from " + start + " to " + furthest + " and ended at " + end);
        // Patrol: settled on its ring, it holds a steady altitude over the arena.
        double patrolLow = Double.MAX_VALUE, patrolHigh = -Double.MAX_VALUE, patrolFar = 0;
        for (int i = 0; i < 400; i++) {
            guardian.aiStep();
            if (i < 200) continue;
            patrolLow = Math.min(patrolLow, guardian.getY() - origin.getY());
            patrolHigh = Math.max(patrolHigh, guardian.getY() - origin.getY());
            patrolFar = Math.max(patrolFar, net.solarspire.draconicnext.common.guardian.GuardianLeash.horizontal(guardian.position(), origin));
        }
        require(patrolLow >= 20 && patrolHigh <= 56 && patrolFar <= net.solarspire.draconicnext.common.guardian.GuardianLeash.RADIUS,
                "The patrol must hold a steady altitude over the arena, flew " + patrolLow + " to " + patrolHigh + " up and " + patrolFar + " out");
        guardian.discard();
        for (var bolt : level.getEntitiesOfClass(net.solarspire.draconicnext.common.guardian.GuardianProjectile.class,
                new net.minecraft.world.phys.AABB(origin).inflate(512))) bolt.discard();
    }
    private void checkGuardianRecords(ServerLevel level) {
        BlockPos pos = new BlockPos(0, 230, 0);
        for (String track : net.solarspire.draconicnext.common.DEContent.GUARDIAN_TRACKS) {
            var stack = new ItemStack(DraconicNext.content().items.get("record_guardian_" + track).get());
            var song = net.minecraft.world.item.JukeboxSong.fromStack(stack).orElseThrow().value();
            require(song.lengthInSeconds() > 260 && song.lengthInSeconds() < 450 && song.comparatorOutput() == 1,
                    "Guardian record must resolve native song with measured duration and legacy comparator strength");
            require(song.soundEvent().value().location().equals(DraconicNext.id("guardian_" + track)), "Guardian record must resolve matching sound event");
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3); level.setBlock(pos, Blocks.JUKEBOX.defaultBlockState(), 3);
            var jukebox = (net.minecraft.world.level.block.entity.JukeboxBlockEntity) level.getBlockEntity(pos);
            jukebox.setTheItem(stack);
            require(jukebox.getSongPlayer().isPlaying() && jukebox.getSongPlayer().getSong().equals(song), "Native jukebox must play guardian record");
            var restored = (net.minecraft.world.level.block.entity.JukeboxBlockEntity) BlockEntity.loadStatic(pos, jukebox.getBlockState(), jukebox.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
            require(restored.getTheItem().is(stack.getItem()) && restored.getSongPlayer().getSong().equals(song), "Jukebox must preserve guardian record and song state across reload");
            require(song.hasFinished(song.lengthInTicks() + 21), "Native guardian song must end after measured track duration");
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }
    private void checkUtilityItems(ServerLevel level) {
        var content = DraconicNext.content();
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DEUtilityCheck"), net.minecraft.server.level.ClientInformation.createDefault());
        player.setPos(.5, 210, .5); player.setYRot(123); player.setXRot(-12); player.setHealth(20);
        player.getAbilities().instabuild = false;
        var item = (net.solarspire.draconicnext.common.item.DislocatorItem) content.items.get("dislocator").get();
        var stack = new ItemStack(item); player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
        require(item.bind(stack, player) && !item.bind(stack, player), "Basic dislocator must bind exactly once");
        var destination = stack.get(content.dislocatorDestination.get());
        var ops = RegistryOps.create(JsonOps.INSTANCE, level.registryAccess());
        var codec = net.solarspire.draconicnext.common.item.DislocatorDestination.CODEC;
        var encoded = codec.encodeStart(ops, destination).getOrThrow();
        require(codec.parse(ops, encoded).getOrThrow().equals(destination), "Dislocator destination must persist coordinates, dimension and rotation");
        var invalid = encoded.deepCopy().getAsJsonObject(); invalid.addProperty("x", 30_000_001);
        require(codec.parse(ops, invalid).error().isPresent(), "Dislocator destination codec must reject out-of-world coordinates");
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        try {
            var stream = net.solarspire.draconicnext.common.item.DislocatorDestination.STREAM_CODEC;
            stream.encode(buffer, destination);
            require(stream.decode(buffer).equals(destination), "Dislocator network component must round-trip");
        } finally { buffer.release(); }
        var pig = net.minecraft.world.entity.EntityTypes.PIG.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        pig.setPos(12, 210, 12); pig.setNoAi(true); level.addFreshEntity(pig);
        require(item.teleport(stack, player, pig, net.minecraft.world.InteractionHand.MAIN_HAND, true) == pig, "Dislocator must teleport a mob through native transition");
        require(pig.position().distanceTo(player.position()) < .001 && pig.getYRot() == 123 && pig.getXRot() == -12,
                "Dislocator must restore bound coordinates and rotation");
        require(player.getHealth() == 20 && stack.getDamageValue() == 2, "Sending a mob must cost two charges and no health");
        var self = net.solarspire.draconicnext.api.transport.TransportRules.Use.SELF;
        player.setHealth(4.5f); player.setPos(300.5, 210, .5);
        require(item.dislocate(stack, player, player, net.minecraft.world.InteractionHand.MAIN_HAND, self, true) == null && player.getX() == 300.5 && stack.getDamageValue() == 2,
                "Self travel that would leave less than two hearts must be refused without cost");
        player.setHealth(20); player.setPos(.5, 210, .5); pig.setPos(12, 210, 12);
        player.getAbilities().instabuild = true;
        require(item.teleport(stack, player, pig, net.minecraft.world.InteractionHand.MAIN_HAND, true) == pig && player.getHealth() == 20 && stack.getDamageValue() == 2,
                "Creative dislocator use must not consume health or charges");
        player.getAbilities().instabuild = false;
        var missing = ResourceKey.create(Registries.DIMENSION, DraconicNext.id("absent"));
        stack.set(content.dislocatorDestination.get(), new net.solarspire.draconicnext.common.item.DislocatorDestination(missing, .5, 210, .5, 0, 0));
        require(item.teleport(stack, player, pig, net.minecraft.world.InteractionHand.MAIN_HAND, true) == null && player.getHealth() == 20 && stack.getDamageValue() == 2,
                "Unavailable dimension must not consume dislocator health or charges");
        stack.set(content.dislocatorDestination.get(), destination);
        var nether = level.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        nether.getChunk(0, 0);
        var pigId = pig.getUUID();
        stack.set(content.dislocatorDestination.get(), new net.solarspire.draconicnext.common.item.DislocatorDestination(nether.dimension(), .5, 100, .5, 0, 0));
        var transported = item.teleport(stack, player, pig, net.minecraft.world.InteractionHand.MAIN_HAND, true);
        require(transported != null, "Dislocator native cross-dimension transition must succeed");
        require(transported.level() == nether && transported.getUUID().equals(pigId) && pig.isRemoved(), "Transported mob must preserve identity in target dimension");
        transported.discard(); stack.set(content.dislocatorDestination.get(), destination);
        BlockPos pedestalPos = new BlockPos(0, 210, 4);
        level.setBlock(pedestalPos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(pedestalPos, content.blocks.get("dislocator_pedestal").get().defaultBlockState(), 3);
        var pedestal = (DislocatorPedestalBlockEntity) level.getBlockEntity(pedestalPos);
        require(pedestal.canPlaceItem(0, stack) && !pedestal.canPlaceItem(0, new ItemStack(Items.DIAMOND)), "Pedestal must accept dislocators only");
        pedestal.setItem(0, stack.copy());
        var saved = pedestal.saveWithFullMetadata(level.registryAccess());
        var restored = (DislocatorPedestalBlockEntity) BlockEntity.loadStatic(pedestalPos, pedestal.getBlockState(), saved, level.registryAccess());
        require(destination.equals(restored.getItem(0).get(content.dislocatorDestination.get())), "Pedestal inventory must retain bound dislocator across reload");
        level.setBlock(pedestalPos, Blocks.AIR.defaultBlockState(), 3);
        // Separate test items from the pedestal's normal inventory drops.
        player.setPos(64, 210, 0);
        var testChunk = new net.minecraft.world.level.ChunkPos(4, 0);
        var loaded = level.getChunkSource().addTicketAndLoadWithRadius(net.minecraft.server.level.TicketType.FORCED, testChunk, 2);
        level.getServer().managedBlock(loaded::isDone); loaded.join();
        level.waitForEntities(testChunk, 2);
        try {
        // A repeated packaged-server run reuses this dedicated fixture world.
        for (var stale : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(35))) stale.discard();
        var basic = (net.solarspire.draconicnext.common.item.MagnetItem) content.items.get("magnet_basic").get();
        var advanced = (net.solarspire.draconicnext.common.item.MagnetItem) content.items.get("magnet_advanced").get();
        var close = new net.minecraft.world.entity.item.ItemEntity(level, 69, 210, 0, new ItemStack(Items.DIAMOND));
        var distant = new net.minecraft.world.entity.item.ItemEntity(level, 76, 210, 0, new ItemStack(Items.GOLD_INGOT));
        var protectedStack = new ItemStack(Items.IRON_INGOT);
        var custom = new net.minecraft.nbt.CompoundTag(); custom.putBoolean("PreventRemoteMovement", true);
        protectedStack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(custom));
        var protectedItem = new net.minecraft.world.entity.item.ItemEntity(level, 68, 210, 0, protectedStack);
        for (var dropped : new net.minecraft.world.entity.item.ItemEntity[]{close, distant, protectedItem}) { dropped.setNoGravity(true); level.addFreshEntity(dropped); }
        ItemStack basicMagnet = new ItemStack(basic), advancedMagnet = new ItemStack(advanced);
        require(basic.pulse(basicMagnet, level, player) == 0 && close.getX() == 69, "An uncharged magnet must not pull");
        require(basic.energy(basicMagnet).insert(1_000_000, false) == 80_000 && advanced.energy(advancedMagnet).insert(1_000_000, false) == 400_000,
                "Magnets must charge to their tier capacity");
        player.setShiftKeyDown(true);
        require(basic.pulse(basicMagnet, level, player) == 0 && close.getX() == 69, "Sneaking must pause magnet collection"); player.setShiftKeyDown(false);
        var inhibitor = new BlockPos(69, 210, 1);
        level.setBlock(inhibitor, content.blocks.get("item_dislocation_inhibitor").get().defaultBlockState(), 3);
        require(basic.pulse(basicMagnet, level, player) == 0 && close.getX() == 69, "Nearby inhibitor must prevent item relocation");
        level.setBlock(inhibitor, Blocks.AIR.defaultBlockState(), 3);
        int attracted = basic.pulse(basicMagnet, level, player);
        require(attracted == 1 && close.getX() > 64 && close.getX() < 69 && distant.getX() == 76 && protectedItem.getX() == 68,
                "Basic magnet must glide items in range and respect the remote-movement opt-out: moved=" + attracted + " positions=" + close.getX() + "," + distant.getX() + "," + protectedItem.getX());
        for (int pulse = 0; pulse < 6 && close.getX() != 64; pulse++) basic.pulse(basicMagnet, level, player);
        require(close.getX() == 64 && distant.getX() == 76, "Gliding items must reach the holder within a few pulses");
        long basicLeft = basic.energy(basicMagnet).amount();
        require(basicLeft < 80_000 && basicLeft >= 80_000 - 6 * 6, "Each pulled item costs energy per pulse: " + basicLeft);
        close.discard();
        var allowDiamonds = net.solarspire.draconicnext.common.transport.MagnetFilter.EMPTY.toggle(Items.DIAMOND, 9).flipped();
        advancedMagnet.set(net.solarspire.draconicnext.common.transport.TransportContent.get().magnetFilter.get(), allowDiamonds);
        require(advanced.pulse(advancedMagnet, level, player) == 0 && distant.getX() == 76, "An allow-list filter must skip unlisted items");
        advancedMagnet.remove(net.solarspire.draconicnext.common.transport.TransportContent.get().magnetFilter.get());
        for (int pulse = 0; pulse < 8 && distant.getX() != 64; pulse++) advanced.pulse(advancedMagnet, level, player);
        require(distant.getX() == 64 && protectedItem.getX() == 68, "Advanced magnet must reach further while retaining opt-outs"); distant.discard(); protectedItem.discard();
        var magnet = new ItemStack(basic);
        require(!basic.isFoil(magnet), "Magnet must start disabled"); magnet.set(content.magnetEnabled.get(), true);
        var encodedMagnet = ItemStack.CODEC.encodeStart(ops, magnet).getOrThrow();
        require(basic.isFoil(ItemStack.CODEC.parse(ops, encodedMagnet).getOrThrow()), "Magnet enabled state must persist with its item component");
        for (String name : new String[]{"dislocator", "dragon_heart", "wyvern_capacitor", "draconic_capacitor", "creative_capacitor"}) {
            var persistent = new net.minecraft.world.entity.item.ItemEntity(level, 64, 210, 0, new ItemStack(content.items.get(name).get()));
            persistent.setNoGravity(true); persistent.tick();
            require(persistent.getAge() < 0, "Persistent dropped " + name + " must use native unlimited lifetime");
            require(!persistent.hurtServer(level, level.damageSources().lava(), 1000) && persistent.isAlive(), "Persistent dropped " + name + " must resist lava");
            require(!persistent.hurtServer(level, level.damageSources().generic(), 1000) && persistent.isAlive(), "Persistent dropped " + name + " must resist ordinary damage");
            require(persistent.hurtServer(level, level.damageSources().fellOutOfWorld(), 1000) && !persistent.isAlive(), "Persistent dropped " + name + " must still be removed in the void");
        }
        var ordinary = new net.minecraft.world.entity.item.ItemEntity(level, 64, 210, 0, new ItemStack(Items.DIAMOND)); ordinary.tick();
        require(ordinary.getAge() == 1 && ordinary.hurtServer(level, level.damageSources().lava(), 1000), "Persistent item hooks must leave untagged vanilla items unchanged");
        } finally { level.getChunkSource().removeTicketWithRadius(net.minecraft.server.level.TicketType.FORCED, testChunk, 2); }
    }
    private void checkParticleGenerator(ServerLevel level) {
        BlockPos pos = new BlockPos(0, 190, 0);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(pos, DraconicNext.content().blocks.get("particle_generator").get().defaultBlockState(), 3);
        var machine = (ParticleGeneratorBlockEntity) level.getBlockEntity(pos);
        var defaults = net.solarspire.draconicnext.api.machine.ParticleSettings.DEFAULT;
        var configured = new net.solarspire.draconicnext.api.machine.ParticleSettings(defaults.ranges(), 7, 4, true);
        machine.configure(configured);
        var ops = RegistryOps.create(JsonOps.INSTANCE, level.registryAccess());
        var encoded = net.solarspire.draconicnext.common.particle.ParticleSettingsCodec.CODEC.encodeStart(ops, configured).getOrThrow();
        require(net.solarspire.draconicnext.common.particle.ParticleSettingsCodec.CODEC.parse(ops, encoded).getOrThrow().equals(configured), "Particle settings JSON must round-trip");
        var invalid = encoded.deepCopy().getAsJsonObject(); invalid.addProperty("delay", 0);
        require(net.solarspire.draconicnext.common.particle.ParticleSettingsCodec.CODEC.parse(ops, invalid).error().isPresent(), "Particle JSON must reject invalid delay");
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        try {
            var payload = new net.solarspire.draconicnext.common.particle.ParticleSettingsPayload(pos, configured);
            net.solarspire.draconicnext.common.particle.ParticleSettingsPayload.STREAM_CODEC.encode(buffer, payload);
            require(net.solarspire.draconicnext.common.particle.ParticleSettingsPayload.STREAM_CODEC.decode(buffer).equals(payload), "Particle settings packet must round-trip");
            var options = new net.solarspire.draconicnext.common.particle.CustomParticleOptions(0xff123456, 2.5f, 20, -.1f, 15, 4, true);
            net.solarspire.draconicnext.common.particle.CustomParticleOptions.STREAM_CODEC.encode(buffer, options);
            require(net.solarspire.draconicnext.common.particle.CustomParticleOptions.STREAM_CODEC.decode(buffer).equals(options), "Custom particle packet must preserve render parameters");
        } finally { buffer.release(); }
        var tag = machine.saveWithFullMetadata(level.registryAccess()); machine.setRemoved();
        machine = (ParticleGeneratorBlockEntity) BlockEntity.loadStatic(pos, level.getBlockState(pos), tag, level.registryAccess()); level.setBlockEntity(machine);
        require(machine.settings().equals(configured), "Particle generator must retain configuration across NBT reload");
        var drops = net.minecraft.world.level.block.Block.getDrops(machine.getBlockState(), level, pos, machine);
        require(drops.size() == 1 && configured.equals(drops.getFirst().get(DraconicNext.content().particleSettings.get())), "Particle generator loot must preserve configuration");
        machine.applyComponentsFromItemStack(drops.getFirst());
        require(machine.settings().equals(configured), "Placed particle-generator item must restore settings");
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DEParticleCheck"), net.minecraft.server.level.ClientInformation.createDefault());
        player.setPos(.5, 190, 2.5);
        var payload = new net.solarspire.draconicnext.common.particle.ParticleSettingsPayload(pos, defaults);
        payload.handle(player);
        require(machine.settings().equals(configured), "Particle packet without its menu must be rejected");
        var menu = net.solarspire.draconicnext.common.menu.ParticleMenu.forMachine(1, machine); player.containerMenu = menu;
        require(menu.settings().equals(configured) && menu.position().equals(pos), "Particle menu must expose synchronized settings and position");
        new net.solarspire.draconicnext.common.particle.ParticleSettingsPayload(pos.east(), defaults).handle(player);
        require(machine.settings().equals(configured), "Particle packet cannot edit a different machine");
        payload.handle(player);
        require(machine.settings().equals(defaults), "Valid particle settings packet must update current machine");
        player.setPos(100, 190, 100);
        new net.solarspire.draconicnext.common.particle.ParticleSettingsPayload(pos, configured).handle(player);
        require(machine.settings().equals(defaults), "Distant particle packet must be rejected");
        player.setPos(.5, 190, 2.5); player.getAbilities().mayBuild = false;
        new net.solarspire.draconicnext.common.particle.ParticleSettingsPayload(pos, configured).handle(player);
        require(machine.settings().equals(defaults), "Player without building permission must not configure particles");
    }
}

