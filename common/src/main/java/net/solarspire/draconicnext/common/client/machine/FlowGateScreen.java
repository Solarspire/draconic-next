package net.solarspire.draconicnext.common.client.machine;

import net.solarspire.draconicnext.api.machine.FlowGateController.Response;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.MachineScreen;
import net.solarspire.draconicnext.common.client.ui.Button;
import net.solarspire.draconicnext.common.client.ui.Chrome;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.TextInput;
import net.solarspire.draconicnext.common.menu.FlowSettingsPayload;
import net.solarspire.draconicnext.common.menu.MachineMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import java.util.Locale;

/**
 * Flux and fluid gates: a rate field with its Save button for full and for no redstone signal, the response curve
 * button and the current flow. The menu syncs the low rate as energy, the high rate as capacity, the signal as progress.
 */
public final class FlowGateScreen extends MachineScreen {
    /** One rate setting: its field, the value last seen from the server and the value to send. */
    private static final class Rate {
        TextInput field;
        long synced = -1, pending;
    }
    private final Rate high = new Rate(), low = new Rate();

    public FlowGateScreen(MachineMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, 197, 104); }

    @Override protected void init() {
        super.init();
        high.synced = low.synced = -1;
        rateRow(high, 26);
        rateRow(low, 54);
        addRenderableWidget(Button.vanilla(leftPos + 4, topPos + 73, imageWidth - 8, 14, "")
                .label(() -> curveLabel(curve()))
                .onPress(() -> send(Response.values()[(curve().ordinal() + 1) % Response.values().length])));
        refresh();
    }
    private void rateRow(Rate rate, int rowY) {
        rate.field = addRenderableWidget(new TextInput(leftPos + 4, topPos + rowY, imageWidth - 44, 16, true)
                .accept(FlowGateScreen::isRate).maxLength(19));
        addRenderableWidget(Button.vanilla(leftPos + imageWidth - 39, topPos + rowY, 35, 16, Fmt.tr("gui.button.save"))
                .onPress(() -> { rate.pending = parse(rate.field.getValue()); send(curve()); }));
    }
    private static boolean isRate(String text) {
        if (text.isEmpty()) return true;
        for (int i = 0; i < text.length(); i++) if (!Character.isDigit(text.charAt(i))) return false;
        try { Long.parseLong(text); return true; } catch (NumberFormatException tooLarge) { return false; }
    }
    private static long parse(String text) { return text.isEmpty() ? 0 : Long.parseLong(text); }
    private Response curve() {
        Response[] curves = Response.values();
        int index = menu.flowResponse();
        return index >= 0 && index < curves.length ? curves[index] : Response.SMOOTH;
    }
    private static String curveLabel(Response curve) {
        return Fmt.tr("gui.draconicnext.flow_gate.response") + ": " + Fmt.tr("gui.draconicnext.flow_gate.response." + curve.name().toLowerCase(Locale.ROOT));
    }
    /** Both rates travel together; the row not being saved keeps its synced value. */
    private void send(Response curve) {
        DraconicNext.platform().sendToServer(new FlowSettingsPayload(menu.containerId, low.pending, high.pending, curve.ordinal()));
    }

    @Override protected void refresh() {
        if (low.field == null) return;
        follow(low, menu.energy());
        follow(high, menu.capacity());
        for (Rate rate : new Rate[]{low, high}) if (!rate.field.isFocused() && rate.field.getValue().isEmpty()) rate.field.setValue("0");
    }
    /** A new server value replaces the field text; typing is left alone otherwise. */
    private static void follow(Rate rate, long value) {
        if (value == rate.synced) return;
        rate.synced = rate.pending = value;
        rate.field.setValue(Long.toString(value));
    }

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos, y = topPos, centre = x + imageWidth / 2;
        Chrome.panel(g, x, y, imageWidth, imageHeight);
        Paint.centred(g, title.getString(), centre, y + 4, Fmt.TITLE, true);
        Paint.text(g, Fmt.tr("gui.de.flowGateRSHigh.name"), x + 5, y + 16, 0xFF0000, false);
        Paint.text(g, Fmt.tr("gui.de.flowGateRSLow.name"), x + 5, y + 44, 0x660000, false);
        String unit = menu.kind() == MachineMenu.Kind.FLUID_GATE ? "mB/t" : "FE/t";
        String flow = Fmt.tr("gui.de.flowGateCurrentFlow.name") + ": " + Fmt.grouped(menu.flow()) + " " + unit
                + "  (" + Fmt.tr("gui.draconicnext.flow_gate.signal") + " " + menu.progress() + ")";
        Paint.centred(g, flow, centre, y + imageHeight - 12, 0x2C2C2C, false);
    }
}
