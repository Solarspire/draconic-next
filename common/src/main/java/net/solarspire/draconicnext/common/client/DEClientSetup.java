package net.solarspire.draconicnext.common.client;

import net.solarspire.draconicnext.common.DraconicNext;

/** The single list of client hooks. Feature families add one call here to their own client setup class. */
public final class DEClientSetup {
    /** The mod's own section in Controls. */
    public static final net.minecraft.client.KeyMapping.Category KEYS = new net.minecraft.client.KeyMapping.Category(DraconicNext.id("main"));
    private DEClientSetup() {}
    public static void register(ClientRegistrar registrar) {
        var content = DraconicNext.content();
        registrar.keyCategory(KEYS);
        net.solarspire.draconicnext.common.client.shader.DEShaders.register(registrar);
        registrar.specialItemModel(net.solarspire.draconicnext.common.client.obj.ObjItemRenderer.TYPE,
                net.solarspire.draconicnext.common.client.obj.ObjItemRenderer.Unbaked.MAP_CODEC);
        registrar.reloadListener(DraconicNext.id("obj_models"), resources -> net.solarspire.draconicnext.common.client.obj.ObjModels.clear());
        content.menus.values().forEach(type -> registrar.screen(type.get(), MachineScreen::create));
        registrar.screen(content.particleMenu.get(), ParticleScreen::new);
        registrar.screen(content.fusionBuilderMenu.get(), net.solarspire.draconicnext.common.client.machine.FusionBuilderScreen::new);
        registrar.blockEntityRenderer(content.pedestalEntity.get(), DislocatorPedestalRenderer::new);
        MagnetClient.register(registrar);
        net.solarspire.draconicnext.common.client.render.EnergyRenderClient.register(registrar);
        net.solarspire.draconicnext.common.client.render.MachineRenderClient.register(registrar);
        net.solarspire.draconicnext.common.reactor.client.ReactorClient.register(registrar);
        net.solarspire.draconicnext.common.wireless.client.WirelessClient.register(registrar);
        net.solarspire.draconicnext.common.tools.client.ToolsClient.register(registrar);
        net.solarspire.draconicnext.common.transport.client.TransportClient.register(registrar);
        net.solarspire.draconicnext.common.armor.client.ArmorClient.register(registrar);
        net.solarspire.draconicnext.common.machines.client.MachinesClient.register(registrar);
        net.solarspire.draconicnext.common.guardian.client.GuardianClient.register(registrar);
        net.solarspire.draconicnext.common.world.client.WorldClient.register(registrar);
    }
}
