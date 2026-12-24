package net.solarspire.draconicnext.common.integration.jade;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.CreativeEnergyBlockEntity;
import net.solarspire.draconicnext.common.block.CrystalBlockEntity;
import net.solarspire.draconicnext.common.block.EnergyCoreBlockEntity;
import net.solarspire.draconicnext.common.block.EnergyInfuserBlockEntity;
import net.solarspire.draconicnext.common.block.EnergyPylonBlockEntity;
import net.solarspire.draconicnext.common.block.FusionInjectorBlockEntity;
import net.solarspire.draconicnext.common.block.GeneratorBlockEntity;
import net.solarspire.draconicnext.common.block.GrinderBlockEntity;
import net.solarspire.draconicnext.common.machines.CelestialManipulatorBlockEntity;
import net.solarspire.draconicnext.common.machines.DraconiumChestBlockEntity;
import net.solarspire.draconicnext.common.machines.EntityDetectorBlockEntity;
import net.solarspire.draconicnext.common.reactor.ReactorComponentBlockEntity;
import net.solarspire.draconicnext.common.wireless.WirelessCrystalBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import java.util.List;

/**
 * Optional Jade integration, loaded only when Jade is installed (NeoForge annotation scan, Fabric entrypoint
 * {@code jade}); nothing else references it. Every tooltip provider in {@link JadeProviders} reads its values on the
 * server and {@link JadeTooltip} shows them on the client, so it gets its own toggle in Jade's plugin settings. Energy shows as Jade's
 * standard energy bar through {@link JadeEnergy} on both loaders (replacing NeoForge's generic capability bar). The
 * energy core shell ({@code energy_core_part}) is hidden: looking at it shows no Jade tooltip at all.
 */
@WailaPlugin
public final class DEJadePlugin implements IWailaPlugin {
    /** Block entities whose energy store shows as Jade's energy bar. */
    static final List<Class<?>> ENERGY = List.of(GeneratorBlockEntity.class, GrinderBlockEntity.class, EnergyInfuserBlockEntity.class,
            EnergyCoreBlockEntity.class, EnergyPylonBlockEntity.class, FusionInjectorBlockEntity.class, CrystalBlockEntity.class,
            WirelessCrystalBlockEntity.class, DraconiumChestBlockEntity.class, CelestialManipulatorBlockEntity.class,
            EntityDetectorBlockEntity.class, CreativeEnergyBlockEntity.class,
            // Reactor parts expose the field and reservoir; their tooltip already shows both, so the bar is suppressed.
            ReactorComponentBlockEntity.class);

    /** The energy core shell: invisible structure blocks Jade should not name at all. */
    static final ResourceKey<Block> HIDDEN = ResourceKey.create(Registries.BLOCK, DraconicNext.id("energy_core_part"));

    @Override public void register(IWailaCommonRegistration registration) {
        registration.blockOperations().hide(HIDDEN);
        for (var provider : JadeProviders.ALL) {
            for (Class<?> target : provider.serverTargets()) registration.registerBlockDataProvider(provider, target);
        }
        for (Class<?> target : ENERGY) registration.registerEnergyStorage(JadeEnergy.INSTANCE, target);
    }

    @Override public void registerClient(IWailaClientRegistration registration) {
        for (var provider : JadeProviders.ALL) {
            var tooltip = new JadeTooltip(provider);
            for (var block : provider.blocks()) registration.registerBlockComponent(tooltip, block);
        }
        registration.registerEnergyStorageClient(JadeEnergy.Client.INSTANCE);
    }
}
