package net.solarspire.draconicnext.smoke;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.*;
import net.solarspire.draconicnext.common.client.*;
import net.solarspire.draconicnext.common.menu.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.nio.file.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/** Development-only native client harness. Mod code is loaded from its packaged jar. */
@Mod(value = "de_port_smoke", dist = Dist.CLIENT)
public final class PortClientChecks {
    private int stage, screenTicks, checks;
    /** What the current stage last saw while waiting, reported on timeout. */
    private String waiting = "";
    /** Infuser charge and capacity on the server when its screen opens; the client menu must sync to these. */
    private volatile long infuserEnergy = -1, infuserCapacity = -1;
    /** Grinder charge and capacity on the server when its screen opens. */
    private volatile long grinderEnergy = -1, grinderCapacity = -1;
    private final AtomicInteger screenshots = new AtomicInteger();
    private CompletableFuture<?> work;
    private final long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.MINUTES.toNanos(4);
    public PortClientChecks() {
        if (Boolean.getBoolean("draconicnext.client_checks")) NeoForge.EVENT_BUS.addListener(this::tick);
    }
    private void tick(ClientTickEvent.Post event) {
        var client = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new AssertionError("NeoForge client check timed out at stage " + stage + (waiting.isEmpty() ? "" : " (" + waiting + ")"));
            if (work != null) { if (!work.isDone()) return; work.join(); work = null; }
            switch (stage) {
                case 0 -> {
                    if (!(client.gui.screen() instanceof TitleScreen)) return;
                    for (var type : java.util.List.of(DraconicNext.class, DraconicNext.core().getClass(),
                            net.solarspire.draconicnext.api.CoreFactory.class, net.solarspire.draconicnext.neoforge.DraconicNextNeoForge.class)) {
                        if (!type.getProtectionDomain().getCodeSource().getLocation().getPath().endsWith(".jar")) throw new AssertionError("Loose mod class " + type);
                    }
                    stage = 1;
                    client.options.pauseOnLostFocus = false;
                    client.createWorldOpenFlows().createFreshLevel("de-check-" + java.util.UUID.randomUUID(),
                            new LevelSettings("DE Port Checks", GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT),
                            new WorldOptions(262, false, false), lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET)
                                    .getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), client.gui.screen());
                }
                case 1 -> {
                    if (client.level == null || client.player == null || client.getSingleplayerServer() == null || client.gui.screen() != null) return;
                    stage = 2;
                    work = client.getSingleplayerServer().submit(() -> {
                        var server = client.getSingleplayerServer();
                        checks = new PortServerChecks().run(server.overworld());
                        var player = server.getPlayerList().getPlayers().getFirst();
                        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tp @a 0.5 130 2.5");
                        player.setNoGravity(true);
                        var machine = (EnergyInfuserBlockEntity) server.overworld().getBlockEntity(new BlockPos(0, 130, 0));
                        var item = (net.solarspire.draconicnext.common.item.CapacitorItem) DraconicNext.content().items.get("wyvern_capacitor").get();
                        var stack = new net.minecraft.world.item.ItemStack(item); var energy = item.energy(stack);
                        energy.restore(new net.solarspire.draconicnext.api.energy.EnergyState(energy.limits().capacity(), energy.limits())); machine.setItem(0, stack);
                        infuserEnergy = machine.energy().amount(); infuserCapacity = machine.energy().limits().capacity();
                        MachineMenu.open(player, machine, MachineMenu.Kind.INFUSER);
                    });
                }
                case 2 -> {
                    if (!(client.gui.screen() instanceof MachineScreen screen) || screen.getMenu().energy() != infuserEnergy
                            || screen.getMenu().capacity() != infuserCapacity) return;
                    if (++screenTicks < 5) return;
                    screenshot(client, "infuser"); client.player.closeContainer(); stage = 3; screenTicks = 0;
                }
                case 3 -> {
                    if (++screenTicks < 5) return;
                    stage = 4; screenTicks = 0;
                    work = client.getSingleplayerServer().submit(() -> {
                        var server = client.getSingleplayerServer();
                        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tp @a 384.5 160 2.5");
                        MachineMenu.open(server.getPlayerList().getPlayers().getFirst(),
                                (EnergyCoreBlockEntity) server.overworld().getBlockEntity(new BlockPos(384,160,0)), MachineMenu.Kind.ENERGY_CORE);
                    });
                }
                case 4 -> {
                    if (!(client.gui.screen() instanceof MachineScreen screen) || screen.getMenu().capacity() != Long.MAX_VALUE || screen.getMenu().energy() <= Integer.MAX_VALUE) return;
                    if (++screenTicks < 5) return;
                    screenshot(client, "energy-core"); client.player.closeContainer(); stage = 5; screenTicks = 0;
                }
                case 5 -> {
                    if (++screenTicks < 5) return;
                    stage = 6; screenTicks = 0;
                    work = client.getSingleplayerServer().submit(() -> {
                        var server = client.getSingleplayerServer();
                        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tp @a 0.5 190 2.5");
                        ParticleMenu.open(server.getPlayerList().getPlayers().getFirst(),
                                (ParticleGeneratorBlockEntity) server.overworld().getBlockEntity(new BlockPos(0,190,0)));
                    });
                }
                case 6 -> {
                    if (!(client.gui.screen() instanceof ParticleScreen screen) || !screen.getMenu().ready()) return;
                    if (++screenTicks < 5) return;
                    screenshot(client, "particle-settings");
                    // The legacy-style screen uses sliders; send the same packet its Apply button sends.
                    net.solarspire.draconicnext.common.DraconicNext.platform().sendToServer(new net.solarspire.draconicnext.common.particle.ParticleSettingsPayload(screen.getMenu().position(), new net.solarspire.draconicnext.api.machine.ParticleSettings(screen.getMenu().settings().ranges(), 7, 4, screen.getMenu().settings().collision())));
                    stage = 7;
                }
                case 7 -> {
                    if (!(client.gui.screen() instanceof ParticleScreen screen) || screen.getMenu().settings().delay() != 7 || screen.getMenu().settings().type() != 4) return;
                    var options = new net.solarspire.draconicnext.common.particle.CustomParticleOptions(0xffff8000, 2, 20, 0, 5, 4, false);
                    var particle = client.particleEngine.createParticle(options, 0,190,0,0,.1,0);
                    if (!(particle instanceof CustomParticle) || !particle.isAlive()) throw new AssertionError("Native particle provider failed");
                    for (int i = 0; i < 27; i++) particle.tick();
                    if (particle.isAlive()) throw new AssertionError("Native particle lifetime failed");
                    client.player.closeContainer(); stage = 8; screenTicks = 0;
                }
                case 8 -> {
                    if (++screenTicks < 5) return;
                    stage = 9;
                    work = client.getSingleplayerServer().submit(() -> net.solarspire.draconicnext.verification.PortWorldChecks
                            .preparePlayerDislocator(client.getSingleplayerServer().getPlayerList().getPlayers().getFirst()));
                }
                case 9 -> {
                    if (!client.player.getMainHandItem().is(DraconicNext.content().items.get("dislocator").get()) || client.player.getAbilities().instabuild) return;
                    client.gameMode.useItem(client.player, net.minecraft.world.InteractionHand.MAIN_HAND); stage = 10;
                }
                case 10 -> {
                    if (Math.abs(client.player.getY() - 220) > .01 || client.player.getHealth() != net.solarspire.draconicnext.verification.PortWorldChecks.DISLOCATOR_HEALTH || client.player.getMainHandItem().getDamageValue() != 1) return;
                    stage = 11;
                    work = client.getSingleplayerServer().submit(() -> {
                        if (!net.solarspire.draconicnext.verification.PortWorldChecks.playerDislocatorPassed(client.getSingleplayerServer().getPlayerList().getPlayers().getFirst()))
                            throw new AssertionError("Dislocator client use packet did not apply authoritative teleport and costs");
                    });
                }
                case 11 -> {
                    stage = 12; screenTicks = 0;
                    work = client.getSingleplayerServer().submit(() -> net.solarspire.draconicnext.verification.PortWorldChecks
                            .preparePlayerPedestal(client.getSingleplayerServer().getPlayerList().getPlayers().getFirst()));
                }
                case 12 -> {
                    waiting = "hand " + client.player.getMainHandItem() + ", pedestal " + client.level.getBlockEntity(new net.minecraft.core.BlockPos(0, 219, 3))
                            + " holding " + (client.level.getBlockEntity(new net.minecraft.core.BlockPos(0, 219, 3)) instanceof net.minecraft.world.Container pedestal ? pedestal.getItem(0) : "nothing")
                            + ", block " + client.level.getBlockState(new net.minecraft.core.BlockPos(0, 219, 3)) + ", player at " + client.player.position();
                    if (!net.solarspire.draconicnext.verification.UtilityClientChecks.pedestalReady(client)) return;
                    waiting = "";
                    net.solarspire.draconicnext.verification.UtilityClientChecks.inspectPedestal(client);
                    if (++screenTicks < 10) return;
                    screenshot(client, "pedestal"); net.solarspire.draconicnext.verification.UtilityClientChecks.usePedestal(client); stage = 13;
                }
                case 13 -> {
                    if (!net.solarspire.draconicnext.verification.UtilityClientChecks.pedestalTravelled(client)) return;
                    stage = 14;
                    work = client.getSingleplayerServer().submit(() -> {
                        if (!net.solarspire.draconicnext.verification.PortWorldChecks.playerPedestalPassed(client.getSingleplayerServer().getPlayerList().getPlayers().getFirst()))
                            throw new AssertionError("Pedestal use packet must teleport for one charge and no health");
                    });
                }
                case 14 -> {
                    stage = 15; screenTicks = 0;
                    work = client.getSingleplayerServer().submit(() -> net.solarspire.draconicnext.verification.PortWorldChecks
                            .preparePlayerDisenchanter(client.getSingleplayerServer().getPlayerList().getPlayers().getFirst()));
                }
                case 15 -> {
                    if (!net.solarspire.draconicnext.verification.UtilityClientChecks.disenchanterReady(client)) return;
                    if (++screenTicks < 5) return;
                    screenshot(client, "disenchanter"); net.solarspire.draconicnext.verification.UtilityClientChecks.extractEnchantment(client); stage = 16;
                }
                case 16 -> {
                    if (!net.solarspire.draconicnext.verification.UtilityClientChecks.disenchanterExtracted(client)) return;
                    stage = 17;
                    work = client.getSingleplayerServer().submit(() -> {
                        if (!net.solarspire.draconicnext.verification.PortWorldChecks.playerDisenchanterPassed(client.getSingleplayerServer().getPlayerList().getPlayers().getFirst()))
                            throw new AssertionError("Native disenchanter button must update authoritative enchantments, books and XP");
                    });
                }
                case 17 -> {
                    client.player.closeContainer(); stage = 18; screenTicks = 0;
                }
                case 18 -> {
                    if (++screenTicks < 5) return;
                    stage = 19; screenTicks = 0;
                    work = client.getSingleplayerServer().submit(() -> {
                        var player = client.getSingleplayerServer().getPlayerList().getPlayers().getFirst();
                        net.solarspire.draconicnext.verification.PortWorldChecks.preparePlayerGrinder(player);
                        var machine = (GrinderBlockEntity) player.level().getBlockEntity(new BlockPos(0, 250, 0));
                        // The world check left one cow strike and one full-rate discharge of the capacitor in the grinder.
                        long receive = machine.inputEnergy().limits().receive();
                        grinderEnergy = machine.energy().amount(); grinderCapacity = machine.energy().limits().capacity();
                        if (grinderEnergy != 2 * receive - machine.controller().strikeCost(10))
                            throw new AssertionError("Grinder must keep the world check's charge, has " + grinderEnergy);
                    });
                }
                case 19 -> {
                    waiting = client.gui.screen() instanceof MachineScreen open ? "grinder menu " + open.getMenu().kind() + " energy " + open.getMenu().energy()
                            + "/" + open.getMenu().capacity() + " active " + open.getMenu().active() : "screen " + client.gui.screen();
                    if (!(client.gui.screen() instanceof MachineScreen screen) || screen.getMenu().kind() != MachineMenu.Kind.GRINDER
                            || screen.getMenu().capacity() != grinderCapacity || screen.getMenu().energy() != grinderEnergy || !screen.getMenu().active()) return;
                    if (++screenTicks < 5) return;
                    screenshot(client, "grinder"); waiting = ""; stage = 20;
                }
                case 20 -> {
                    if (screenshots.get() != 6) return;
                    client.player.closeContainer(); stage = 21; screenTicks = 0;
                }
                case 21 -> {
                    if (++screenTicks < 5) return;
                    stage = 22; screenTicks = 0;
                    work = client.getSingleplayerServer().submit(() -> net.solarspire.draconicnext.verification.PortWorldChecks
                            .preparePlayerFlowGate(client.getSingleplayerServer().getPlayerList().getPlayers().getFirst(), false));
                }
                case 22 -> {
                    if (!net.solarspire.draconicnext.verification.UtilityClientChecks.flowReady(client, false, false)) return;
                    if (++screenTicks < 5) return;
                    screenshot(client, "flux-gate"); net.solarspire.draconicnext.verification.UtilityClientChecks.applyFlow(client); stage = 23;
                }
                case 23 -> {
                    if (!net.solarspire.draconicnext.verification.UtilityClientChecks.flowReady(client, false, true)) return;
                    stage = 24;
                    work = client.getSingleplayerServer().submit(() -> {
                        if (!net.solarspire.draconicnext.verification.PortWorldChecks.playerFlowGatePassed(client.getSingleplayerServer().getPlayerList().getPlayers().getFirst(), false))
                            throw new AssertionError("Flux gate Apply packet must update authoritative signed-long rates");
                    });
                }
                case 24 -> { client.player.closeContainer(); stage = 25; screenTicks = 0; }
                case 25 -> {
                    if (++screenTicks < 5) return;
                    stage = 26; screenTicks = 0;
                    work = client.getSingleplayerServer().submit(() -> net.solarspire.draconicnext.verification.PortWorldChecks
                            .preparePlayerFlowGate(client.getSingleplayerServer().getPlayerList().getPlayers().getFirst(), true));
                }
                case 26 -> {
                    if (!net.solarspire.draconicnext.verification.UtilityClientChecks.flowReady(client, true, false)) return;
                    if (++screenTicks < 5) return;
                    screenshot(client, "fluid-gate"); net.solarspire.draconicnext.verification.UtilityClientChecks.applyFlow(client); stage = 27;
                }
                case 27 -> {
                    if (!net.solarspire.draconicnext.verification.UtilityClientChecks.flowReady(client, true, true)) return;
                    stage = 28;
                    work = client.getSingleplayerServer().submit(() -> {
                        if (!net.solarspire.draconicnext.verification.PortWorldChecks.playerFlowGatePassed(client.getSingleplayerServer().getPlayerList().getPlayers().getFirst(), true))
                            throw new AssertionError("Fluid gate Apply packet must update authoritative signed-long rates");
                    });
                }
                case 28 -> {
                    if (screenshots.get() != 8) return;
                    String result = "Minecraft 26.3 NeoForge client checks passed: " + checks + " world assertions; 7 screens; settings packet; particle lifetime; dislocator use packet; pedestal renderer and use packet; disenchanter button; grinder energy synchronization; flux/fluid gate Apply packets";
                    Files.writeString(Path.of("client-checks.txt"), result + System.lineSeparator()); System.out.println(result);
                    stage = 29; client.stop();
                }
            }
        } catch (Throwable failure) {
            failure.printStackTrace();
            try { Files.writeString(Path.of("client-checks.txt"), "FAILED: " + failure); } catch (Exception ignored) {}
            stage = 29; client.stop();
        }
    }
    private void screenshot(Minecraft client, String name) {
        Screenshot.grab(client.gameDirectory, "draconic-evolution-" + name + ".png", client.gameRenderer.mainRenderTarget(), 1, message -> screenshots.incrementAndGet());
    }
}
