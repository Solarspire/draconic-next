package net.solarspire.draconicnext.common.client.render;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ClientRegistrar;
import net.solarspire.draconicnext.common.client.render.energy.CrystalRenderer;
import net.solarspire.draconicnext.common.client.render.energy.EnergyCoreBeams;
import net.solarspire.draconicnext.common.client.render.energy.EnergyCoreRenderer;
import net.solarspire.draconicnext.common.client.render.energy.EnergyCrystalItemRenderer;
import net.solarspire.draconicnext.common.client.render.energy.EnergyPylonRenderer;
import net.solarspire.draconicnext.common.client.render.energy.LargeStabilizerRenderer;

/**
 * Energy network visuals; called from {@link net.solarspire.draconicnext.common.client.DEClientSetup}.
 * Relay/direct crystals, the energy core (with stabilizer beams and build guide), formed large stabilizers, pylon
 * spheres and the {@code draconicnext:energy_crystal} item model type. Wireless crystals register in {@code WirelessClient}.
 */
public final class EnergyRenderClient {
    private EnergyRenderClient() {}
    public static void register(ClientRegistrar registrar) {
        var content = DraconicNext.content();
        registrar.blockEntityRenderer(content.relayEntity.get(), CrystalRenderer::new);
        registrar.blockEntityRenderer(content.energyCoreEntity.get(), EnergyCoreRenderer::new);
        EnergyCoreBeams.register(registrar);
        net.solarspire.draconicnext.common.client.render.gpu.RenderPath.register(registrar);
        registrar.blockEntityRenderer(content.pylonEntity.get(), EnergyPylonRenderer::new);
        registrar.blockEntityRenderer(content.stabilizerEntity.get(), LargeStabilizerRenderer::new);
        registrar.specialItemModel(EnergyCrystalItemRenderer.TYPE, EnergyCrystalItemRenderer.Unbaked.MAP_CODEC);
    }
}
