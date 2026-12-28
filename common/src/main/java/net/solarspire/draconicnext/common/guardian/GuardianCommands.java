package net.solarspire.draconicnext.common.guardian;

import net.minecraft.commands.CommandPermissionLevels;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import java.util.List;

/**
 * Guardian fight commands, op level 3:
 * {@code /de_guardian [pos]} arms a fight at a position and {@code /de_killguardian} runs the nearest guardian's
 * death sequence credited to the sender.
 */
public final class GuardianCommands {
    private static final int SEARCH_RANGE = 512;

    private GuardianCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context) {
        dispatcher.register(Commands.literal("de_guardian")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ADMINS))
                .executes(ctx -> createFight(ctx.getSource(), BlockPos.containing(ctx.getSource().getPosition())))
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(ctx -> createFight(ctx.getSource(), BlockPosArgument.getBlockPos(ctx, "pos")))));
        dispatcher.register(Commands.literal("de_killguardian")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ADMINS))
                .executes(ctx -> killGuardian(ctx.getSource())));
    }

    private static int createFight(CommandSourceStack source, BlockPos origin) {
        ServerLevel level = source.getLevel();
        GuardianFightManager existing = GuardianFights.findNear(level, origin, GuardianFights.SAME_ISLAND_RANGE);
        if (existing != null) {
            source.sendFailure(Component.translatable("command.draconicnext.guardian.exists", existing.origin().toShortString()));
            return 0;
        }
        GuardianFightManager manager = GuardianFights.create(level, origin);
        source.sendSuccess(() -> Component.translatable("command.draconicnext.guardian.armed", manager.origin().toShortString(),
                DraconicGuardian.rules().summonTriggerRadius()), true);
        return 1;
    }

    private static int killGuardian(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel level = source.getLevel();
        List<DraconicGuardian> guardians = level.getEntitiesOfClass(DraconicGuardian.class, new AABB(player.blockPosition()).inflate(SEARCH_RANGE));
        if (guardians.isEmpty()) {
            source.sendFailure(Component.translatable("command.draconicnext.guardian.none", SEARCH_RANGE));
            return 0;
        }
        DraconicGuardian guardian = guardians.getFirst();
        // Drop the crystals and shield first, otherwise the fight refuses the damage.
        GuardianFightManager manager = guardian.fight();
        if (manager != null) {
            for (GuardianCrystal crystal : manager.crystals()) {
                crystal.setPermanentlyInvulnerable(false);
                crystal.killCrystal();
            }
        }
        guardian.setShieldPower(0);
        guardian.beginDeathSequence(player);
        source.sendSuccess(() -> Component.translatable("command.draconicnext.guardian.killed", player.getName(),
                GuardianFights.data(level).guardiansKilled()), true);
        return 1;
    }
}
