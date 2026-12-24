package net.solarspire.draconicnext.common.machines.client;

import net.solarspire.draconicnext.common.client.ClientRegistrar;
import net.solarspire.draconicnext.common.machines.DraconiumChestBlockEntity;
import net.solarspire.draconicnext.common.machines.MachinesContent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import java.util.List;

/** Screens, the information tablet hook, machine renderers, special item models and the Draconium chest colour tint. */
public final class MachinesClient {
    private static boolean tintRegistered;
    private MachinesClient() {}

    public static void register(ClientRegistrar registrar) {
        var content = MachinesContent.get();
        registrar.screen(content.chestMenu.get(), DraconiumChestScreen::new);
        registrar.screen(content.detectorMenu.get(), DetectorScreen::new);
        registrar.screen(content.celestialMenu.get(), CelestialScreen::new);
        MachinesContent.tabletOpener = () -> Minecraft.getInstance().gui.setScreen(new InfoTabletScreen());
        registrar.clientTick(MachinesClient::registerTint);
        registrar.clientTick(SpawnerRenderers::forgetOldLevels);
        registrar.blockEntityRenderer(content.chestEntity.get(), DraconiumChestRenderer::new);
        registrar.blockEntityRenderer(content.spawnerEntity.get(), SpawnerRenderers.Block::new);
        registrar.blockEntityRenderer(content.detectorEntity.get(), EntityDetectorRenderer::new);
        registrar.blockEntityRenderer(content.celestialEntity.get(), CelestialManipulatorRenderer::new);
        registrar.specialItemModel(DraconiumChestRenderer.ItemRenderer.TYPE, DraconiumChestRenderer.ItemRenderer.Unbaked.MAP_CODEC);
        registrar.specialItemModel(SpawnerRenderers.SpawnerItem.TYPE, SpawnerRenderers.SpawnerItem.Unbaked.MAP_CODEC);
        registrar.specialItemModel(SpawnerRenderers.SoulItem.TYPE, SpawnerRenderers.SoulItem.Unbaked.MAP_CODEC);
    }

    /** Block colours exist once the client is constructed; register the chest tint on the first client tick. */
    private static void registerTint() {
        if (tintRegistered) return;
        var colors = Minecraft.getInstance().getBlockColors();
        if (colors == null) return;
        tintRegistered = true;
        colors.register(List.of(new BlockTintSource() {
            @Override public int color(BlockState state) { return 0xFF000000 | DraconiumChestBlockEntity.DEFAULT_COLOUR; }
            @Override public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
                return 0xFF000000 | (level.getBlockEntity(pos) instanceof DraconiumChestBlockEntity chest ? chest.colour() : DraconiumChestBlockEntity.DEFAULT_COLOUR);
            }
        }), MachinesContent.get().chest.get());
    }
}
