package net.solarspire.draconicnext.smoke;

import net.solarspire.draconicnext.api.energy.EnergyCoreController;
import net.solarspire.draconicnext.api.energy.EnergyState;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.*;
import net.solarspire.draconicnext.common.client.render.gpu.GpuMeshes;
import net.solarspire.draconicnext.common.client.render.gpu.RenderPath;
import net.solarspire.draconicnext.common.client.shader.DEShaders;
import net.solarspire.draconicnext.common.wireless.WirelessCrystalBlockEntity;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Development only ({@code :neoforge:runRenderClient}): draws the same frozen moment through the old render path, the CPU
 * path and the persistent GPU meshes and compares the pictures pixel by pixel, then checks that every mesh is freed.
 * Report and pictures: {@code build/render-client/render-checks}.
 */
@Mod(value = "de_port_smoke", dist = Dist.CLIENT)
public final class RenderPathChecks {
    private enum Path3 { GPU, OLD, CPU, GPU_AGAIN }
    /** Camera position, the point it looks at, and whether the pictures are always kept. */
    private record View(String name, double x, double y, double z, double tx, double ty, double tz, boolean keep) {}
    private static final int Y = 160, SETTLE = 40;
    private static final BlockPos RELAYS = new BlockPos(0, Y, 40), WEARERS = new BlockPos(0, Y + 30, -40);

    private final List<View> views = new ArrayList<>();
    private final List<String> report = new ArrayList<>(), failures = new ArrayList<>();
    private final NativeImage[] shots = new NativeImage[Path3.values().length];
    private final long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.MINUTES.toNanos(3);
    private CompletableFuture<?> work;
    private int stage, view, frame, wait;
    private volatile int arrived;

    public RenderPathChecks() {
        if (!Boolean.getBoolean("draconicnext.render_checks")) return;
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> guarded(this::tick));
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Post event) -> guarded(this::afterFrame));
    }
    private void guarded(Runnable step) {
        try {
            if (stage < 0) return;
            if (System.nanoTime() > deadline) throw new AssertionError("timed out at stage " + stage + ", view " + view);
            step.run();
        } catch (Throwable e) {
            com.mojang.logging.LogUtils.getLogger().error("Render check failed", e);
            failures.add("stage " + stage + ": " + e);
            finish();
        }
    }

    private void tick() {
        var client = Minecraft.getInstance();
        if (work != null) { if (!work.isDone()) return; work.join(); work = null; }
        if (wait > 0) { wait--; return; }
        switch (stage) {
            case 0 -> {
                if (!(client.gui.screen() instanceof TitleScreen)) return;
                stage = 1;
                client.options.pauseOnLostFocus = false;
                if (!client.gui.hud.isHidden()) client.gui.hud.toggle();
                client.options.renderDistance().set(8);
                // Enchanted armor would otherwise shimmer from one picture to the next.
                client.options.glintSpeed().set(0.0);
                client.createWorldOpenFlows().createFreshLevel("de-render-" + UUID.randomUUID(),
                        new LevelSettings("DE Render Checks", GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(262, false, false), lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), client.gui.screen());
            }
            case 1 -> {
                if (client.level == null || client.player == null || client.getSingleplayerServer() == null || client.gui.screen() != null) return;
                stage = 2;
                work = client.getSingleplayerServer().submit(() -> {
                    var server = client.getSingleplayerServer();
                    for (String command : List.of("gamerule advance_time false", "gamerule advance_weather false", "time set midnight", "tp @a 0.5 170 0.5"))
                        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
                    server.getPlayerList().getPlayers().getFirst().setNoGravity(true);
                    build(server.overworld());
                    for (String command : wearers()) server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
                });
                wait = 100;
            }
            case 2 -> {
                stage = 3;
                work = client.getSingleplayerServer().submit(() -> {
                    var server = client.getSingleplayerServer();
                    server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tick freeze");
                    // Placed frozen, so the water stays where it is.
                    for (int y = -4; y <= 5; y++) for (int x = -12; x <= 12; x++) server.overworld().setBlock(new BlockPos(x, Y + y, -16),
                            (x < -4 ? Blocks.WATER : x < 4 ? Blocks.GLASS : Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.LIGHT_BLUE)).defaultBlockState(), 2 | 16);
                });
                wait = 20;
            }
            case 3 -> {
                // Flows and sparks without waiting for real energy: the server is frozen, nothing overwrites them.
                for (var random = net.minecraft.util.RandomSource.create(1); wait < 60; wait++) for (BlockEntity entity : crystals(client)) {
                    int[] flows = new int[links(entity)], receivers = new int[entity instanceof WirelessCrystalBlockEntity w ? w.controller().receivers().size() : 0];
                    Arrays.fill(flows, 4 + entity.getBlockPos().getX() % 3 * 5); Arrays.fill(receivers, 15);
                    if (entity instanceof WirelessCrystalBlockEntity w) w.effects.tick(flows, receivers, random);
                    else ((CrystalBlockEntity) entity).effects.tick(flows, receivers, random);
                }
                wait = 0;
                report.add("backend=" + RenderSystem.getDevice().getDeviceInfo().backendName() + " device=" + RenderSystem.getDevice().getDeviceInfo().name() + " sodium=" + net.neoforged.fml.ModList.get().isLoaded("sodium") + " crystals=" + crystals(client).size());
                String backend = RenderSystem.getDevice().getDeviceInfo().backendName(), wanted = System.getProperty("draconicnext.render_backend", "vulkan");
                int dressed = client.level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(WEARERS).inflate(30),
                        e -> e != client.player && e.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).getItem() instanceof net.solarspire.draconicnext.common.armor.DraconicArmorItem).size();
                report.add("wearers of armor: " + dressed);
                expect(dressed == 12, "12 bodies should wear armor, not " + dressed);
                expect(backend.equalsIgnoreCase(wanted), "backend is " + backend + ", wanted " + wanted);
                addViews();
                view = 0; frame = -4 * SETTLE; stage = 4;
            }
            case 5 -> {
                expect(GpuMeshes.liveCount() > 0, "no live meshes after drawing");
                report.add("live meshes after all views: " + GpuMeshes.liveCount() + " (" + GpuMeshes.liveBytes() + " bytes)");
                stage = 6;
                int before = GpuMeshes.liveCount();
                work = client.getSingleplayerServer().submit(() -> client.getSingleplayerServer().overworld().setBlock(core(4), Blocks.AIR.defaultBlockState(), 2 | 16))
                        .thenRun(() -> meshesBefore = before);
                wait = 10;
            }
            case 6 -> {
                report.add("after breaking a core: " + GpuMeshes.liveCount());
                expect(GpuMeshes.liveCount() == meshesBefore - 1, "a broken core must free its conduits: " + meshesBefore + " before, " + GpuMeshes.liveCount() + " after");
                stage = 7;
                work = client.reloadResourcePacks().thenRunAsync(() -> meshesBefore = GpuMeshes.liveCount(), client);
            }
            case 7 -> {
                report.add("right after a resource reload: " + meshesBefore);
                wait = 40; stage = 8;
            }
            case 8 -> {
                report.add("drawn again after the reload: " + GpuMeshes.liveCount());
                expect(GpuMeshes.liveCount() > 0, "meshes must be baked again after a reload");
                stage = 9;
                client.disconnectWithSavingScreen();
                wait = 5;
            }
            case 9 -> {
                if (client.level != null) return;
                report.add("after leaving the world: " + GpuMeshes.liveCount());
                expect(GpuMeshes.liveCount() == 0, "leaving the world must free every mesh");
                finish();
            }
            default -> { }
        }
    }
    private volatile int meshesBefore;

    /** Holds the camera and the crystal clock still and takes one picture per path, a few frames apart. */
    private void afterFrame() {
        var client = Minecraft.getInstance();
        if (stage != 4 || client.player == null) return;
        if (view == views.size()) { path(Path3.GPU); stage = 5; return; }
        View v = views.get(view);
        aim(client, v);
        set(DEShaders.class, "ticks", 5000);
        frame++;
        if (frame < 0) { path(Path3.GPU); return; }
        int step = frame / 3, phase = frame % 3;
        if (step < shots.length) {
            if (phase == 0) path(Path3.values()[step]);
            else if (phase == 2) Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> { shots[step] = image; arrived++; });
            return;
        }
        if (arrived < shots.length) return;
        compare(v);
        arrived = 0;
        view++;
        // Nearby views need no new chunks.
        frame = view < views.size() && views.get(view).name.startsWith("sweep") && v.name.startsWith("sweep") ? -3 : -SETTLE;
    }

    private void compare(View v) {
        boolean bad = false;
        StringBuilder line = new StringBuilder(v.name);
        for (Path3 path : List.of(Path3.GPU_AGAIN, Path3.CPU, Path3.OLD)) {
            NativeImage a = shots[Path3.GPU.ordinal()], b = shots[path.ordinal()];
            int max = 0, over = 0; long sum = 0, changed = 0;
            NativeImage diff = new NativeImage(a.getWidth(), a.getHeight(), false);
            for (int y = 0; y < a.getHeight(); y++) for (int x = 0; x < a.getWidth(); x++) {
                int p = a.getPixel(x, y), q = b.getPixel(x, y), worst = 0, shown = 0xFF000000;
                for (int shift = 0; shift < 24; shift += 8) {
                    int d = Math.abs((p >> shift & 0xFF) - (q >> shift & 0xFF));
                    worst = Math.max(worst, d); sum += d; shown |= Math.min(255, d * 10) << shift;
                }
                diff.setPixel(x, y, shown);
                if (worst > 0) changed++;
                if (worst > 8) over++;
                max = Math.max(max, worst);
            }
            line.append(String.format(Locale.ROOT, " | %s: max %d, >0 %d px, >8 %d px, mean %.4f", path == Path3.GPU_AGAIN ? "noise" : "gpu/" + path.name().toLowerCase(Locale.ROOT),
                    max, changed, over, sum / 3.0 / a.getWidth() / a.getHeight()));
            boolean off = path != Path3.GPU_AGAIN && over > a.getWidth() * a.getHeight() / 2000;
            if (off) bad = true;
            if (off || v.keep && path == Path3.OLD) write(diff, v.name + "-diff-" + path.name().toLowerCase(Locale.ROOT));
            diff.close();
        }
        if (bad) failures.add("pictures differ: " + line);
        if (bad || v.keep) for (Path3 path : List.of(Path3.GPU, Path3.OLD)) write(shots[path.ordinal()], v.name + "-" + path.name().toLowerCase(Locale.ROOT));
        report.add(line.toString());
        for (NativeImage image : shots) image.close();
    }

    private void expect(boolean condition, String message) { if (!condition) failures.add(message); }

    private static java.nio.file.Path out() { return Minecraft.getInstance().gameDirectory.toPath().resolve("render-checks"); }
    private static void write(NativeImage image, String name) {
        try { Files.createDirectories(out()); image.writeToFile(out().resolve(name + ".png")); } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
    }
    private void finish() {
        stage = -1;
        try {
            Files.createDirectories(out());
            Files.writeString(out().resolve("report.txt"), (failures.isEmpty() ? "Render checks passed" : "Render checks FAILED:\n" + String.join("\n", failures))
                    + "\n\n" + String.join("\n", report) + "\n");
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        Minecraft.getInstance().stop();
    }

    /** CPU is what draws under a shader pack or after a failure. */
    private static void path(Path3 path) {
        RenderPath.forceOld(path == Path3.OLD);
        set(GpuMeshes.class, "failed", path == Path3.CPU);
    }
    private static void set(Class<?> type, String name, Object value) {
        try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            field.set(null, value);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    private static void aim(Minecraft client, View v) {
        var player = client.player;
        double dx = v.tx - v.x, dy = v.ty - v.y, dz = v.tz - v.z;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz)), pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        player.getAbilities().mayfly = true;
        player.getAbilities().flying = true;
        player.setDeltaMovement(0, 0, 0);
        player.setPos(v.x, v.y - player.getEyeHeight(), v.z);
        player.setOldPosAndRot();
        player.setYRot(yaw); player.setXRot(pitch); player.yRotO = yaw; player.xRotO = pitch;
    }

    // region Scene

    private static BlockPos core(int tier) { return switch (tier) { case 1 -> new BlockPos(0, Y, 0); case 4 -> new BlockPos(-34, Y, 0); case 6 -> new BlockPos(-34, Y, 48); default -> new BlockPos(48, Y, 0); }; }
    private static net.minecraft.world.level.block.Block block(String id) { return DraconicNext.content().blocks.get(id).get(); }

    private static void build(ServerLevel level) {
        core(level, 1, 0.5, -1);
        core(level, 4, 0.3, 0x30C060);
        core(level, 6, 0, -1);
        core(level, 8, 1, -1);
        String[] tiers = {"basic", "wyvern", "draconic", "chaotic"};
        for (int i = 0; i < 4; i++) {
            BlockPos relay = RELAYS.offset(i * 3, 0, 0), direct = relay.offset(0, 0, 6), wireless = relay.offset(0, 4, 3);
            level.setBlock(relay, block("relay_crystal_" + tiers[i]).defaultBlockState(), 3);
            level.setBlock(direct, block("direct_crystal_" + tiers[i]).defaultBlockState().setValue(CrystalRelayBlock.FACING, Direction.values()[i + 2]), 3);
            level.setBlock(wireless, block("wireless_crystal_" + tiers[i]).defaultBlockState(), 3);
            BlockPos device = wireless.offset(0, 0, 4);
            level.setBlock(device, block("creative_rf_source").defaultBlockState(), 3);
            ((WirelessCrystalBlockEntity) level.getBlockEntity(wireless)).controller().toggleReceiver(CrystalBlockEntity.grid(device), Direction.NORTH.get3DDataValue());
            link(level, relay, direct);
            link(level, relay, wireless);
            level.sendBlockUpdated(wireless, level.getBlockState(wireless), level.getBlockState(wireless), 3);
        }
        // A long link with one end far away.
        BlockPos far = RELAYS.offset(9, 0, -90);
        level.setBlock(far, block("relay_crystal_chaotic").defaultBlockState(), 3);
        link(level, RELAYS.offset(9, 0, 0), far);
    }
    /** Armor stands, zombies and player bodies in both sets of armor, plain and enchanted. */
    private static List<String> wearers() {
        List<String> commands = new ArrayList<>(List.of("fill " + (WEARERS.getX() - 2) + " " + (WEARERS.getY() + 3) + " " + (WEARERS.getZ() - 2) + " " + (WEARERS.getX() + 25) + " " + (WEARERS.getY() + 3) + " " + (WEARERS.getZ() + 2) + " minecraft:light[level=15]"));
        String[] entities = {"armor_stand", "zombie", "mannequin"}, tiers = {"wyvern", "draconic"};
        for (int e = 0; e < entities.length; e++) for (int t = 0; t < tiers.length; t++) for (int glint = 0; glint < 2; glint++) {
            StringBuilder worn = new StringBuilder();
            for (String[] piece : new String[][]{{"head", "helm"}, {"chest", "chest"}, {"legs", "legs"}, {"feet", "boots"}})
                worn.append(worn.isEmpty() ? "" : ",").append(piece[0]).append(":{id:\"draconicnext:").append(tiers[t]).append('_').append(piece[1])
                        .append("\",components:{\"minecraft:enchantment_glint_override\":").append(glint == 1).append("}}");
            commands.add("summon minecraft:" + entities[e] + " " + (WEARERS.getX() + e * 8 + t * 4 + glint * 2 + 0.5) + " " + WEARERS.getY() + " " + (WEARERS.getZ() + 0.5)
                    + " {NoGravity:1b,NoAI:1b,Silent:1b,Invulnerable:1b,PersistenceRequired:1b,Tags:[\"wearer\"],Rotation:[" + (150 + 15 * t) + "f,0f],equipment:{" + worn + "}}");
        }
        return commands;
    }
    private static void link(ServerLevel level, BlockPos a, BlockPos b) {
        for (BlockPos[] pair : new BlockPos[][]{{a, b}, {b, a}}) {
            var entity = level.getBlockEntity(pair[0]);
            var controller = entity instanceof WirelessCrystalBlockEntity w ? w.controller() : ((CrystalBlockEntity) entity).controller();
            if (!controller.addLink(CrystalBlockEntity.grid(pair[1]))) throw new AssertionError("Cannot link " + pair[0] + " to " + pair[1]);
            entity.setChanged();
            level.sendBlockUpdated(pair[0], entity.getBlockState(), entity.getBlockState(), 3);
        }
    }
    private static void core(ServerLevel level, int tier, double fill, int colour) {
        BlockPos pos = core(tier);
        level.setBlock(pos, block("energy_storage_core").defaultBlockState(), 3);
        var core = (EnergyCoreBlockEntity) level.getBlockEntity(pos);
        core.selectTier(tier);
        for (var requirement : core.controller().structure()) {
            BlockState state = (switch (requirement.material()) { case DRACONIUM -> block("draconium_block"); case REDSTONE -> Blocks.REDSTONE_BLOCK; case AWAKENED -> block("draconic_block"); }).defaultBlockState();
            level.setBlock(pos.offset(requirement.offset().x(), requirement.offset().y(), requirement.offset().z()), state, 3);
        }
        var rule = core.controller().stabilizerRule();
        for (Direction direction : Direction.values()) {
            if (direction.getAxis() == Direction.Axis.Z && rule.count() < 4 || direction.getAxis() == Direction.Axis.Y && rule.count() < 6) continue;
            BlockPos centre = pos.relative(direction, rule.minDistance());
            var axis = switch (direction.getAxis()) { case X -> EnergyCoreController.Axis.X; case Y -> EnergyCoreController.Axis.Y; case Z -> EnergyCoreController.Axis.Z; };
            level.setBlock(centre, block("energy_core_stabilizer").defaultBlockState(), 3);
            if (rule.large()) for (var ring : EnergyCoreController.ring(CrystalBlockEntity.grid(centre), axis)) level.setBlock(CrystalBlockEntity.blockPos(ring), block("energy_core_stabilizer").defaultBlockState(), 3);
        }
        if (!core.activate()) throw new AssertionError("Core of tier " + tier + " does not start forming");
        for (int t = 0; t < EnergyCoreController.FORMING_TICKS; t++) EnergyCoreBlockEntity.tick(level, pos, level.getBlockState(pos), core);
        if (!core.controller().active()) throw new AssertionError("Core of tier " + tier + " did not form");
        core.setColour(colour);
        core.energy().restore(new EnergyState((long) (core.energy().limits().capacity() * fill), core.energy().limits()));
        level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), 3);
    }
    private static List<BlockEntity> crystals(Minecraft client) {
        List<BlockEntity> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(RELAYS, RELAYS.offset(9, 4, 6))) {
            var entity = client.level.getBlockEntity(pos);
            if (entity instanceof CrystalBlockEntity || entity instanceof WirelessCrystalBlockEntity) found.add(entity);
        }
        var far = client.level.getBlockEntity(RELAYS.offset(9, 0, -90));
        if (far instanceof CrystalBlockEntity) found.add(far);
        return found;
    }
    private static int links(BlockEntity entity) {
        return entity instanceof WirelessCrystalBlockEntity w ? w.controller().links().size() : ((CrystalBlockEntity) entity).controller().links().size();
    }

    private void addViews() {
        for (int tier : new int[]{1, 4, 6, 8}) {
            BlockPos pos = core(tier);
            double distance = switch (tier) { case 1 -> 6; case 4 -> 13; default -> 24; };
            views.add(new View("core-t" + tier, pos.getX() + 0.5 + distance * 0.6, Y + distance * 0.35, pos.getZ() + 0.5 + distance, pos.getX() + 0.5, Y + 0.5, pos.getZ() + 0.5, true));
        }
        BlockPos t8 = core(8);
        views.add(new View("conduit-close", t8.getX() + 11, Y + 1.2, t8.getZ() + 2.5, t8.getX() + 13, Y + 0.5, t8.getZ() + 0.5, true));
        views.add(new View("several-cores", 6, Y + 14, 34, -8, Y, 0, true));
        views.add(new View("behind-water-and-glass", 0.5, Y + 1, -26, 0.5, Y + 0.5, 0, true));
        views.add(new View("in-front-of-water-and-glass", 0.5, Y + 1, 9, 0.5, Y + 0.5, -16, true));
        double cx = RELAYS.getX() + 5, cz = RELAYS.getZ();
        views.add(new View("crystals-close", cx, Y + 3, cz - 5, cx, Y + 2, cz + 3, true));
        views.add(new View("crystals-middle", cx, Y + 5, cz - 15, cx, Y + 2, cz + 3, true));
        views.add(new View("crystals-far", cx, Y + 9, cz - 38, cx, Y + 2, cz + 3, true));
        for (int e = 0; e < 3; e++) for (int side = -1; side <= 1; side += 2) {
            double wx = WEARERS.getX() + e * 8 + 3.5, wz = WEARERS.getZ() + 0.5;
            views.add(new View("armor-" + e + (side < 0 ? "-front" : "-back"), wx + side, WEARERS.getY() + 1.6, wz + side * 4, wx, WEARERS.getY() + 1, wz, true));
        }
        // Turning on the spot: whatever the culling drops must be off screen on the old path too.
        for (int i = 0; i < 24; i++) {
            double angle = i * Math.PI / 12;
            views.add(new View("sweep-core-" + i * 15, 48 + 6, Y + 3, 14, 54 + Math.cos(angle) * 10, Y + 3 - 3 * Math.sin(angle * 2), 14 + Math.sin(angle) * 10, false));
        }
        for (int i = 0; i < 24; i++) {
            double angle = i * Math.PI / 12;
            views.add(new View("sweep-links-" + i * 15, 11, Y + 1.5, 2, 11 + Math.cos(angle) * 10, Y + 1.5 + 2 * Math.sin(angle * 3), 2 + Math.sin(angle) * 10, false));
        }
    }
    // endregion
}
