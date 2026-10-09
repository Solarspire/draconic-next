package net.solarspire.draconicnext.common.world.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ClientRegistrar;

/** Client hooks of the world family: the floating dragon heart. */
public final class WorldClient {
    private WorldClient() {}
    public static void register(ClientRegistrar registrar) {
        registrar.entityRenderer(DraconicNext.content().world.heartEntity.get(), DragonHeartRenderer::new);
    }
}
