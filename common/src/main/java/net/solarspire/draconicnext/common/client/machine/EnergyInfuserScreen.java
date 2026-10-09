package net.solarspire.draconicnext.common.client.machine;

import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.MachineScreen;
import net.solarspire.draconicnext.common.client.ui.Eased;
import net.solarspire.draconicnext.common.client.ui.Fmt;
import net.solarspire.draconicnext.common.client.ui.Hint;
import net.solarspire.draconicnext.common.client.ui.Paint;
import net.solarspire.draconicnext.common.client.ui.Sheet;
import net.solarspire.draconicnext.common.item.EnergyItem;
import net.solarspire.draconicnext.common.menu.MachineMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import java.util.List;

/**
 * Energy infuser: internal and item charge bars and the infusion ring. The ring turns while there is work, faster as
 * the infuser spins up; while charging it glows and throws a short arc now and then.
 */
public final class EnergyInfuserScreen extends MachineScreen {
    private static final Sheet ART = Sheet.gui("energy_infuser");
    private static final int PANEL_W = 176, PANEL_H = 140, RING = 52;
    private final RandomSource random = RandomSource.create();
    private final Eased internal = Eased.bar(), item = Eased.bar();
    private float spin, lastSpin;
    /** Arc shown this tick: quarter (0-3) and shape (0-2), or -1 for none. */
    private int arcQuarter = -1, arcShape;
    private float glow = 1;

    public EnergyInfuserScreen(MachineMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, PANEL_W, PANEL_H); }

    private EnergyStore itemStore() {
        ItemStack stack = menu.getSlot(0).getItem();
        return stack.getItem() instanceof EnergyItem energyItem ? energyItem.detachedEnergy(stack) : null;
    }
    /** Work to do: the infuser runs or the item can take more. */
    private boolean working() {
        EnergyStore store = itemStore();
        return menu.active() || store != null && store.amount() < store.limits().capacity();
    }

    @Override protected void init() {
        super.init();
        hints.add(new Hint(leftPos + 48, topPos + 6, 9, 46, () -> List.of(Component.translatable("gui.de.internalStorage.txt"),
                Component.literal(ChatFormatting.DARK_BLUE + Fmt.grouped(menu.energy()) + "/" + Fmt.grouped(menu.capacity())),
                Component.translatable("gui.draconicnext.infuser.rate", Fmt.grouped(menu.infuserRate())).withStyle(ChatFormatting.GRAY))).delay(0));
        hints.add(new Hint(leftPos + 118, topPos + 6, 10, 46, () -> {
            EnergyStore store = itemStore();
            return store == null ? null : List.of(Component.translatable("gui.de.itemStorage.txt"),
                    Component.literal(ChatFormatting.DARK_BLUE + Fmt.grouped(store.amount()) + "/" + Fmt.grouped(store.limits().capacity())));
        }).delay(0).when(this::working));
    }

    @Override protected void refresh() {
        lastSpin = spin;
        if (working()) spin += 1F + 5F * menu.infuserSpin() / DraconicNext.core().machineRules().infuserMaxSpin();
        boolean charging = working() && menu.active();
        arcQuarter = charging && random.nextInt(4) == 0 ? random.nextInt(4) : -1;
        arcShape = random.nextInt(3);
        glow = 0.5F + random.nextFloat() * 0.5F;
    }

    @Override protected void paintBack(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos, y = topPos;
        ART.draw(g, x, y, 0, 0, PANEL_W, PANEL_H);
        if (menu.getSlot(0).getItem().isEmpty()) ART.draw(g, x + 63, y + 34, 36, PANEL_H, 18, 18);
        rise(g, ART, x + 49, y + 7, PANEL_W, 0, 8, 45, internal.follow(bufferFraction()));
        boolean working = working();
        EnergyStore store = itemStore();
        if (working && store != null) {
            long capacity = store.limits().capacity();
            rise(g, ART, x + 119, y + 7, PANEL_W, 0, 8, 45, item.follow(capacity <= 0 ? 0 : (float) ((double) store.amount() / capacity)));
        }
        if (!working) ART.draw(g, x + 79, y + 21, PANEL_W, 45, 18, 18);
        ring(g, x + 88, y + 30, working && menu.active(), lastSpin + (spin - lastSpin) * partialTick);
    }

    /** The ring centred on (cx, cy), turned by {@code degrees}; glow and arcs while charging. */
    private void ring(GuiGraphicsExtractor g, int cx, int cy, boolean charging, float degrees) {
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx, cy);
        pose.rotate((float) Math.toRadians(degrees));
        pose.translate(-RING / 2F, -RING / 2F);
        ART.draw(g, 0, 0, PANEL_W, 63, RING, RING);
        if (charging) {
            ART.draw(g, 0, 0, PANEL_W, 115, RING, RING);
            ART.draw(g, 0, 0, PANEL_W, 167, RING, RING, Paint.alpha(0xFFFFFF, glow));
            if (arcQuarter >= 0) {
                pose.translate(RING / 2F, RING / 2F);
                pose.rotate((float) (Math.PI / 2 * arcQuarter));
                pose.translate(-RING / 2F, -RING / 2F);
                switch (arcShape) {
                    case 0 -> ART.draw(g, 6, 19, 0, PANEL_H, 27, 15);
                    case 1 -> ART.draw(g, 6, 22, 0, 156, 25, 8);
                    default -> ART.draw(g, 6, 23, 0, 165, 23, 7);
                }
            }
        }
        pose.popMatrix();
    }
}
