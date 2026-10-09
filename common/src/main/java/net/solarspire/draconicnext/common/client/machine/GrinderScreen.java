package net.solarspire.draconicnext.common.client.machine;

import net.solarspire.draconicnext.common.client.MachineScreen;
import net.solarspire.draconicnext.common.client.ui.Eased;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Hint;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.Sheet;
import net.solarspire.draconicnext.common.menu.MachineMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Grinder: power bar and title; the bar's hover adds the strike cost and the last sweep's kills. */
public final class GrinderScreen extends MachineScreen {
    private static final Sheet ART = Sheet.gui("grinder");
    private final Eased power = Eased.bar();

    public GrinderScreen(MachineMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, 176, 162); }

    @Override protected void init() {
        super.init();
        hints.add(new Hint(leftPos + 68, topPos + 10, 12, 40, () -> {
            var lines = bufferLines();
            lines.add(Component.translatable("gui.draconicnext.grinder.strikeCost", Fmt.grouped(menu.grinderStrikeCost())).withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("gui.draconicnext.grinder.lastSweep", menu.grinderLastKills()).withStyle(ChatFormatting.GRAY));
            return lines;
        }).delay(0));
    }

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        ART.draw(g, leftPos, topPos, 0, 0, imageWidth, imageHeight);
        rise(g, ART, leftPos + 68, topPos + 12, imageWidth, 0, 12, 40, power.follow(bufferFraction()));
        Paint.centred(g, title.getString(), leftPos + imageWidth / 2 + 2, topPos, Fmt.TITLE, true);
    }
}
