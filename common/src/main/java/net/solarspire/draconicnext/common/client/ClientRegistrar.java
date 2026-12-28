package net.solarspire.draconicnext.common.client;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

/**
 * Loader-neutral client registration. Each loader implements this once; features list their client hooks in
 * {@link DEClientSetup} and never touch loader entrypoints. Loaders may call setup several times, ignoring
 * registrations that do not belong to the current loader event.
 */
public interface ClientRegistrar {
    @FunctionalInterface interface ScreenFactory<M extends AbstractContainerMenu, S extends Screen & MenuAccess<M>> {
        S create(M menu, Inventory inventory, Component title);
    }
    <M extends AbstractContainerMenu, S extends Screen & MenuAccess<M>> void screen(MenuType<M> type, ScreenFactory<M, S> factory);
    <T extends BlockEntity, S extends BlockEntityRenderState> void blockEntityRenderer(BlockEntityType<T> type, BlockEntityRendererProvider<T, S> provider);
    <T extends Entity> void entityRenderer(EntityType<T> type, EntityRendererProvider<T> provider);
    void keyMapping(KeyMapping mapping);
    /** Runs at the start of each client tick, before Minecraft acts on its own keys. */
    void clientTickStart(Runnable task);
    /** Runs at the end of each client tick. */
    void clientTick(Runnable task);
    /** Adds a Controls section; create mappings with this category. */
    void keyCategory(KeyMapping.Category category);
    /** Item model type usable as {@code "type"} inside {@code minecraft:special} item models. */
    void specialItemModel(net.minecraft.resources.Identifier id,
            com.mojang.serialization.MapCodec<? extends net.minecraft.client.renderer.special.SpecialModelRenderer.Unbaked<?>> codec);
    /** Numeric item model property usable as {@code "property"} inside {@code minecraft:range_dispatch} item models. */
    void rangeSelectProperty(net.minecraft.resources.Identifier id,
            com.mojang.serialization.MapCodec<? extends net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty> codec);
    /** Runs whenever client resources reload. */
    void reloadListener(net.minecraft.resources.Identifier id, net.minecraft.server.packs.resources.ResourceManagerReloadListener listener);
    /**
     * Custom render pipeline and the kind of render pass it draws in. Pipelines compile lazily on first use everywhere; loaders that can register them
     * (NeoForge) do so, which precompiles and validates them together with the vanilla shaders on resource reload.
     */
    default void renderPipeline(com.mojang.blaze3d.pipeline.RenderPipeline pipeline, com.mojang.renderpearl.api.pipeline.RenderPassLayout.Subpass pass) {}
}
