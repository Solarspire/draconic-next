package net.solarspire.draconicnext.smoke;

import com.hbm.api.energymk2.EnergyHandler;
import com.hbm.blocks.multiblock.MultiblockCoreBlock;
import com.hbm.blocks.multiblock.MultiblockSurface;
import com.hbm.capability.MachineCaps;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.CrystalBlockEntity;
import net.solarspire.draconicnext.common.wireless.WirelessContent;
import net.solarspire.draconicnext.common.wireless.WirelessCrystalBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Wireless crystals against the real NTM NEXT jar, through the server's own item-use path. */
final class NtmNextChecks {
    private static final BlockPos MACHINE = new BlockPos(8, 40, 8), CRYSTAL = MACHINE.west(26);
    private static final int EXTENT = 16;
    private final ServerLevel level;
    private final net.neoforged.neoforge.common.util.FakePlayer player;
    private final ItemStack binder;

    private NtmNextChecks(ServerLevel level) {
        this.level = level;
        player = FakePlayerFactory.getMinecraft(level);
        binder = new ItemStack(DraconicNext.content().items.get("crystal_binder").get());
        binder.set(DraconicNext.content().binderTarget.get(), GlobalPos.of(level.dimension(), CRYSTAL));
        player.setItemInHand(InteractionHand.MAIN_HAND, binder);
        player.setPos(Vec3.atCenterOf(MACHINE.above(20)));
    }

    static void runServer(ServerStartedEvent event) {
        String result;
        try {
            result = "NTM NEXT checks passed: " + new NtmNextChecks(event.getServer().overworld()).run();
        } catch (Throwable failure) {
            failure.printStackTrace();
            result = "FAILED: " + failure;
        }
        System.out.println(result);
        try { Files.writeString(Path.of("port-checks.txt"), result + System.lineSeparator()); } catch (Exception ignored) {}
        event.getServer().halt(false);
    }

    /** Crusher recipes of every supported mod that is installed next to NTM NEXT. Drop Mekanism or Occultism into the mods folder to cover them. */
    private int checkCrusherRecipes() {
        int found = 0;
        for (String mod : List.of("hbm", "mekanism", "occultism")) {
            boolean installed = net.neoforged.fml.ModList.get().isLoaded(mod);
            for (String source : List.of("ore", "ingot")) {
                var id = DraconicNext.id("compat/" + mod + "/draconium_dust_from_" + source);
                boolean loaded = level.getServer().getRecipeManager()
                        .byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, id)).isPresent();
                if (loaded != installed) throw new AssertionError(id + " loaded: " + loaded + ", mod installed: " + installed);
                if (loaded) found++;
            }
        }
        for (var entry : java.util.Map.of("draconium_ore", 7, "nether_draconium_ore", 7, "end_draconium_ore", 7, "draconium_ingot", 1).entrySet()) {
            ItemStack dust = com.hbm.inventory.recipes.ShredderRecipes.getShredderResult(new ItemStack(DraconicNext.content().items.get(entry.getKey()).get()));
            if (!dust.is(DraconicNext.content().items.get("draconium_dust").get()) || dust.getCount() != entry.getValue()) {
                throw new AssertionError("Shredding " + entry.getKey() + " gave " + dust);
            }
        }
        return found;
    }

    private String run() {
        int crusherRecipes = checkCrusherRecipes();
        for (int x = -3; x <= 3; x++) for (int z = -2; z <= 3; z++) level.setChunkForced(x, z, true);
        List<String> failures = new ArrayList<>(), skipped = new ArrayList<>();
        int charged = 0, drained = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            MachineCaps caps = MachineCaps.declared(block);
            if (caps == null || (caps.declaredBits() & MachineCaps.FE) == 0 || (caps.declaredBits() & (MachineCaps.POWER_IN | MachineCaps.POWER_OUT)) == 0) continue;
            String name = BuiltInRegistries.BLOCK.getKey(block).getPath();
            for (boolean input : new boolean[] {false, true}) {
                if ((caps.declaredBits() & (input ? MachineCaps.POWER_OUT : MachineCaps.POWER_IN)) == 0) continue;
                try {
                    String skip = check(block, input);
                    if (skip != null) skipped.add(name + (input ? " (drain): " : " (charge): ") + skip);
                    else if (input) drained++;
                    else charged++;
                } catch (Throwable failure) {
                    failures.add(name + (input ? " (drain): " : " (charge): ") + failure);
                } finally { clear(); }
            }
        }
        String summary = crusherRecipes + " crusher recipes, " + charged + " machines charged, " + drained + " drained, skipped " + skipped;
        if (!failures.isEmpty()) throw new AssertionError(failures.size() + " failures, " + summary + System.lineSeparator() + String.join(System.lineSeparator(), failures));
        require(charged > 20 && drained > 3, "Too few machines were checked: " + summary);
        checkOrdinaryBlock();
        return summary;
    }

    /** Null when the machine passed, otherwise why it cannot be checked. */
    private String check(Block block, boolean input) {
        level.setBlockAndUpdate(CRYSTAL, WirelessContent.get().blocks.get("wireless_crystal_chaotic").get().defaultBlockState());
        var crystal = (WirelessCrystalBlockEntity) level.getBlockEntity(CRYSTAL);
        crystal.controller().setInputMode(input);
        if (block instanceof MultiblockCoreBlock core) core.placeAssembled(level, MACHINE, Direction.NORTH);
        else level.setBlockAndUpdate(MACHINE, block.defaultBlockState());
        BlockEntity machine = level.getBlockEntity(MACHINE);
        if (!(machine instanceof EnergyHandler power)) return "no energy block entity";
        if (input) sendingBattery(power);
        List<BlockPos> parts = parts();
        // Generators without a buffer report no capacity but still hold what they made this tick.
        if (input && power.getMaxPower() <= 0) power.setPower(100_000);
        long capacity = Math.max(power.getMaxPower(), power.getPower());
        if (capacity <= 0) {
            use(parts.getLast());
            return crystal.controller().receivers().size() == 1 ? "links, no capacity until configured" : "does not link until configured";
        }
        // Clicking any part links the machine, and clicking any other part unlinks it.
        BlockPos far = parts.getLast(), near = parts.getFirst();
        for (BlockPos part : List.of(far, near)) {
            use(part);
            require(crystal.controller().receivers().size() == 1, "clicking " + part.subtract(MACHINE) + " must link");
            transfer(crystal, power, input, capacity);
            use(part.equals(far) ? near : far);
            require(crystal.controller().receivers().isEmpty(), "clicking another part must unlink");
        }
        // Links saved by older builds point at the clicked block and face, which may expose no energy.
        crystal.controller().toggleReceiver(CrystalBlockEntity.grid(MACHINE), Direction.UP.get3DDataValue());
        transfer(crystal, power, input, capacity);
        require(crystal.controller().receivers().size() == 1, "an old link must stay a single link");
        // A removed machine is dropped after its grace period.
        clearMachine();
        for (int i = 0; i < 700; i++) tick(crystal);
        require(crystal.controller().receivers().isEmpty(), "a removed machine must be dropped");
        return null;
    }

    /** Batteries only take energy until their screen is set to send; every other machine is left as placed. */
    private static void sendingBattery(EnergyHandler power) {
        for (var method : power.getClass().getMethods()) {
            if (!method.getName().equals("setModes") || method.getParameterCount() != 2) continue;
            for (Object mode : method.getParameterTypes()[0].getEnumConstants()) {
                if (!mode.toString().equals("SEND")) continue;
                try { method.invoke(power, mode, mode); } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            }
        }
    }

    private void transfer(WirelessCrystalBlockEntity crystal, EnergyHandler power, boolean input, long capacity) {
        var store = crystal.energy();
        store.extract(Long.MAX_VALUE, false);
        for (int i = 0; i < 64 && store.amount() > 0; i++) store.extract(store.amount(), false);
        if (!input) for (int i = 0; i < 64 && store.insert(store.limits().capacity() - store.amount(), false) > 0; i++) ;
        power.setPower(input ? capacity : 0);
        // The FEnSU ignores absolute levels.
        if (input && power.getPower() == 0) power.transferPower(capacity / 4);
        long before = store.amount(), powerBefore = power.getPower();
        for (int i = 0; i < 80; i++) tick(crystal);
        long moved = input ? store.amount() - before : before - store.amount();
        long received = input ? powerBefore - power.getPower() : power.getPower() - powerBefore;
        require(moved > 0 && received > 0, "no energy moved: crystal " + moved + " FE, machine " + received + " HE of " + capacity
                + ", receivers " + crystal.controller().receivers());
        require(received == com.hbm.api.energymk2.EnergyConversion.heFromFe(moved), "energy not conserved: " + moved + " FE for " + received + " HE");
    }

    /** Only the crystal ticks, so machines do not consume or produce between the measurements. */
    private void tick(WirelessCrystalBlockEntity crystal) {
        ((net.minecraft.world.level.storage.ServerLevelData) level.getLevelData()).setGameTime(level.getGameTime() + 1);
        WirelessCrystalBlockEntity.serverTick(level, CRYSTAL, crystal.getBlockState(), crystal);
    }
    private void use(BlockPos pos) {
        player.gameMode.useItemOn(player, level, binder, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }
    /** Blocks of the placed machine, nearest to the core first. */
    private List<BlockPos> parts() {
        List<BlockPos> parts = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(MACHINE.offset(-EXTENT, -EXTENT, -EXTENT), MACHINE.offset(EXTENT, EXTENT, EXTENT))) {
            if (pos.equals(MACHINE) || MACHINE.equals(MultiblockSurface.coreOfAny(level, pos))) parts.add(pos.immutable());
        }
        parts.sort(java.util.Comparator.comparingDouble(pos -> pos.distSqr(MACHINE)));
        return parts;
    }
    private void clearMachine() {
        level.setBlockAndUpdate(MACHINE, Blocks.AIR.defaultBlockState());
        for (BlockPos pos : BlockPos.betweenClosed(MACHINE.offset(-EXTENT, -EXTENT, -EXTENT), MACHINE.offset(EXTENT, EXTENT, EXTENT))) {
            if (!level.getBlockState(pos).isAir()) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }
    private void clear() {
        clearMachine();
        level.setBlockAndUpdate(CRYSTAL, Blocks.AIR.defaultBlockState());
    }
    private void checkOrdinaryBlock() {
        level.setBlockAndUpdate(CRYSTAL, WirelessContent.get().blocks.get("wireless_crystal_chaotic").get().defaultBlockState());
        level.setBlockAndUpdate(MACHINE, Blocks.CHEST.defaultBlockState());
        use(MACHINE);
        require(((WirelessCrystalBlockEntity) level.getBlockEntity(CRYSTAL)).controller().receivers().isEmpty(), "a chest must not link");
        clear();
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
