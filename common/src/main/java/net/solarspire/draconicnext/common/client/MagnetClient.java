package net.solarspire.draconicnext.common.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.item.MagnetTogglePayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;

/** Magnet toggle key (unbound by default). */
final class MagnetClient {
    static final KeyMapping TOGGLE = new KeyMapping("key.draconicnext.toggleDislocator", InputConstants.UNKNOWN.getValue(), DEClientSetup.KEYS);
    private MagnetClient() {}
    static void register(ClientRegistrar registrar) {
        registrar.keyMapping(TOGGLE);
        registrar.clientTick(() -> { while (TOGGLE.consumeClick()) DraconicNext.platform().sendToServer(new MagnetTogglePayload()); });
    }
}
