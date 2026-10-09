package net.solarspire.draconicnext.common.client.render;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.ClientEffectHooks;
import net.solarspire.draconicnext.common.block.EnergyInfuserBlockEntity;
import net.solarspire.draconicnext.common.block.FusionCoreBlockEntity;
import net.solarspire.draconicnext.common.client.ClientRegistrar;
import net.solarspire.draconicnext.common.machines.CelestialManipulatorBlockEntity;
import net.solarspire.draconicnext.common.machines.client.CelestialManipulatorRenderer;

/**
 * Client hooks for base-content renderers (fusion core and injectors, energy infuser, disenchanter); called from
 * {@link net.solarspire.draconicnext.common.client.DEClientSetup}. Also installs the client effect ticker used by
 * the fusion core, infuser and celestial manipulator block entities.
 */
public final class MachineRenderClient {
    private MachineRenderClient() {}
    public static void register(ClientRegistrar registrar) {
        var content = DraconicNext.content();
        registrar.blockEntityRenderer(content.fusionCoreEntity.get(), FusionCoreRenderer::new);
        registrar.blockEntityRenderer(content.fusionInjectorEntity.get(), FusionInjectorRenderer::new);
        FusionShaders.register(registrar);
        registrar.blockEntityRenderer(content.infuserEntity.get(), EnergyInfuserRenderer::new);
        registrar.blockEntityRenderer(content.disenchanterEntity.get(), DisenchanterRenderer::new);
        ClientEffectHooks.install(blockEntity -> {
            if (blockEntity instanceof FusionCoreBlockEntity core) FusionCraftingEffects.tick(core);
            else if (blockEntity instanceof EnergyInfuserBlockEntity infuser) EnergyInfuserRenderer.tick(infuser);
            else if (blockEntity instanceof CelestialManipulatorBlockEntity manipulator) CelestialManipulatorRenderer.tick(manipulator);
        });
    }
}
