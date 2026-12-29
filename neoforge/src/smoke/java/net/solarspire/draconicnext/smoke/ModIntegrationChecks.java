package net.solarspire.draconicnext.smoke;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.FlowGateBlockEntity;
import net.solarspire.draconicnext.common.item.CapacitorItem;
import net.solarspire.draconicnext.common.item.EnergyItem;
import net.solarspire.draconicnext.common.reactor.ReactorComponentBlock;
import net.solarspire.draconicnext.common.reactor.ReactorComponentBlockEntity;
import net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Capacitors in a real Curios slot, and a real CC: Tweaked computer running a program against the peripherals. */
final class ModIntegrationChecks {
    /** Well above the machines of the wireless checks. */
    private static final BlockPos CORE = new BlockPos(8, 150, 8), COMPUTER = CORE.east(6);
    private static final int COMPUTER_ID = 7701, TIMEOUT = 1200;
    private static final String PROGRAM = """
            local ok, problem = pcall(function()
              local gate = peripheral.find("flux_gate")
              gate.setSignalLowFlow(1000)
              gate.setSignalHighFlow(4000)
              gate.setFlowOverride(5000000000)
              gate.setOverrideEnabled(true)
              assert(gate.getOverrideEnabled() and gate.getFlow() == 5000000000, "override " .. tostring(gate.getFlow()))
              assert(gate.getSignalLowFlow() == 1000 and gate.getSignalHighFlow() == 4000, "rates")
              local pylon = peripheral.find("draconic_rf_storage")
              assert(pylon.getEnergyStored() == 0 and pylon.getMaxEnergyStored() == 0 and pylon.getTransferPerTick() == nil, "pylon without a core")
              local reactor = peripheral.find("draconic_reactor")
              assert(reactor.setFailSafe(true) == true and reactor.setDrive(80) == 80, "reactor controls")
              assert(reactor.chargeReactor() == false and reactor.activateReactor() == false and reactor.stopReactor() == false, "an empty reactor must refuse")
              local info = reactor.getReactorInfo()
              assert(info.status == "cold" and info.failSafe == true and info.drive == 80 and info.maxFuelConversion == 0, textutils.serialise(info))
              for _, key in ipairs({"temperature", "fieldStrength", "maxFieldStrength", "energySaturation", "maxEnergySaturation", "fuelConversion",
                  "generationRate", "fieldDrainRate", "fuelConversionRate"}) do assert(type(info[key]) == "number", key) end
            end)
            local file = fs.open("result.txt", "w")
            file.write(ok and "ok" or tostring(problem))
            file.close()
            """;
    private final ServerLevel level;
    private final Path result;
    private int waited;

    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    private static Block block(String name) { return DraconicNext.content().blocks.get(name).get(); }
    private static ItemStack item(String name) { return new ItemStack(DraconicNext.content().items.get(name).get()); }

    /** Runs the checks over the next ticks (a computer needs them), then writes the report and stops the server. */
    static void runServer(ServerStartedEvent event, String summary) {
        var server = event.getServer();
        try {
            var checks = new ModIntegrationChecks(server.overworld());
            boolean[] done = {false};
            NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post tick) -> {
                if (done[0]) return;
                String result;
                try {
                    if (!checks.finished()) return;
                    result = summary;
                } catch (Throwable failure) {
                    failure.printStackTrace();
                    result = "FAILED: " + failure;
                }
                done[0] = true;
                report(server, result);
            });
        } catch (Throwable failure) {
            failure.printStackTrace();
            report(server, "FAILED: " + failure);
        }
    }
    static void report(MinecraftServer server, String result) {
        System.out.println(result);
        try { Files.writeString(Path.of("port-checks.txt"), result + System.lineSeparator()); } catch (IOException ignored) {}
        server.halt(false);
    }

    private ModIntegrationChecks(ServerLevel level) throws IOException {
        this.level = level;
        Path computer = level.getServer().getWorldPath(LevelResource.ROOT).resolve("computercraft/computer/" + COMPUTER_ID);
        result = computer.resolve("result.txt");
        curios();
        Files.createDirectories(computer);
        Files.deleteIfExists(result);
        Files.writeString(computer.resolve("startup.lua"), PROGRAM);
        level.setChunkForced(COMPUTER.getX() >> 4, COMPUTER.getZ() >> 4, true);
        level.setBlock(COMPUTER, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(CORE, block("reactor_core").defaultBlockState(), 3);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            level.setBlock(CORE.relative(side, 5), block("reactor_stabilizer").defaultBlockState().setValue(ReactorComponentBlock.FACING, side.getOpposite()), 3);
        }
        var stabilizer = (ReactorComponentBlockEntity) level.getBlockEntity(CORE.east(5));
        stabilizer.pokeCore();
        require(stabilizer.core() != null, "The test reactor must form");
        level.setBlock(COMPUTER.north(), block("flux_gate").defaultBlockState(), 3);
        level.setBlock(COMPUTER.south(), block("energy_pylon").defaultBlockState(), 3);
        level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack(), "setblock " + COMPUTER.getX() + " " + COMPUTER.getY() + " "
                + COMPUTER.getZ() + " computercraft:computer_advanced{ComputerId:" + COMPUTER_ID + ",On:1b}");
    }
    /** Called every tick; true once the computer finished and the machines show its commands. */
    private boolean finished() throws IOException {
        if (!Files.exists(result) || Files.size(result) == 0) {
            require(waited++ < TIMEOUT, "The computer did not finish its program");
            return false;
        }
        String text = Files.readString(result);
        require(text.equals("ok"), "Computer program failed: " + text);
        var gate = (FlowGateBlockEntity) level.getBlockEntity(COMPUTER.north());
        require(gate.overridden() && gate.controller().target(0) == 5_000_000_000L && gate.controller().low() == 1000, "The program must reach the real gate");
        var reactor = ((ReactorCoreBlockEntity) level.getBlockEntity(CORE)).controller().snapshot();
        require(reactor.failSafe() && reactor.drive() == .8, "The program must reach the real reactor");
        return true;
    }
    private void curios() {
        var player = FakePlayerFactory.getMinecraft(level);
        ItemStack capacitor = item("draconic_capacitor");
        for (String name : new String[]{"wyvern_capacitor", "draconic_capacitor", "creative_capacitor"}) {
            require(CuriosApi.isStackValid(new SlotContext("charm", player, 0, false, true), item(name)), name + " must fit a charm slot");
        }
        CuriosApi.getCuriosInventoryOrNull(player).reset(); // a fake player never logs in, which is when slots are set up
        require(CuriosApi.getCuriosInventoryOrNull(player).getStacksHandler("charm").isPresent(), "Players must have a charm slot");
        var rules = (CapacitorItem) capacitor.getItem();
        rules.energy(capacitor).insert(10_000_000, false);
        capacitor.set(DraconicNext.content().portableEnergy.get(), CapacitorItem.data(capacitor).withMode(3));
        ItemStack tool = item("wyvern_pick");
        player.getInventory().setItem(20, tool);
        CuriosApi.getCurioOrNull(capacitor).curioTick(new SlotContext("charm", player, 0, false, true));
        ItemStack charged = player.getInventory().getItem(20);
        long gained = ((EnergyItem) charged.getItem()).detachedEnergy(charged).amount();
        require(gained > 0 && rules.detachedEnergy(capacitor).amount() == 10_000_000 - gained, "A worn capacitor must charge the inventory, moved " + gained);
        player.getInventory().setItem(20, ItemStack.EMPTY);
        var worn = CuriosApi.getCuriosInventoryOrNull(player);
        ItemStack other = item("draconic_pick");
        worn.setEquippedCurio("charm", 0, other);
        long before = rules.detachedEnergy(capacitor).amount();
        rules.charge(capacitor, player);
        ItemStack after = worn.findCurio("charm", 0).orElseThrow().stack();
        gained = ((EnergyItem) after.getItem()).detachedEnergy(after).amount();
        require(gained > 0 && rules.detachedEnergy(capacitor).amount() == before - gained, "A capacitor must charge other worn curios, moved " + gained);
        worn.setEquippedCurio("charm", 0, ItemStack.EMPTY);
    }
}
