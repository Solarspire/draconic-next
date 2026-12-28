package net.solarspire.draconicnext.fabric.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.client.ClientRegistrar;
import net.solarspire.draconicnext.common.client.DEClientSetup;
import net.solarspire.draconicnext.common.network.DEPayloads;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class DraconicNextFabricClient implements ClientModInitializer, ClientRegistrar {
    @Override public void onInitializeClient() {
        DEClientSetup.register(this);
        for (var payload : DEPayloads.CLIENTBOUND) registerClientbound(payload);
        net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry.getInstance().register(
                DraconicNext.content().customParticle.get(), net.solarspire.draconicnext.common.client.CustomParticle::provider);
    }
    private static <T extends CustomPacketPayload> void registerClientbound(DEPayloads.Clientbound<T> payload) {
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(payload.type(),
                (value, context) -> context.client().execute(() -> payload.handler().accept(value)));
    }
    @Override public <M extends AbstractContainerMenu, S extends Screen & MenuAccess<M>> void screen(MenuType<M> type, ScreenFactory<M, S> factory) {
        MenuScreens.ScreenConstructor<M, S> constructor = factory::create;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, BuiltInRegistries.MENU.getKey(type), constructor);
    }
    @Override public <T extends BlockEntity, S extends BlockEntityRenderState> void blockEntityRenderer(BlockEntityType<T> type, BlockEntityRendererProvider<T, S> provider) {
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type), provider);
    }
    @Override public <T extends Entity> void entityRenderer(EntityType<T> type, EntityRendererProvider<T> provider) {
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, BuiltInRegistries.ENTITY_TYPE.getKey(type), provider);
    }
    @Override public void keyMapping(KeyMapping mapping) { net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.registerKeyMapping(mapping); }
    @Override public void keyCategory(KeyMapping.Category category) { KeyMapping.Category.register(category.id()); }
    @Override public void specialItemModel(net.minecraft.resources.Identifier id,
            com.mojang.serialization.MapCodec<? extends net.minecraft.client.renderer.special.SpecialModelRenderer.Unbaked<?>> codec) {
        Registry.register(BuiltInClientRegistries.SPECIAL_MODEL_RENDERER_TYPE, id, codec);
    }
    @Override public void rangeSelectProperty(net.minecraft.resources.Identifier id,
            com.mojang.serialization.MapCodec<? extends net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty> codec) {
        Registry.register(BuiltInClientRegistries.RANGE_SELECT_ITEM_MODEL_PROPERTY_TYPE, id, codec);
    }
    @Override public void reloadListener(net.minecraft.resources.Identifier id, net.minecraft.server.packs.resources.ResourceManagerReloadListener listener) {
        net.fabricmc.fabric.api.resource.v1.ResourceLoader.get(net.minecraft.server.packs.PackType.CLIENT_RESOURCES).registerReloadListener(id, listener);
    }
    @Override public void clientTickStart(Runnable task) {
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.START_CLIENT_TICK.register(client -> task.run());
    }
    @Override public void clientTick(Runnable task) {
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> task.run());
    }
}
