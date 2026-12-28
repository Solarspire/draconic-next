package net.solarspire.draconicnext.neoforge.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ClientRegistrar;
import net.solarspire.draconicnext.common.client.DEClientSetup;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.client.particle.ParticleResources;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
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
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.RegisterEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Registry values are unbound while mods are constructed, so client setup is recorded once, on the first
 * registration event after registries are populated, and each NeoForge event replays its own entries.
 */
@Mod(value = DraconicNext.MOD_ID, dist = Dist.CLIENT)
public final class DraconicNextNeoForgeClient {
    private static Recorded recorded;
    public DraconicNextNeoForgeClient(IEventBus bus) {
        // Client registries come after the common ones, so everything the recorded setup refers to is bound by then.
        bus.addListener((RegisterEvent event) -> {
            event.register(ClientRegistries.MENU_SCREEN, helper -> recorded().screens.forEach(helper::register));
            event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, helper -> recorded().blockEntityRenderers.forEach(helper::register));
            event.register(ClientRegistries.ENTITY_RENDERER, helper -> recorded().entityRenderers.forEach(helper::register));
            event.register(ClientRegistries.PARTICLE_PROVIDER, helper -> {
                var type = DraconicNext.content().customParticle.get();
                helper.register(BuiltInRegistries.PARTICLE_TYPE.getKey(type),
                        ParticleResources.instantiateSpriteParticleRegistration(type, net.solarspire.draconicnext.common.client.CustomParticle::provider));
            });
            event.register(ClientRegistries.SPECIAL_MODEL_RENDERER_TYPE, helper -> recorded().specials.forEach(helper::register));
            event.register(ClientRegistries.RANGE_SELECT_ITEM_MODEL_PROPERTY_TYPE, helper -> recorded().rangeProperties.forEach(helper::register));
        });
        bus.addListener((RegisterKeyMappingsEvent event) -> {
            recorded().categories.forEach(event::registerCategory);
            recorded().keys.forEach(event::register);
        });
        bus.addListener((net.neoforged.neoforge.client.event.AddClientReloadListenersEvent event) -> recorded().reloads.forEach(entry -> entry.accept(event)));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent event) -> recorded().pipelines.forEach((pipeline, pass) -> event.registerStaticPipeline(pipeline, pass)));
        bus.addListener((FMLClientSetupEvent event) -> recorded());
    }
    private static synchronized Recorded recorded() {
        if (recorded == null) {
            recorded = new Recorded();
            DEClientSetup.register(recorded);
        }
        return recorded;
    }
    private static final class Recorded implements ClientRegistrar {
        final Map<Identifier, MenuScreens.ScreenConstructor<?, ?>> screens = new LinkedHashMap<>();
        final Map<Identifier, BlockEntityRendererProvider<?, ?>> blockEntityRenderers = new LinkedHashMap<>();
        final Map<Identifier, EntityRendererProvider<?>> entityRenderers = new LinkedHashMap<>();
        final Map<Identifier, MapCodec<? extends SpecialModelRenderer.Unbaked<?>>> specials = new LinkedHashMap<>();
        final Map<Identifier, MapCodec<? extends RangeSelectItemModelProperty>> rangeProperties = new LinkedHashMap<>();
        final List<KeyMapping> keys = new ArrayList<>();
        final List<KeyMapping.Category> categories = new ArrayList<>();
        final List<Consumer<net.neoforged.neoforge.client.event.AddClientReloadListenersEvent>> reloads = new ArrayList<>();
        final Map<RenderPipeline, RenderPassLayout.Subpass> pipelines = new LinkedHashMap<>();
        // Pipeline owners may hand over a pipeline twice (DEShaders registers every translucent pipeline too).
        @Override public void renderPipeline(RenderPipeline pipeline, RenderPassLayout.Subpass pass) { pipelines.putIfAbsent(pipeline, pass); }
        @Override public void keyCategory(KeyMapping.Category category) { categories.add(category); }
        @Override public void specialItemModel(net.minecraft.resources.Identifier id,
                com.mojang.serialization.MapCodec<? extends net.minecraft.client.renderer.special.SpecialModelRenderer.Unbaked<?>> codec) {
            specials.put(id, codec);
        }
        @Override public void rangeSelectProperty(net.minecraft.resources.Identifier id,
                com.mojang.serialization.MapCodec<? extends net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty> codec) {
            rangeProperties.put(id, codec);
        }
        @Override public void reloadListener(net.minecraft.resources.Identifier id, net.minecraft.server.packs.resources.ResourceManagerReloadListener listener) {
            reloads.add(event -> event.addListener(id, listener));
        }
        @Override public <M extends AbstractContainerMenu, S extends Screen & MenuAccess<M>> void screen(MenuType<M> type, ScreenFactory<M, S> factory) {
            MenuScreens.ScreenConstructor<M, S> constructor = factory::create;
            screens.put(BuiltInRegistries.MENU.getKey(type), constructor);
        }
        @Override public <T extends BlockEntity, S extends BlockEntityRenderState> void blockEntityRenderer(BlockEntityType<T> type, BlockEntityRendererProvider<T, S> provider) {
            blockEntityRenderers.put(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type), provider);
        }
        @Override public <T extends Entity> void entityRenderer(EntityType<T> type, EntityRendererProvider<T> provider) {
            entityRenderers.put(BuiltInRegistries.ENTITY_TYPE.getKey(type), provider);
        }
        @Override public void keyMapping(KeyMapping mapping) { keys.add(mapping); }
        @Override public void clientTickStart(Runnable task) { NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre event) -> task.run()); }
        @Override public void clientTick(Runnable task) { NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> task.run()); }
    }
}
