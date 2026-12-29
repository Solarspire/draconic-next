package net.solarspire.draconicnext.smoke;

import net.solarspire.draconicnext.verification.PortWorldChecks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import java.nio.file.Files;
import java.nio.file.Path;

/** Development source set only; never included in published mod jars. */
@Mod("de_port_smoke")
public final class PortServerChecks extends PortWorldChecks {
    public PortServerChecks() {
        if (Boolean.getBoolean("draconicnext.smoke")) NeoForge.EVENT_BUS.addListener(this::runServer);
        if (Boolean.getBoolean("draconicnext.mods")) NeoForge.EVENT_BUS.addListener((ServerStartedEvent event) ->
                ModIntegrationChecks.runServer(event, "Mod integration checks passed: Curios and ComputerCraft"));
        if (Boolean.getBoolean("draconicnext.ntm")) NeoForge.EVENT_BUS.addListener(NtmNextChecks::runServer);
    }
    @Override protected EnergyProbe energy(ServerLevel level, BlockPos pos, Direction side) {
        var handler = level.getCapability(Capabilities.Energy.BLOCK, pos, side);
        if (handler == null) return null;
        return (amount, commit) -> {
            try (Transaction transaction = Transaction.openRoot()) {
                long accepted = handler.insert((int) Math.min(Integer.MAX_VALUE, amount), transaction);
                if (commit) transaction.commit();
                return accepted;
            }
        };
    }
    @Override protected EnergyProbe fluid(ServerLevel level, BlockPos pos, Direction side) {
        var handler = level.getCapability(Capabilities.Fluid.BLOCK, pos, side);
        if (handler == null) return null;
        return (amount, commit) -> {
            try (Transaction transaction = Transaction.openRoot()) {
                long accepted = handler.insert(net.neoforged.neoforge.transfer.fluid.FluidResource.of(net.minecraft.world.level.material.Fluids.WATER),
                        (int) Math.min(Integer.MAX_VALUE, amount), transaction);
                if (commit) transaction.commit(); return accepted;
            }
        };
    }
    @Override protected void checkNativeReactorPort(ServerLevel level, BlockPos stabilizer, java.util.function.DoubleSupplier chaos) {
        var handler = level.getCapability(Capabilities.Item.BLOCK, stabilizer, Direction.UP);
        require(handler != null, "Reactor stabilizers must expose an item handler");
        var large = net.neoforged.neoforge.transfer.item.ItemResource.of(net.solarspire.draconicnext.common.DraconicNext.content().items.get("chaos_fragment_large").get());
        try (var root = Transaction.openRoot()) {
            int taken = 0;
            for (int slot = 0; slot < handler.size(); slot++) taken += handler.extract(slot, large, 1, root);
            require(taken == 1, "A native pull takes one fragment inside the transaction");
        }
        require(Math.abs(chaos.getAsDouble() - 1296) < 1e-9, "An aborted native pull gives the chaos back: " + chaos.getAsDouble());
        try (var root = Transaction.openRoot()) {
            int taken = 0;
            for (int slot = 0; slot < handler.size(); slot++) taken += handler.extract(slot, large, 1, root);
            root.commit();
            require(taken == 1, "A committed native pull takes one fragment");
        }
        require(chaos.getAsDouble() < 1e-9, "A committed native pull keeps the chaos out");
    }
    @Override protected void checkNativeInjectorPort(ServerLevel level, BlockPos pos) {
        var handler = level.getCapability(Capabilities.Item.BLOCK, pos, Direction.UP);
        require(handler != null, "Fusion injectors must expose an item handler");
        var injector = (net.solarspire.draconicnext.common.block.FusionInjectorBlockEntity) level.getBlockEntity(pos);
        var iron = net.neoforged.neoforge.transfer.item.ItemResource.of(net.minecraft.world.item.Items.IRON_INGOT);
        try (var root = Transaction.openRoot()) {
            require(handler.insert(0, iron, 1, root) == 0, "A full single item injector accepts nothing");
            require(handler.extract(0, iron, 1, root) == 1, "One item can be pulled");
        }
        require(injector.getItem(0).getCount() == 64, "An aborted pull keeps the whole stack: " + injector.getItem(0).getCount());
        try (var root = Transaction.openRoot()) {
            require(handler.extract(0, iron, 1, root) == 1, "One item can be pulled");
            root.commit();
        }
        require(injector.getItem(0).getCount() == 63, "A committed pull takes exactly one: " + injector.getItem(0).getCount());
    }
    @Override protected void checkNativeGateTransactions(ServerLevel level, BlockPos energyPos, BlockPos fluidPos) {
        var gate = (net.solarspire.draconicnext.common.block.FlowGateBlockEntity) level.getBlockEntity(energyPos);
        var target = (net.solarspire.draconicnext.common.block.EnergyInfuserBlockEntity) level.getBlockEntity(energyPos.east());
        var before = gate.controller().snapshotBudget();
        var handler = level.getCapability(Capabilities.Energy.BLOCK, energyPos, Direction.WEST);
        try (var root = Transaction.openRoot()) {
            handler.insert(100, root);
            try (var child = Transaction.open(root)) { level.getCapability(Capabilities.Energy.BLOCK, energyPos, Direction.WEST).insert(50, child); }
            require(target.energy().amount() == 100 && gate.controller().snapshotBudget().spent() == before.spent() + 100, "Nested flux abort must retain outer energy and budget");
            try (var child = Transaction.open(root)) { level.getCapability(Capabilities.Energy.BLOCK, energyPos, Direction.WEST).insert(50, child); child.commit(); }
        }
        require(target.energy().amount() == 0 && gate.controller().snapshotBudget().equals(before), "Outer flux abort must revert committed child through separate capability lookups");
        try (var root = Transaction.openRoot()) { handler.insert(25, root); root.commit(); }
        require(target.energy().amount() == 25 && gate.controller().snapshotBudget().spent() == before.spent() + 25, "Committed flux transaction must retain target energy and budget");
        var fluidGate = (net.solarspire.draconicnext.common.block.FlowGateBlockEntity) level.getBlockEntity(fluidPos);
        fluidGate.configure(2000, 2000);
        var fluidBefore = fluidGate.controller().snapshotBudget();
        var fluid = level.getCapability(Capabilities.Fluid.BLOCK, fluidPos, Direction.WEST);
        var water = net.neoforged.neoforge.transfer.fluid.FluidResource.of(net.minecraft.world.level.material.Fluids.WATER);
        try (var root = Transaction.openRoot()) {
            try (var child = Transaction.open(root)) { fluid.insert(water, 1000, child); }
            require(level.getBlockState(fluidPos.east()).is(net.minecraft.world.level.block.Blocks.CAULDRON) && fluidGate.controller().snapshotBudget().equals(fluidBefore), "Nested fluid abort must restore cauldron and budget");
            try (var child = Transaction.open(root)) { level.getCapability(Capabilities.Fluid.BLOCK, fluidPos, Direction.WEST).insert(water, 1000, child); child.commit(); }
        }
        require(level.getBlockState(fluidPos.east()).is(net.minecraft.world.level.block.Blocks.CAULDRON) && fluidGate.controller().snapshotBudget().equals(fluidBefore), "Outer fluid abort must revert committed child");
        try (var root = Transaction.openRoot()) { fluid.insert(water, 1000, root); root.commit(); }
        require(level.getBlockState(fluidPos.east()).is(net.minecraft.world.level.block.Blocks.WATER_CAULDRON) && fluidGate.controller().snapshotBudget().spent() == fluidBefore.spent() + 1000, "Committed fluid transaction must retain cauldron and millibucket budget");
    }
    private void runServer(ServerStartedEvent event) {
        Path report = Path.of("port-checks.txt");
        try {
            if (Boolean.getBoolean("draconicnext.packaged")) {
                for (var type : java.util.List.of(net.solarspire.draconicnext.common.DraconicNext.class,
                        net.solarspire.draconicnext.common.DraconicNext.core().getClass(),
                        net.solarspire.draconicnext.api.CoreFactory.class,
                        net.solarspire.draconicnext.neoforge.DraconicNextNeoForge.class)) {
                    if (!type.getProtectionDomain().getCodeSource().getLocation().getPath().endsWith(".jar")) {
                        throw new AssertionError("Packaged check loaded loose classes: " + type.getName());
                    }
                }
            }
            int checks = run(event.getServer().overworld());
            checkDeniedLandFill(event.getServer().overworld());
            String result = "Minecraft 26.4.1 server checks passed: " + checks;
            Files.writeString(report, result + System.lineSeparator());
            System.out.println(result);
        } catch (Throwable failure) {
            failure.printStackTrace();
            try { Files.writeString(report, "FAILED: " + failure + System.lineSeparator()); } catch (Exception ignored) {}
        } finally {
            event.getServer().halt(false);
        }
    }
    /** A claim mod cancelling the hoe's placement, which NeoForge undoes block by block. */
    private void checkDeniedLandFill(ServerLevel level) {
        java.util.function.Consumer<net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent> deny = event -> event.setCanceled(true);
        NeoForge.EVENT_BUS.addListener(deny);
        try {
            net.solarspire.draconicnext.verification.GearAuditChecks.landFill(level, this::require, true);
        } finally {
            NeoForge.EVENT_BUS.unregister(deny);
        }
    }
    @Override protected EnergyProbe itemEnergy(net.minecraft.world.Container inventory, int slot, boolean extract) {
        var access = net.neoforged.neoforge.transfer.access.ItemAccess.forHandlerIndex(
                net.neoforged.neoforge.transfer.item.VanillaContainerWrapper.of(inventory), slot);
        var handler = access.getCapability(Capabilities.Energy.ITEM);
        if (handler == null) return null;
        return (amount, commit) -> {
            try (Transaction transaction = Transaction.openRoot()) {
                int requested = (int) Math.min(Integer.MAX_VALUE, amount);
                long moved = extract ? handler.extract(requested, transaction) : handler.insert(requested, transaction);
                if (commit) transaction.commit();
                return moved;
            }
        };
    }
}
