package net.solarspire.draconicnext.verification;

import net.solarspire.draconicnext.common.block.DislocatorPedestalBlockEntity;
import net.solarspire.draconicnext.common.client.DislocatorPedestalRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.*;

/** Native rendering and interaction checks shared by both development-only client harnesses. */
public final class UtilityClientChecks {
    public static boolean flowReady(Minecraft client, boolean fluid, boolean applied) {
        return client.gui.screen() instanceof net.solarspire.draconicnext.common.client.MachineScreen screen
                && screen.getMenu().kind() == (fluid ? net.solarspire.draconicnext.common.menu.MachineMenu.Kind.FLUID_GATE : net.solarspire.draconicnext.common.menu.MachineMenu.Kind.FLUX_GATE)
                && screen.getMenu().energy() == (applied ? 1234 : 9_000_000_000L)
                && screen.getMenu().capacity() == (applied ? 9_000_000_001L : Long.MAX_VALUE);
    }
    public static void applyFlow(Minecraft client) {
        // Flow gate screen: high field + Save, then low field + Save (each save sends both values).
        var screen = (net.solarspire.draconicnext.common.client.MachineScreen) client.gui.screen();
        var fields = screen.children().stream().filter(child -> child instanceof net.minecraft.client.gui.components.EditBox)
                .map(child -> (net.minecraft.client.gui.components.EditBox) child).toList();
        var saves = screen.children().stream().filter(child -> child instanceof net.solarspire.draconicnext.common.client.ui.Button button && button.label().equals("Save"))
                .map(child -> (net.solarspire.draconicnext.common.client.ui.Button) child).toList();
        fields.get(0).setValue("9000000001"); fields.get(1).setValue("1234");
        saves.get(0).press(); saves.get(1).press();
    }
    private static final BlockPos PEDESTAL = new BlockPos(0, 219, 3);
    public static boolean pedestalReady(Minecraft client) {
        return client.player.getMainHandItem().isEmpty() && client.level.getBlockEntity(PEDESTAL) instanceof DislocatorPedestalBlockEntity pedestal
                && !pedestal.getItem(0).isEmpty();
    }
    public static void inspectPedestal(Minecraft client) {
        for (String track : net.solarspire.draconicnext.common.DEContent.GUARDIAN_TRACKS) {
            var sound = client.getSoundManager().getSoundEvent(net.solarspire.draconicnext.common.DraconicNext.id("guardian_" + track));
            if (sound == null || !sound.getSound(net.minecraft.util.RandomSource.create()).shouldStream())
                throw new AssertionError("Guardian record must resolve a streamed native sound: " + track);
        }
        var pedestal = (DislocatorPedestalBlockEntity) client.level.getBlockEntity(PEDESTAL);
        var state = client.getBlockEntityRenderDispatcher().tryExtractRenderState(pedestal, 0, null, false);
        if (!(state instanceof DislocatorPedestalRenderer.State display) || display.item.isEmpty())
            throw new AssertionError("Pedestal must extract a native item render state from synchronized inventory");
        client.player.setYRot(0); client.player.setXRot(27);
    }
    public static void usePedestal(Minecraft client) {
        client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(PEDESTAL), Direction.NORTH, PEDESTAL, false));
    }
    public static boolean pedestalTravelled(Minecraft client) {
        return Math.abs(client.player.getX() - 10.5) < .01 && client.player.getHealth() == PortWorldChecks.DISLOCATOR_HEALTH;
    }
    public static boolean disenchanterReady(Minecraft client) {
        return client.gui.screen() instanceof net.solarspire.draconicnext.common.client.MachineScreen screen
                && screen.getMenu().kind() == net.solarspire.draconicnext.common.menu.MachineMenu.Kind.DISENCHANTER
                && !screen.getMenu().getSlot(0).getItem().getEnchantments().isEmpty() && client.player.experienceLevel == 30;
    }
    public static void extractEnchantment(Minecraft client) {
        // Extract opens the enchantment list; picking an entry extracts it.
        var screen = (net.solarspire.draconicnext.common.client.machine.DisenchanterScreen) client.gui.screen();
        screen.openSelector();
        screen.selectOption(0);
    }
    public static boolean disenchanterExtracted(Minecraft client) {
        return client.gui.screen() instanceof net.solarspire.draconicnext.common.client.MachineScreen screen
                && screen.getMenu().kind() == net.solarspire.draconicnext.common.menu.MachineMenu.Kind.DISENCHANTER
                && screen.getMenu().getSlot(2).getItem().is(net.minecraft.world.item.Items.ENCHANTED_BOOK)
                && screen.getMenu().getSlot(0).getItem().getEnchantments().isEmpty() && client.player.experienceLevel < 30; // exact cost: playerDisenchanterPassed
    }
}
