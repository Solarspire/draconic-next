package net.solarspire.draconicnext.common.world.scar;

import net.minecraft.commands.CommandPermissionLevels;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

/**
 * {@code /de_scar}: inspect and force-revert reactor blast scars in the executing dimension (game masters).
 * <ul>
 * <li>{@code list}: every scar, its phase, time left and revert progress.</li>
 * <li>{@code clear}: reverts the scars covering the executing position; {@code clear <radius>}: those whose blast origin is
 * within the radius.</li>
 * <li>{@code clear_all}: reverts every scar in the dimension.</li>
 * <li>{@code create <radius>}: scars the area around the executing position with the configured timeline (preview).</li>
 * </ul>
 * Reverting is the normal expiry path: loaded chunks revert on the next ticks, unloaded ones when they next load.
 */
public final class BlastScarCommand {
    private BlastScarCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("de_scar")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("list").executes(command -> list(command.getSource())))
                .then(Commands.literal("clear")
                        .executes(command -> clear(command.getSource(), -1))
                        .then(Commands.argument("radius", IntegerArgument.integer(0, 1_000_000))
                                .executes(command -> clear(command.getSource(), IntegerArgument.getInteger(command, "radius")))))
                .then(Commands.literal("clear_all").executes(command -> clearAll(command.getSource())))
                .then(Commands.literal("create")
                        .then(Commands.argument("radius", IntegerArgument.integer(BlastScars.MIN_RADIUS, BlastScar.MAX_RADIUS))
                                .executes(command -> create(command.getSource(), IntegerArgument.getInteger(command, "radius"))))));
    }

    private static int list(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        var data = BlastScarData.get(level);
        long now = level.getGameTime();
        if (data.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No blast scars in " + level.dimension().identifier()), false);
            return 0;
        }
        source.sendSuccess(() -> Component.literal(data.scars().size() + " blast scar(s) in " + level.dimension().identifier() + ", "
                + data.trackedCells() + "/" + BlastScarData.MAX_TRACKED_CELLS + " biome cells tracked").withStyle(ChatFormatting.GOLD), false);
        for (BlastScar scar : data.scars()) {
            var phase = scar.phase(now);
            String state = switch (phase) {
                case FIRE -> "burning for " + duration(scar.remaining(now)) + ", reverts in " + duration(scar.expiresAt() - now);
                case SCARRED -> "reverts in " + duration(scar.remaining(now));
                case EXPIRED -> "reverting, " + scar.trackedChunkCount() + " chunk(s) wait to load";
            };
            String applying = scar.applied() || phase == BlastScar.Phase.EXPIRED ? "" : ", spreading " + scar.cursor() + "/" + scar.chunkOrder().length + " chunks";
            String line = "#" + scar.id + " at " + scar.x + " " + scar.y + " " + scar.z + ", radius " + scar.radius + ": " + phase.name().toLowerCase()
                    + " (" + state + "), " + scar.cells() + " cells" + applying;
            source.sendSuccess(() -> Component.literal(line), false);
        }
        return data.scars().size();
    }
    private static int clear(CommandSourceStack source, int radius) {
        BlockPos pos = BlockPos.containing(source.getPosition());
        int count = BlastScars.expire(source.getLevel(), radius < 0
                ? scar -> scar.containsColumn(pos.getX() + 0.5, pos.getZ() + 0.5)
                : scar -> (long) (scar.x - pos.getX()) * (scar.x - pos.getX()) + (long) (scar.z - pos.getZ()) * (scar.z - pos.getZ()) <= (long) radius * radius);
        return reverted(source, count);
    }
    private static int clearAll(CommandSourceStack source) {
        return reverted(source, BlastScars.expire(source.getLevel(), scar -> true));
    }
    private static int reverted(CommandSourceStack source, int count) {
        if (count == 0) {
            source.sendFailure(Component.literal("No active blast scar matched"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Reverting " + count + " blast scar(s): loaded chunks now, unloaded chunks when they next load"), true);
        return count;
    }
    private static int create(CommandSourceStack source, int radius) {
        ServerLevel level = source.getLevel();
        var config = BlastScarConfig.current();
        var scar = BlastScars.create(level, BlockPos.containing(source.getPosition()), radius, level.getGameTime(), config.fireTicks(), Math.max(1, config.totalTicks()));
        if (scar == null) {
            source.sendFailure(Component.literal("No blast scar created (biome cell cap reached or the scar biome is missing)"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Created blast scar #" + scar.id + " with radius " + scar.radius + "; fire for " + duration(scar.fireTicks())
                + ", reverts after " + duration(scar.totalTicks())), true);
        return 1;
    }
    /** Game ticks as Minecraft days and hours (1 day = 24000 ticks). */
    static String duration(long ticks) {
        long days = ticks / 24_000, hours = ticks % 24_000 / 1_000, minutes = ticks % 1_000 * 60 / 1_000;
        return days > 0 ? days + "d " + hours + "h" : hours > 0 ? hours + "h " + minutes + "m" : minutes + "m (" + ticks + " ticks)";
    }
}
