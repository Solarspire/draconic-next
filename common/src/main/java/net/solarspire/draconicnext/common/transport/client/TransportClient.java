package net.solarspire.draconicnext.common.transport.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ClientRegistrar;
import net.solarspire.draconicnext.common.transport.AdvancedDislocatorItem;
import net.solarspire.draconicnext.common.transport.AdvancedDislocatorPayload;
import net.solarspire.draconicnext.common.transport.BoundLinkCache;
import net.solarspire.draconicnext.common.transport.BoundLinkQueryPayload;
import net.solarspire.draconicnext.common.transport.PlaceItemPayload;
import net.solarspire.draconicnext.common.transport.TransportContent;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Transport client hooks: advanced dislocator screen and sneak-scroll selection, the place-item key, placed item and
 * ender energy manipulator renderers, and bound-link tooltip queries.
 */
public final class TransportClient {
    public static final KeyMapping PLACE_ITEM = new KeyMapping("key.draconicnext.placeItem", InputConstants.KEY_P, net.solarspire.draconicnext.common.client.DEClientSetup.KEYS);
    private TransportClient() {}

    public static void register(ClientRegistrar registrar) {
        var content = TransportContent.get();
        AdvancedDislocatorItem.openScreen = TransportClient::openAdvancedScreen;
        BoundLinkCache.requester = id -> DraconicNext.platform().sendToServer(new BoundLinkQueryPayload(id));
        registrar.keyMapping(PLACE_ITEM);
        registrar.clientTickStart(TransportClient::placeItem);
        registrar.blockEntityRenderer(content.placedItemEntity.get(), PlacedItemRenderer::new);
        registrar.entityRenderer(content.manipulatorEntity.get(), EnderEnergyManipulatorRenderer::new);
        registrar.specialItemModel(EnderEnergyManipulatorItemRenderer.TYPE, EnderEnergyManipulatorItemRenderer.Unbaked.MAP_CODEC);
    }
    private static void openAdvancedScreen() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && !AdvancedDislocatorItem.held(minecraft.player).isEmpty()) minecraft.gui.setScreen(new AdvancedDislocatorScreen());
    }
    /**
     * The default key is also Minecraft's key for its Social Interactions screen, which on a server would open first and swallow the
     * press. With an item in hand and a block in view the press places the item and that screen stays closed; otherwise the
     * press is left to Minecraft.
     */
    private static void placeItem() {
        Minecraft minecraft = Minecraft.getInstance();
        while (PLACE_ITEM.consumeClick()) {
            var player = minecraft.player;
            if (player == null || player.isSpectator() || minecraft.gui.screen() != null || player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()
                    || !(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) continue;
            if (minecraft.options.keySocialInteractions.same(PLACE_ITEM)) minecraft.options.keySocialInteractions.consumeClick();
            DraconicNext.platform().sendToServer(PlaceItemPayload.INSTANCE);
        }
    }
    /**
     * Sneak + wheel with an advanced dislocator in the main hand steps through destinations instead of the hotbar.
     * Called from the mouse scroll mixin; returns whether the scroll was consumed.
     */
    public static boolean scroll(double amount) {
        Minecraft minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        if (amount == 0 || player == null || player.isSpectator() || minecraft.gui.screen() != null || !player.isShiftKeyDown()
                || !(player.getMainHandItem().getItem() instanceof AdvancedDislocatorItem)) return false;
        // Wheel up steps back through the list, wheel down forward; both wrap at the ends.
        DraconicNext.platform().sendToServer(AdvancedDislocatorPayload.of(AdvancedDislocatorPayload.Action.CYCLE, 0, amount > 0 ? -1 : 1));
        return true;
    }
}
