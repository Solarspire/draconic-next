package net.solarspire.draconicnext.neoforge.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ClientRegistrar;
import net.solarspire.draconicnext.common.client.DEClientSetup;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Registry values are unbound while mods are constructed, so client setup is recorded once, on the first
 * registration event after registries are populated, and each NeoForge event replays its own entries.
 */
@Mod(value = DraconicNext.MOD_ID, dist = Dist.CLIENT)
public final class DraconicNextNeoForgeClient {
    private static Recorded recorded;
    public DraconicNextNeoForgeClient(IEventBus bus) {
        bus.addListener((RegisterMenuScreensEvent event) -> recorded().screens.forEach(entry -> entry.accept(event)));
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) -> recorded().renderers.forEach(entry -> entry.accept(event)));
        bus.addListener((RegisterKeyMappingsEvent event) -> {
            recorded().categories.forEach(event::registerCategory);
            recorded().keys.forEach(event::register);
        });
        bus.addListener((net.neoforged.neoforge.client.event.RegisterSpecialModelRendererEvent event) -> recorded().specials.forEach(entry -> entry.accept(event)));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterRangeSelectItemModelPropertyEvent event) -> recorded().rangeProperties.forEach(entry -> entry.accept(event)));
        bus.addListener((net.neoforged.neoforge.client.event.AddClientReloadListenersEvent event) -> recorded().reloads.forEach(entry -> entry.accept(event)));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent event) -> recorded().pipelines.forEach(event::registerPipeline));
        bus.addListener((FMLClientSetupEvent event) -> recorded());
        bus.addListener((net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent event) -> event.registerSpriteSet(
                DraconicNext.content().customParticle.get(), net.solarspire.draconicnext.common.client.CustomParticle::provider));
    }
    private static synchronized Recorded recorded() {
        if (recorded == null) {
            recorded = new Recorded();
            DEClientSetup.register(recorded);
        }
        return recorded;
    }
    private static final class Recorded implements ClientRegistrar {
        final List<Consumer<RegisterMenuScreensEvent>> screens = new ArrayList<>();
        final List<Consumer<EntityRenderersEvent.RegisterRenderers>> renderers = new ArrayList<>();
        final List<KeyMapping> keys = new ArrayList<>();
        final List<KeyMapping.Category> categories = new ArrayList<>();
        final List<Consumer<net.neoforged.neoforge.client.event.RegisterSpecialModelRendererEvent>> specials = new ArrayList<>();
        final List<Consumer<net.neoforged.neoforge.client.event.RegisterRangeSelectItemModelPropertyEvent>> rangeProperties = new ArrayList<>();
        final List<Consumer<net.neoforged.neoforge.client.event.AddClientReloadListenersEvent>> reloads = new ArrayList<>();
        final List<com.mojang.renderpearl.api.pipeline.RenderPipeline> pipelines = new ArrayList<>();
        // Pipeline owners may hand over a pipeline twice (DEShaders lists every translucent pipeline and its OIT phases).
        @Override public void renderPipeline(com.mojang.renderpearl.api.pipeline.RenderPipeline pipeline) { if (!pipelines.contains(pipeline)) pipelines.add(pipeline); }
        @Override public void keyCategory(KeyMapping.Category category) { categories.add(category); }
        @Override public void specialItemModel(net.minecraft.resources.Identifier id,
                com.mojang.serialization.MapCodec<? extends net.minecraft.client.renderer.special.SpecialModelRenderer.Unbaked<?>> codec) {
            specials.add(event -> event.register(id, codec));
        }
        @Override public void rangeSelectProperty(net.minecraft.resources.Identifier id,
                com.mojang.serialization.MapCodec<? extends net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty> codec) {
            rangeProperties.add(event -> event.register(id, codec));
        }
        @Override public void reloadListener(net.minecraft.resources.Identifier id, net.minecraft.server.packs.resources.ResourceManagerReloadListener listener) {
            reloads.add(event -> event.addListener(id, listener));
        }
        @Override public <M extends AbstractContainerMenu, S extends Screen & MenuAccess<M>> void screen(MenuType<M> type, ScreenFactory<M, S> factory) {
            screens.add(event -> event.register(type, factory::create));
        }
        @Override public <T extends BlockEntity, S extends BlockEntityRenderState> void blockEntityRenderer(BlockEntityType<T> type, BlockEntityRendererProvider<T, S> provider) {
            renderers.add(event -> event.registerBlockEntityRenderer(type, provider));
        }
        @Override public <T extends Entity> void entityRenderer(EntityType<T> type, EntityRendererProvider<T> provider) {
            renderers.add(event -> event.registerEntityRenderer(type, provider));
        }
        @Override public void keyMapping(KeyMapping mapping) { keys.add(mapping); }
        @Override public void clientTickStart(Runnable task) { NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre event) -> task.run()); }
        @Override public void clientTick(Runnable task) { NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> task.run()); }
    }
}
