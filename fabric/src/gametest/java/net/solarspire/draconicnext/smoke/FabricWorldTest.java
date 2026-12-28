package net.solarspire.draconicnext.smoke;

import net.solarspire.draconicnext.fabric.DraconicNextFabric;
import net.solarspire.draconicnext.verification.PortWorldChecks;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import java.nio.file.Files;
import java.nio.file.Path;

/** Launches an isolated integrated world; never accepts a dedicated-server EULA. */
public final class FabricWorldTest extends PortWorldChecks implements FabricClientGameTest {
    @Override protected void checkNativeReactorPort(ServerLevel level, BlockPos stabilizer, java.util.function.DoubleSupplier chaos) {
        var storage = net.fabricmc.fabric.api.transfer.v1.item.ItemStorage.SIDED.find(level, stabilizer, Direction.UP);
        require(storage != null, "Reactor stabilizers must expose item storage");
        var large = net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(net.solarspire.draconicnext.common.DraconicNext.content().items.get("chaos_fragment_large").get());
        try (var transaction = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            require(storage.extract(large, 1, transaction) == 1, "A native pull takes one fragment inside the transaction");
        }
        require(Math.abs(chaos.getAsDouble() - 1296) < 1e-9, "An aborted native pull gives the chaos back: " + chaos.getAsDouble());
        try (var transaction = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            require(storage.extract(large, 1, transaction) == 1, "A committed native pull takes one fragment");
            transaction.commit();
        }
        require(chaos.getAsDouble() < 1e-9, "A committed native pull keeps the chaos out");
    }
    @Override protected void checkNativeGateTransactions(ServerLevel level, BlockPos energyPos, BlockPos fluidPos) {
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("team_reborn_energy")) FabricNativeWorldProbe.checkNestedGate(level, energyPos, this::require);
        else {
            var gate = (net.solarspire.draconicnext.common.block.FlowGateBlockEntity) level.getBlockEntity(energyPos);
            var target = (net.solarspire.draconicnext.common.block.EnergyInfuserBlockEntity) level.getBlockEntity(energyPos.east());
            var before = gate.controller().snapshotBudget();
            var handler = DraconicNextFabric.ENERGY.find(level, energyPos, Direction.WEST);
            var root = handler.rollbackPoint(); handler.insert(100, false);
            var child = handler.rollbackPoint(); handler.insert(50, false); child.run();
            require(target.energy().amount() == 100 && gate.controller().snapshotBudget().spent() == before.spent() + 100, "Inner DE rollback point must retain outer energy and budget");
            handler.insert(50, false); root.run();
            require(target.energy().amount() == 0 && gate.controller().snapshotBudget().equals(before), "Outer DE rollback point must revert inner changes");
            handler.insert(25, false);
            require(target.energy().amount() == 25 && gate.controller().snapshotBudget().spent() == before.spent() + 25, "Committed DE forwarding must retain target energy and budget");
        }
        var gate = (net.solarspire.draconicnext.common.block.FlowGateBlockEntity) level.getBlockEntity(fluidPos);
        gate.configure(2000, 2000);
        var before = gate.controller().snapshotBudget();
        var handler = net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.SIDED.find(level, fluidPos, Direction.WEST);
        var water = net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.WATER);
        long bucket = net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants.BUCKET;
        try (var root = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            try (var child = root.openNested()) { handler.insert(water, bucket, child); }
            require(level.getBlockState(fluidPos.east()).is(net.minecraft.world.level.block.Blocks.CAULDRON) && gate.controller().snapshotBudget().equals(before), "Nested fluid abort must restore cauldron and budget");
            try (var child = root.openNested()) { net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.SIDED.find(level, fluidPos, Direction.WEST).insert(water, bucket, child); child.commit(); }
        }
        require(level.getBlockState(fluidPos.east()).is(net.minecraft.world.level.block.Blocks.CAULDRON) && gate.controller().snapshotBudget().equals(before), "Outer fluid abort must revert committed child");
        try (var root = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) { handler.insert(water, bucket, root); root.commit(); }
        require(level.getBlockState(fluidPos.east()).is(net.minecraft.world.level.block.Blocks.WATER_CAULDRON) && gate.controller().snapshotBudget().spent() == before.spent() + bucket, "Committed fluid transaction must retain cauldron and native fluid-unit budget");
    }
    @Override protected EnergyProbe fluid(ServerLevel level, BlockPos pos, Direction side) {
        var handler = net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.SIDED.find(level, pos, side);
        if (handler == null) return null;
        return (amount, commit) -> {
            try (var transaction = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
                long accepted = handler.insert(net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.WATER), amount * 81, transaction);
                if (commit) transaction.commit(); return accepted / 81;
            }
        };
    }
    @Override protected EnergyProbe energy(ServerLevel level, BlockPos pos, Direction side) {
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("team_reborn_energy")) return FabricNativeWorldProbe.block(level, pos, side);
        var handler = DraconicNextFabric.ENERGY.find(level, pos, side);
        return handler == null ? null : (amount, commit) -> handler.insert(amount, !commit);
    }
    @Override protected EnergyProbe itemEnergy(net.minecraft.world.Container inventory, int slot, boolean extract) {
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("team_reborn_energy")) return FabricNativeWorldProbe.item(inventory, slot, extract);
        return (amount, commit) -> {
            var stack = inventory.getItem(slot);
            if (!(stack.getItem() instanceof net.solarspire.draconicnext.common.item.CapacitorItem capacitor)) return 0;
            return extract ? capacitor.energy(stack).extract(amount, !commit) : capacitor.energy(stack).insert(amount, !commit);
        };
    }
    @Override public void runTest(ClientGameTestContext context) {
        try (var singleplayer = context.worldBuilder().create()) {
            int checks = singleplayer.getServer().computeOnServer(server -> run(server.overworld()));
            String result = "Minecraft 26.4.1 Fabric world checks passed: " + checks;
            System.out.println(result);
            try { Files.writeString(Path.of("port-checks.txt"), result + System.lineSeparator()); }
            catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
            singleplayer.getServer().runCommand("gamemode creative @a");
            singleplayer.getServer().runCommand("tp @a 0.5 130 2.5");
            long[] infuser = new long[2];
            singleplayer.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                player.setNoGravity(true);
                var machine = (net.solarspire.draconicnext.common.block.EnergyInfuserBlockEntity)
                        server.overworld().getBlockEntity(new BlockPos(0, 130, 0));
                var item = (net.solarspire.draconicnext.common.item.CapacitorItem)
                        net.solarspire.draconicnext.common.DraconicNext.content().items.get("wyvern_capacitor").get();
                var stack = new net.minecraft.world.item.ItemStack(item);
                var energy = item.energy(stack);
                energy.restore(new net.solarspire.draconicnext.api.energy.EnergyState(energy.limits().capacity(), energy.limits()));
                machine.setItem(0, stack);
                infuser[0] = machine.energy().amount(); infuser[1] = machine.energy().limits().capacity();
                net.solarspire.draconicnext.common.menu.MachineMenu.open(player, machine,
                        net.solarspire.draconicnext.common.menu.MachineMenu.Kind.INFUSER);
            });
            context.waitFor(client -> client.gui.screen() instanceof net.solarspire.draconicnext.common.client.MachineScreen screen
                    && screen.getMenu().energy() == infuser[0] && screen.getMenu().capacity() == infuser[1]);
            context.waitTicks(3);
            context.takeScreenshot("draconic-evolution-infuser");
            context.runOnClient(client -> client.player.closeContainer());
            context.waitTicks(5);
            singleplayer.getServer().runCommand("tp @a 384.5 160 2.5");
            singleplayer.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                var core = (net.solarspire.draconicnext.common.block.EnergyCoreBlockEntity)
                        server.overworld().getBlockEntity(new BlockPos(384, 160, 0));
                net.solarspire.draconicnext.common.menu.MachineMenu.open(player, core,
                        net.solarspire.draconicnext.common.menu.MachineMenu.Kind.ENERGY_CORE);
            });
            context.waitFor(client -> client.gui.screen() instanceof net.solarspire.draconicnext.common.client.MachineScreen screen
                    && screen.getMenu().kind() == net.solarspire.draconicnext.common.menu.MachineMenu.Kind.ENERGY_CORE
                    && screen.getMenu().capacity() == Long.MAX_VALUE && screen.getMenu().energy() > Integer.MAX_VALUE && screen.getMenu().progress() == 8);
            context.waitTicks(3);
            context.takeScreenshot("draconic-evolution-energy-core");
            context.runOnClient(client -> client.player.closeContainer());
            context.waitTicks(5);
            singleplayer.getServer().runCommand("tp @a 0.5 190 2.5");
            singleplayer.getServer().runOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                var machine = (net.solarspire.draconicnext.common.block.ParticleGeneratorBlockEntity) server.overworld().getBlockEntity(new BlockPos(0, 190, 0));
                net.solarspire.draconicnext.common.menu.ParticleMenu.open(player, machine);
            });
            context.waitFor(client -> client.gui.screen() instanceof net.solarspire.draconicnext.common.client.ParticleScreen screen
                    && screen.getMenu().ready() && screen.getMenu().settings().delay() == 40);
            context.waitTicks(3);
            context.takeScreenshot("draconic-evolution-particle-settings");
            context.runOnClient(client -> {
                var screen = (net.solarspire.draconicnext.common.client.ParticleScreen) client.gui.screen();
                // The legacy-style screen uses sliders; send the same packet its Apply button sends.
                net.solarspire.draconicnext.common.DraconicNext.platform().sendToServer(new net.solarspire.draconicnext.common.particle.ParticleSettingsPayload(screen.getMenu().position(), new net.solarspire.draconicnext.api.machine.ParticleSettings(screen.getMenu().settings().ranges(), 7, 4, screen.getMenu().settings().collision())));
            });
            context.waitFor(client -> client.gui.screen() instanceof net.solarspire.draconicnext.common.client.ParticleScreen screen
                    && screen.getMenu().settings().delay() == 7 && screen.getMenu().settings().type() == 4);
            boolean applied = singleplayer.getServer().computeOnServer(server ->
                    ((net.solarspire.draconicnext.common.block.ParticleGeneratorBlockEntity) server.overworld().getBlockEntity(new BlockPos(0, 190, 0))).settings().delay() == 7);
            if (!applied) throw new AssertionError("Client particle Apply button did not update server settings");
            context.runOnClient(client -> {
                var options = new net.solarspire.draconicnext.common.particle.CustomParticleOptions(0xffff8000, 2f, 20, 0, 5, 4, false);
                var particle = client.particleEngine.createParticle(options, 0, 190, 0, 0, .1, 0);
                if (!(particle instanceof net.solarspire.draconicnext.common.client.CustomParticle) || !particle.isAlive()) throw new AssertionError("Custom particle provider must create a native particle");
                for (int i = 0; i < 27; i++) particle.tick();
                if (particle.isAlive()) throw new AssertionError("Custom particle must expire after its lifetime and fade");
                client.player.closeContainer();
            });
            context.waitTicks(5);
            singleplayer.getServer().runOnServer(server -> preparePlayerDislocator(server.getPlayerList().getPlayers().getFirst()));
            context.waitFor(client -> client.player.getMainHandItem().is(net.solarspire.draconicnext.common.DraconicNext.content().items.get("dislocator").get())
                    && !client.player.getAbilities().instabuild);
            context.runOnClient(client -> client.gameMode.useItem(client.player, net.minecraft.world.InteractionHand.MAIN_HAND));
            context.waitFor(client -> Math.abs(client.player.getY() - 220) < .01 && client.player.getHealth() == DISLOCATOR_HEALTH && client.player.getMainHandItem().getDamageValue() == 1);
            if (!singleplayer.getServer().computeOnServer(server -> playerDislocatorPassed(server.getPlayerList().getPlayers().getFirst())))
                throw new AssertionError("Dislocator client use packet did not apply authoritative teleport and costs");
            singleplayer.getServer().runOnServer(server -> preparePlayerPedestal(server.getPlayerList().getPlayers().getFirst()));
            context.waitFor(net.solarspire.draconicnext.verification.UtilityClientChecks::pedestalReady);
            context.runOnClient(net.solarspire.draconicnext.verification.UtilityClientChecks::inspectPedestal);
            context.waitTicks(10); context.takeScreenshot("draconic-evolution-pedestal");
            context.runOnClient(net.solarspire.draconicnext.verification.UtilityClientChecks::usePedestal);
            context.waitFor(net.solarspire.draconicnext.verification.UtilityClientChecks::pedestalTravelled);
            if (!singleplayer.getServer().computeOnServer(server -> playerPedestalPassed(server.getPlayerList().getPlayers().getFirst())))
                throw new AssertionError("Pedestal use packet must teleport for one charge and no health");
            singleplayer.getServer().runOnServer(server -> preparePlayerDisenchanter(server.getPlayerList().getPlayers().getFirst()));
            context.waitFor(net.solarspire.draconicnext.verification.UtilityClientChecks::disenchanterReady);
            context.waitTicks(5); context.takeScreenshot("draconic-evolution-disenchanter");
            context.runOnClient(net.solarspire.draconicnext.verification.UtilityClientChecks::extractEnchantment);
            context.waitFor(net.solarspire.draconicnext.verification.UtilityClientChecks::disenchanterExtracted);
            if (!singleplayer.getServer().computeOnServer(server -> playerDisenchanterPassed(server.getPlayerList().getPlayers().getFirst())))
                throw new AssertionError("Native disenchanter button must update authoritative enchantments, books and XP");
            context.runOnClient(client -> client.player.closeContainer()); context.waitTicks(5);
            long[] grinder = singleplayer.getServer().computeOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                preparePlayerGrinder(player);
                return net.solarspire.draconicnext.verification.PortWorldChecks.playerGrinderCharge(player);
            });
            context.waitFor(client -> client.gui.screen() instanceof net.solarspire.draconicnext.common.client.MachineScreen screen
                    && screen.getMenu().kind() == net.solarspire.draconicnext.common.menu.MachineMenu.Kind.GRINDER
                    && screen.getMenu().capacity() == grinder[1] && screen.getMenu().energy() == grinder[0] && screen.getMenu().active());
            context.waitTicks(5); context.takeScreenshot("draconic-evolution-grinder");
            for (boolean fluid : new boolean[]{false, true}) {
                context.runOnClient(client -> client.player.closeContainer()); context.waitTicks(5);
                singleplayer.getServer().runOnServer(server -> preparePlayerFlowGate(server.getPlayerList().getPlayers().getFirst(), fluid));
                context.waitFor(client -> net.solarspire.draconicnext.verification.UtilityClientChecks.flowReady(client, fluid, false));
                context.waitTicks(5); context.takeScreenshot(fluid ? "draconic-evolution-fluid-gate" : "draconic-evolution-flux-gate");
                context.runOnClient(net.solarspire.draconicnext.verification.UtilityClientChecks::applyFlow);
                context.waitFor(client -> net.solarspire.draconicnext.verification.UtilityClientChecks.flowReady(client, fluid, true));
                if (!singleplayer.getServer().computeOnServer(server -> playerFlowGatePassed(server.getPlayerList().getPlayers().getFirst(), fluid)))
                    throw new AssertionError("Flow gate Apply packet must update authoritative signed-long rates");
            }
            System.out.println("Minecraft 26.4.1 Fabric client checks passed: 7 screens; settings packet; particle lifetime; dislocator use packet; pedestal renderer and use packet; disenchanter button; grinder energy synchronization; flux/fluid gate Apply packets");
        }
    }
}
