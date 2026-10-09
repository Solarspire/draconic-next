package net.solarspire.draconicnext.common.client;

import net.solarspire.draconicnext.common.client.machine.*;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Sheet;
import net.solarspire.draconicnext.common.client.ui.UiMenuScreen;
import net.solarspire.draconicnext.common.menu.MachineMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import java.util.ArrayList;
import java.util.List;

/** Screens of the {@link MachineMenu} kinds; {@link #create} picks the one for the menu. */
public abstract class MachineScreen extends UiMenuScreen<MachineMenu> {
    protected MachineScreen(MachineMenu menu, Inventory inventory, Component title, int width, int height) {
        super(menu, inventory, title, width, height);
    }
    public static MachineScreen create(MachineMenu menu, Inventory inventory, Component title) {
        return switch (menu.kind()) {
            case GENERATOR -> new GeneratorScreen(menu, inventory, title);
            case GRINDER -> new GrinderScreen(menu, inventory, title);
            case INFUSER -> new EnergyInfuserScreen(menu, inventory, title);
            case FUSION -> new FusionCraftingScreen(menu, inventory, title);
            case ENERGY_CORE -> new EnergyCoreScreen(menu, inventory, title);
            case FLUX_GATE, FLUID_GATE -> new FlowGateScreen(menu, inventory, title);
            case DISENCHANTER -> new DisenchanterScreen(menu, inventory, title);
        };
    }

    /** Machine buffer fill, 0..1. */
    protected float bufferFraction() {
        return menu.capacity() <= 0 ? 0 : (float) Math.clamp((double) menu.energy() / menu.capacity(), 0, 1);
    }
    /**
     * Draws the bottom part of a {@code w x h} texture region at (x, y) so that {@code fraction} of it shows: the usual
     * way a textured bar fills upward inside its well.
     */
    protected static void rise(GuiGraphicsExtractor g, Sheet sheet, int x, int y, int u, int v, int w, int h, float fraction) {
        int shown = Math.round(Math.clamp(fraction, 0F, 1F) * h);
        sheet.draw(g, x, y + h - shown, u, v + h - shown, w, shown);
    }
    /** "Energy Buffer" hover lines with the stored and maximum energy. */
    protected List<Component> bufferLines() {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("info.de.energyBuffer.txt"));
        lines.add(Component.literal(ChatFormatting.DARK_BLUE + Fmt.grouped(menu.energy()) + "/" + Fmt.grouped(menu.capacity())));
        return lines;
    }
}
