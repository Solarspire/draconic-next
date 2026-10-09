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
import java.util.List;

/** Generator: fuel well, burn flame, power bar, buffer and combustion hover text. */
public final class GeneratorScreen extends MachineScreen {
    private static final Sheet ART = Sheet.gui("generator");
    /** Texture regions below the panel: fuel well, flame well, empty-slot ghost; bar art in the column right of it. */
    private static final int PANEL_W = 176, PANEL_H = 162;
    private final Eased power = Eased.bar(), burn = Eased.bar();

    public GeneratorScreen(MachineMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, PANEL_W, PANEL_H); }

    @Override protected void init() {
        super.init();
        hints.add(new Hint(leftPos + 83, topPos + 10, 12, 40, this::bufferLines).delay(0));
        hints.add(new Hint(leftPos + 97, topPos + 34, 18, 18, () -> List.of(
                Component.translatable("gui.draconicnext.generator.heat", menu.generatorHeat() / 10),
                Component.translatable("gui.draconicnext.generator.output", Fmt.grouped(menu.generatorOutput())).withStyle(ChatFormatting.GRAY))).delay(0));
    }

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos, y = topPos;
        ART.draw(g, x, y, 0, 0, PANEL_W, PANEL_H);
        ART.draw(g, x + 63, y + 34, 0, PANEL_H, 18, 18);
        ART.draw(g, x + 97, y + 34, 18, PANEL_H, 18, 18);
        if (menu.getSlot(0).getItem().isEmpty()) ART.draw(g, x + 63, y + 34, 36, PANEL_H, 18, 18);
        rise(g, ART, x + 83, y + 11, PANEL_W, 0, 12, 40, power.follow(bufferFraction()));
        // The flame burns down over the 13px of its body; its 5px base always shows.
        float fuel = Math.clamp(menu.progress() / 1000F, 0F, 1F);
        rise(g, ART, x + 100, y + 37, PANEL_W, 40, 18, 18, (5 + 13 * burn.follow(fuel)) / 18F);
        Paint.text(g, title.getString(), x + 64, y, Fmt.TITLE, true);
    }
}
