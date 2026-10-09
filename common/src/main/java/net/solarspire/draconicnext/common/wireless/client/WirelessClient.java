package net.solarspire.draconicnext.common.wireless.client;

import net.solarspire.draconicnext.common.client.ClientRegistrar;
import net.solarspire.draconicnext.common.client.render.energy.CrystalRenderer;
import net.solarspire.draconicnext.common.wireless.WirelessContent;

/**
 * Client hooks for wireless crystals: the shared crystal renderer draws the crystal, ring, beams, sparks and binder links;
 * the energy crystal GUI ({@link CrystalScreen}) serves relay, I/O and wireless crystals.
 */
public final class WirelessClient {
    private WirelessClient() {}
    public static void register(ClientRegistrar registrar) {
        registrar.blockEntityRenderer(WirelessContent.get().entity.get(), CrystalRenderer::new);
        registrar.screen(WirelessContent.get().menu.get(), CrystalScreen::new);
        registrar.clientTick(CrystalIdentifyEffect::tick);
    }
}
