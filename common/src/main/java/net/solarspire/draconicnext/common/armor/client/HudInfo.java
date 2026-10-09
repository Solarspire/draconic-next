package net.solarspire.draconicnext.common.armor.client;

import net.solarspire.draconicnext.api.crystal.CrystalController;
import net.solarspire.draconicnext.common.armor.BowShot;
import net.solarspire.draconicnext.common.armor.DraconicBowItem;
import net.solarspire.draconicnext.common.block.CrystalBlockEntity;
import net.solarspire.draconicnext.common.block.CrystalRelayBlock;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.tools.ConfigurableItem;
import net.solarspire.draconicnext.common.tools.CreativeExchangerItem;
import net.solarspire.draconicnext.common.tools.ToolItem;
import net.solarspire.draconicnext.common.tools.ToolsContent;
import net.solarspire.draconicnext.common.tools.client.ToolFields;
import net.solarspire.draconicnext.common.transport.AdvancedDislocatorItem;
import net.solarspire.draconicnext.common.wireless.WirelessCrystalBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import java.util.ArrayList;
import java.util.List;

/**
 * What the HUD info box says this tick: an energy crystal within five blocks under the crosshair wins; otherwise the
 * main-hand (then off-hand) tool, bow, creative exchanger or advanced dislocator. Empty when there is nothing to show.
 */
final class HudInfo {
    private HudInfo() {}
    private static final double REACH = 5;

    static List<String> lines(Player player) {
        List<String> lines = new ArrayList<>();
        if (player.pick(REACH, 0, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && crystal(player.level(), hit.getBlockPos(), lines)) return lines;
        ItemStack stack = player.getMainHandItem();
        if (!describes(stack)) stack = player.getOffhandItem();
        if (describes(stack)) item(stack, player, lines);
        return lines;
    }
    /** Placeholder text shown while the layout screen is open. */
    static List<String> placeholder() {
        return List.of(Fmt.tr("info.de.hudDisplayConfigTxt1.txt"), "", "", "", Fmt.tr("info.de.hudDisplayConfigTxt3.txt"));
    }

    private static boolean crystal(Level level, BlockPos pos, List<String> lines) {
        BlockState state = level.getBlockState(pos);
        BlockEntity blockEntity = level.getBlockEntity(pos);
        CrystalController controller;
        if (blockEntity instanceof CrystalBlockEntity crystal && state.getBlock() instanceof CrystalRelayBlock) controller = crystal.controller();
        else if (blockEntity instanceof WirelessCrystalBlockEntity wireless) controller = wireless.controller();
        else return false;
        long energy = controller.energy().amount(), capacity = controller.energy().limits().capacity();
        lines.add(Fmt.VALUE + state.getBlock().getName().getString());
        lines.add(ChatFormatting.BLUE + Fmt.tr("eNet.de.hudCharge.info") + ": " + Fmt.compact(energy) + " / " + Fmt.compact(capacity)
                + " RF [" + Fmt.decimal(capacity <= 0 ? 0 : (double) energy / capacity * 100, 2) + "%]");
        lines.add(ChatFormatting.GREEN + Fmt.tr("eNet.de.hudLinks.info") + ": " + controller.links().size() + " / " + controller.maxLinks());
        Boolean output = null;
        if (blockEntity instanceof WirelessCrystalBlockEntity wireless) {
            var wirelessController = wireless.controller();
            lines.add(ChatFormatting.GREEN + Fmt.tr("eNet.de.hudWirelessLinks.info") + ": " + wirelessController.receivers().size() + " / " + wirelessController.maxReceivers());
            output = !wirelessController.inputMode();
        } else if (state.getBlock() instanceof CrystalRelayBlock relay && relay.direct()) {
            output = state.getValue(CrystalRelayBlock.OUTPUT);
        }
        if (output != null) lines.add(Fmt.tr("eNet.de.IOOutput_" + output + ".info", (output ? ChatFormatting.GOLD : ChatFormatting.DARK_AQUA).toString()));
        return true;
    }

    private static boolean describes(ItemStack stack) {
        var item = stack.getItem();
        return item instanceof ToolItem || item instanceof DraconicBowItem || item instanceof CreativeExchangerItem || item instanceof AdvancedDislocatorItem;
    }
    private static void item(ItemStack stack, Player player, List<String> lines) {
        if (stack.getItem() instanceof AdvancedDislocatorItem) {
            var data = AdvancedDislocatorItem.data(stack);
            if (data.selectedEntry() != null) lines.add(data.selectedEntry().name());
            lines.add(Fmt.tr("info.teleporterInfFuel.txt") + " " + data.fuel());
            return;
        }
        var config = ConfigurableItem.config(stack);
        lines.add(ChatFormatting.DARK_PURPLE + config.name(config.selected()));
        if (stack.getItem() instanceof CreativeExchangerItem) {
            var block = stack.getOrDefault(ToolsContent.get().exchangerBlock.get(), Blocks.AIR.defaultBlockState()).getBlock();
            lines.add(block == Blocks.AIR ? ChatFormatting.DARK_RED + "Clear Mode" : ChatFormatting.GREEN + "Block: " + ChatFormatting.GOLD + block.getName().getString());
        }
        for (ToolFields.Row row : ToolFields.rows(stack)) {
            if (!row.opensFilter()) lines.add(Fmt.LABEL + ToolFields.name(row) + ": " + Fmt.VALUE + ToolFields.text(row, stack));
        }
        if (stack.getItem() instanceof DraconicBowItem) {
            BowShot shot = BowShot.of(stack);
            lines.add(Fmt.LABEL + Fmt.tr("gui.de.rfPerShot.txt") + ": " + Fmt.VALUE + Fmt.grouped(shot.energyCost()));
            lines.add(Fmt.LABEL + Fmt.tr("info.draconicnext.bow_draw") + ": " + Fmt.VALUE + Fmt.decimal(shot.drawTicks() / 20D, 2) + "s");
            String problem = shot.cantFire(stack, player);
            if (problem != null) lines.add(ChatFormatting.DARK_RED + Fmt.tr(problem));
        }
    }
}
