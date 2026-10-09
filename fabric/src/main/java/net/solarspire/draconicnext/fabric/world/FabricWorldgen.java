package net.solarspire.draconicnext.fabric.world;

import net.solarspire.draconicnext.common.world.WorldContent;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.world.level.levelgen.GenerationStep;

/** Fabric biome attachment for world-family features. Ender comets are a datapack structure set and need none. */
public final class FabricWorldgen {
    private FabricWorldgen() {}

    public static void register() {
        BiomeModifications.addFeature(BiomeSelectors.foundInTheEnd(), GenerationStep.Decoration.TOP_LAYER_MODIFICATION, WorldContent.CHAOS_ISLAND_PLACED);
    }
}
