package net.solarspire.draconicnext.common.integration.jade;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/** Client half of a {@link JadeProviders.Provider}: shows the tag it synced. Same id, so one toggle covers both. */
record JadeTooltip(JadeProviders.Provider provider) implements IBlockComponentProvider {
    @Override public Identifier getUid() { return provider.getUid(); }
    @Override public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        CompoundTag tag = accessor.getServerData().getCompound(getUid().toString()).orElse(null);
        if (tag == null && !accessor.isServerConnected()) tag = provider.collect(accessor.getBlockEntity());
        if (tag != null) provider.show(tag, tooltip::add);
    }
}
