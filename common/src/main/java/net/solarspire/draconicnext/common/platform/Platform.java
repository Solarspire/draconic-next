package net.solarspire.draconicnext.common.platform;

import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import java.util.function.Supplier;
import java.util.function.Consumer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.solarspire.draconicnext.api.energy.EnergyStore;

/** Registration timing belongs to the loader; definitions belong to shared Minecraft code. */
public interface Platform {
    /** Directory holding the shared configuration file. */
    java.nio.file.Path configDirectory();
    <T, S extends T> Supplier<S> register(ResourceKey<? extends Registry<T>> registry, Identifier id, Supplier<S> factory);
    void registerCreativeTab(Identifier id, Component title, Supplier<ItemStack> icon, Consumer<Consumer<ItemStack>> contents);
    /** Atomically exports from a DE store to a loaded neighboring native energy handler. */
    long pushEnergy(Level level, BlockPos target, Direction targetSide, EnergyStore source, long limit);
    /** Atomically imports into a DE store from a loaded neighboring native energy handler. */
    long pullEnergy(Level level, BlockPos source, Direction sourceSide, EnergyStore target, long limit);
    /** Whether a block face exposes native energy in either direction. Never loads chunks. */
    boolean hasEnergy(Level level, BlockPos pos, Direction side);
    /** Charges one item through the loader's transactional inventory context. */
    long pushItemEnergy(net.minecraft.world.Container inventory, int slot, EnergyStore source, long limit);
    long pullItemEnergy(net.minecraft.world.Container inventory, int slot, EnergyStore target, long limit);
    boolean canExtractItemEnergy(ItemStack stack);
    net.minecraft.server.level.ServerPlayer grinderPlayer(net.minecraft.server.level.ServerLevel level);
    /** Vanilla keeps the menu type constructor private; both loaders widen it. */
    <T extends net.minecraft.world.inventory.AbstractContainerMenu> net.minecraft.world.inventory.MenuType<T> createMenuType(
            java.util.function.BiFunction<Integer, net.minecraft.world.entity.player.Inventory, T> factory);
    /** Client only. The payload must be listed in {@link net.solarspire.draconicnext.common.network.DEPayloads}. */
    void sendToServer(net.minecraft.network.protocol.common.custom.CustomPacketPayload payload);
    void sendToPlayer(net.minecraft.server.level.ServerPlayer player, net.minecraft.network.protocol.common.custom.CustomPacketPayload payload);
}
