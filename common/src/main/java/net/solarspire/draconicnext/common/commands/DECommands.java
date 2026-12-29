package net.solarspire.draconicnext.common.commands;

import net.minecraft.commands.CommandPermissionLevels;
import net.solarspire.draconicnext.api.tools.ToolUpgrade;
import net.solarspire.draconicnext.common.tools.UpgradableItem;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import java.util.Comparator;
import java.util.List;

/**
 * Server commands. Guardian commands ({@code de_kill_guardian},
 * {@code de_respawn_guardian}) belong to the guardian feature. Called from both loaders' command registration events.
 */
public final class DECommands {
    private static final SimpleCommandExceptionType NO_ITEM = new SimpleCommandExceptionType(Component.translatable("commands.draconicnext.upgrade.no_item"));
    private static final SimpleCommandExceptionType NOT_UPGRADABLE = new SimpleCommandExceptionType(Component.translatable("commands.draconicnext.upgrade.not_upgradable"));
    private static final SimpleCommandExceptionType INVALID_UPGRADE = new SimpleCommandExceptionType(Component.translatable("commands.draconicnext.upgrade.invalid"));

    private DECommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context) {
        // Chaos islands generate in the End, thousands of blocks apart; this reports the nearest crystal position.
        dispatcher.register(Commands.literal("de_island")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .executes(command -> island(command.getSource())));
        // Reactor blast scars: list, force-revert and preview (docs/next/explosion.md, section 8).
        net.solarspire.draconicnext.common.world.scar.BlastScarCommand.register(dispatcher);
        // Admin level. Custom fusion recipes are datapack JSON, so reloading them is a datapack reload.
        dispatcher.register(Commands.literal("de_reload_custom_fusion")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ADMINS))
                .executes(command -> reloadFusion(command.getSource())));
        // Lays out a fusion recipe with real items and saves it to the world's data pack.
        dispatcher.register(Commands.literal("de_fusion_builder")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ADMINS))
                .executes(command -> {
                    net.solarspire.draconicnext.common.menu.FusionBuilderMenu.open(command.getSource().getPlayerOrException());
                    return 1;
                }));
        // Owner-only: edits upgrade levels of the held upgradable item, within its tier cap but ignoring its upgrade capacity.
        dispatcher.register(Commands.literal("de_upgrade")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_OWNERS))
                .executes(command -> usage(command.getSource()))
                .then(Commands.literal("clear").executes(command -> clear(command.getSource())))
                .then(Commands.literal("list").executes(command -> list(command.getSource())))
                .then(Commands.argument("upgrade", StringArgument.word())
                        .suggests(SuggestionProviders.serverOnly((server, command, builder) -> {
                            try {
                                ItemStack stack = upgradable(command.getSource().entity() instanceof Player player ? player.getMainHandItem() : ItemStack.EMPTY);
                                return SuggestionContext.suggest(valid(stack).stream().map(ToolUpgrade::id), builder);
                            } catch (CommandSyntaxException e) {
                                return builder.buildFuture();
                            }
                        }))
                        .then(Commands.argument("level", IntegerArgument.integer(0, 15))
                                .executes(command -> set(command.getSource(), StringArgument.getString(command, "upgrade"),
                                        IntegerArgument.getInteger(command, "level"))))));
    }

    private static int island(CommandSourceStack source) {
        var origin = source.getPosition();
        var pos = net.solarspire.draconicnext.common.world.ChaosIslandHooks.nearestIsland(source.getLevel().getSeed(), (int) Math.floor(origin.x), (int) Math.floor(origin.z));
        if (pos == null) {
            source.sendFailure(Component.literal("No Chaos Island found near this position"));
            return 0;
        }
        String tp = "/execute in minecraft:the_end run tp @s " + pos.getX() + " " + (pos.getY() + 40) + " " + pos.getZ();
        source.sendSuccess(() -> Component.literal("Nearest Chaos Island crystal (End): " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " [click to teleport above]")
                .withStyle(style -> style.withClickEvent(new net.minecraft.network.chat.ClickEvent.SuggestCommand(tp))
                        .withColor(net.minecraft.ChatFormatting.LIGHT_PURPLE)), false);
        return 1;
    }

    private static int reloadFusion(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        source.sendSuccess(() -> Component.translatable("commands.draconicnext.reload_custom_fusion"), true);
        server.reloadResources(server.getPackRepository().getSelectedIds()).exceptionally(failure -> {
            source.sendFailure(Component.translatable("commands.draconicnext.reload_custom_fusion.failure"));
            return null;
        });
        return 1;
    }

    private static int usage(CommandSourceStack source) {
        for (String line : new String[]{"/de_upgrade clear", "/de_upgrade list", "/de_upgrade <upgrade> <level>"}) {
            source.sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }
    private static ItemStack upgradable(CommandSourceStack source) throws CommandSyntaxException {
        return upgradable(source.getPlayerOrException().getMainHandItem());
    }
    private static ItemStack upgradable(ItemStack stack) throws CommandSyntaxException {
        if (stack.isEmpty()) throw NO_ITEM.create();
        if (!(stack.getItem() instanceof UpgradableItem)) throw NOT_UPGRADABLE.create();
        return stack;
    }
    private static List<ToolUpgrade> valid(ItemStack stack) {
        return ((UpgradableItem) stack.getItem()).validUpgrades(stack).stream().sorted(Comparator.comparingInt(ToolUpgrade::ordinal)).toList();
    }
    private static int clear(CommandSourceStack source) throws CommandSyntaxException {
        ItemStack stack = upgradable(source);
        for (ToolUpgrade upgrade : ToolUpgrade.values()) UpgradableItem.setLevel(stack, upgrade, 0);
        return 1;
    }
    private static int list(CommandSourceStack source) throws CommandSyntaxException {
        ItemStack stack = upgradable(source);
        for (ToolUpgrade upgrade : valid(stack)) {
            source.sendSuccess(() -> Component.literal(upgrade.id() + " (" + UpgradableItem.level(stack, upgrade) + ")"), false);
        }
        return 1;
    }
    private static int set(CommandSourceStack source, String id, int level) throws CommandSyntaxException {
        ItemStack stack = upgradable(source);
        ToolUpgrade upgrade;
        try { upgrade = ToolUpgrade.byId(id); }
        catch (IllegalArgumentException e) { throw INVALID_UPGRADE.create(); }
        if (!valid(stack).contains(upgrade)) throw INVALID_UPGRADE.create();
        UpgradableItem.setLevel(stack, upgrade, Math.min(level, ((UpgradableItem) stack.getItem()).maxUpgradeLevel(stack, upgrade)));
        return 1;
    }
}
