package net.solarspire.draconicnext.common.reactor.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ClientRegistrar;
import net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity;

public final class ReactorClient {
    private ReactorClient() {}
    public static void register(ClientRegistrar registrar) {
        var reactor = DraconicNext.content().reactor;
        registrar.screen(reactor.menu.get(), ReactorScreen::new);
        registrar.blockEntityRenderer(reactor.coreEntity.get(), ReactorCoreRenderer::new);
        registrar.blockEntityRenderer(reactor.componentEntity.get(), ReactorComponentRenderer::new);
        registrar.specialItemModel(ReactorItemRenderer.TYPE, ReactorItemRenderer.Unbaked.MAP_CODEC);
        registrar.clientTick(ReactorFlash::tick);
        registrar.clientTick(ReactorCollapse::tick);
        registrar.clientTick(ReactorClientEffects::forgetOldLevels);
        ReactorCoreBlockEntity.clientEffects = ReactorClientEffects::tick;
    }
}
