package net.solarspire.draconicnext.fabric;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.platform.Platform;
import net.solarspire.draconicnext.api.CoreFactories;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.solarspire.draconicnext.api.energy.EnergyStore;
import java.util.function.Supplier;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.Registries;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.solarspire.draconicnext.common.block.EnergyOwner;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.world.level.levelgen.GenerationStep;

public final class DraconicNextFabric implements ModInitializer, Platform {
    public static final BlockApiLookup<EnergyStore, Direction> ENERGY = BlockApiLookup.get(
            DraconicNext.id("long_energy"), EnergyStore.class, Direction.class);

    @Override public java.nio.file.Path configDirectory() { return FabricLoader.getInstance().getConfigDir(); }
    @Override public void onInitialize() {
        DraconicNext.initialize(CoreFactories.load(), this);
        net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditions.register(ConfigCondition.TYPE);
        net.solarspire.draconicnext.fabric.world.FabricWorldgen.register();
        net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) ->
                net.solarspire.draconicnext.common.commands.DECommands.register(dispatcher, context));
        net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) ->
                net.solarspire.draconicnext.common.guardian.GuardianCommands.register(dispatcher, context));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_LEVEL_TICK.register(net.solarspire.draconicnext.common.guardian.GuardianFights::tick);
        net.solarspire.draconicnext.common.guardian.GuardianContent.get().registerAttributes(net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry::register);
        ENERGY.registerForBlockEntity((gate, side) -> !gate.fluid() && (side == gate.direction() || side == gate.direction().getOpposite())
                ? new FabricGateEnergyStore(gate, side) : null, DraconicNext.content().flowGateEntity.get());
        net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.SIDED.registerForBlockEntity((gate, side) -> gate.fluid() && side == gate.direction().getOpposite()
                ? new FabricFluidGate(gate, side) : null, DraconicNext.content().flowGateEntity.get());
        for (var payload : net.solarspire.draconicnext.common.network.DEPayloads.SERVERBOUND) registerServerbound(payload);
        for (var payload : net.solarspire.draconicnext.common.network.DEPayloads.CLIENTBOUND) registerClientboundType(payload);
        // 26.2 clients get no full recipes; fusion recipes travel in their own payload for recipe viewers.
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS.register((player, joined) ->
                net.solarspire.draconicnext.common.recipe.FusionRecipesPayload.send(player));
        net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            var stack = player.getItemInHand(hand);
            if (!(stack.getItem() instanceof net.solarspire.draconicnext.common.item.DislocatorItem item)) return net.minecraft.world.InteractionResult.PASS;
            if (player instanceof net.minecraft.server.level.ServerPlayer user && player.mayBuild() && world.mayInteract(player, entity.blockPosition())) {
                item.teleport(stack, user, entity, hand, true);
            }
            return net.minecraft.world.InteractionResult.SUCCESS;
        });
        ENERGY.registerForBlockEntity((owner, side) -> owner.externalEnergy(side), DraconicNext.content().relayEntity.get());
        ENERGY.registerForBlockEntity((owner, side) -> owner.acceptsEnergy(side) ? owner.energy() : null, DraconicNext.content().fusionInjectorEntity.get());
        ENERGY.registerForBlockEntity((owner, side) -> owner.energy(), DraconicNext.content().generatorEntity.get());
        ENERGY.registerForBlockEntity((owner, side) -> owner.energy(), DraconicNext.content().infuserEntity.get());
        ENERGY.registerForBlockEntity((owner, side) -> owner.inputEnergy(), DraconicNext.content().grinderEntity.get());
        ENERGY.registerForBlockEntity((owner, side) -> owner.energy(), DraconicNext.content().pylonEntity.get());
        ENERGY.registerForBlockEntity((owner, side) -> owner.energy(), DraconicNext.content().creativeEnergyEntity.get());
        for (var endpoint : net.solarspire.draconicnext.common.block.EnergyEndpoints.ALL) registerEndpoint(endpoint);
        // Reactor stabilizers are the reactor's item port: awakened draconium in, chaos fragments out.
        net.fabricmc.fabric.api.transfer.v1.item.ItemStorage.SIDED.registerForBlockEntity((component, side) -> component.injector() ? null
                : net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage.of(component, side), DraconicNext.content().reactor.componentEntity.get());
        // Draconium chest storage slots, on every face, for pipes and hoppers. Furnace, capacitor and core slots stay GUI-only.
        net.fabricmc.fabric.api.transfer.v1.item.ItemStorage.SIDED.registerForBlockEntity((chest, side) -> net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage.of(chest,
                side == null ? net.minecraft.core.Direction.UP : side), net.solarspire.draconicnext.common.machines.MachinesContent.get().chestEntity.get());
        // Fusion injectors take and give their item through any face (pipes, Modular Routers), except while the craft is sealed.
        net.fabricmc.fabric.api.transfer.v1.item.ItemStorage.SIDED.registerForBlockEntity((injector, side) -> net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage.of(injector,
                side == null ? net.minecraft.core.Direction.UP : side), DraconicNext.content().fusionInjectorEntity.get());
        // Fusion core: catalyst in, result out, through any face (pipes, Modular Routers). Sealed while fusing.
        net.fabricmc.fabric.api.transfer.v1.item.ItemStorage.SIDED.registerForBlockEntity((core, side) -> net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage.of(core,
                side == null ? net.minecraft.core.Direction.UP : side), DraconicNext.content().fusionCoreEntity.get());
        if (FabricLoader.getInstance().isModLoaded("team_reborn_energy")) TeamRebornEnergyIntegration.register();
        if (FabricLoader.getInstance().isModLoaded("computercraft")) ComputerCraftIntegration.register();
        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.UNDERGROUND_ORES,
                ResourceKey.create(Registries.PLACED_FEATURE, DraconicNext.id("draconium_overworld")));
        BiomeModifications.addFeature(BiomeSelectors.foundInTheNether(), GenerationStep.Decoration.UNDERGROUND_ORES,
                ResourceKey.create(Registries.PLACED_FEATURE, DraconicNext.id("draconium_nether")));
        BiomeModifications.addFeature(BiomeSelectors.foundInTheEnd(), GenerationStep.Decoration.UNDERGROUND_ORES,
                ResourceKey.create(Registries.PLACED_FEATURE, DraconicNext.id("draconium_end")));
    }
    private static <T extends net.minecraft.network.protocol.common.custom.CustomPacketPayload> void registerServerbound(
            net.solarspire.draconicnext.common.network.DEPayloads.Serverbound<T> payload) {
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(payload.type(), payload.codec());
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(payload.type(),
                (value, context) -> context.server().execute(() -> payload.handler().accept(value, context.player())));
    }
    private static <T extends net.minecraft.network.protocol.common.custom.CustomPacketPayload> void registerClientboundType(
            net.solarspire.draconicnext.common.network.DEPayloads.Clientbound<T> payload) {
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(payload.type(), payload.codec());
    }
    private static <T extends net.minecraft.world.level.block.entity.BlockEntity & EnergyOwner> void registerEndpoint(
            net.solarspire.draconicnext.common.block.EnergyEndpoints.Endpoint<T> endpoint) {
        ENERGY.registerForBlockEntity((owner, side) -> endpoint.store().apply(owner, side), endpoint.type().get());
    }
    @Override public void sendToPlayer(net.minecraft.server.level.ServerPlayer player, net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, payload);
    }
    @Override @SuppressWarnings("unchecked")
    public <T, S extends T> Supplier<S> register(ResourceKey<? extends Registry<T>> key, Identifier id, Supplier<S> factory) {
        Registry<T> registry = (Registry<T>) BuiltInRegistries.REGISTRY.getValue(key.identifier());
        if (registry == null) throw new IllegalArgumentException("Unknown registry " + key);
        S registered = Registry.register(registry, id, factory.get());
        return () -> registered;
    }
    @Override public void registerCreativeTab(Identifier id, Component title, Supplier<ItemStack> icon, Consumer<Consumer<ItemStack>> contents) {
        register(Registries.CREATIVE_MODE_TAB, id, () -> FabricCreativeModeTab.builder().title(title).icon(icon)
                .displayItems((parameters, output) -> contents.accept(output::accept)).build());
    }
    @Override public long pushEnergy(Level level, BlockPos pos, Direction side, EnergyStore source, long limit) {
        if (limit < 0) throw new IllegalArgumentException("Negative transfer limit");
        if (limit == 0 || !level.hasChunkAt(pos)) return 0;
        if (FabricLoader.getInstance().isModLoaded("team_reborn_energy")) return TeamRebornEnergyIntegration.push(level, pos, side, source, limit);
        EnergyStore target = ENERGY.find(level, pos, side);
        if (target == null) return 0;
        long moved = DraconicNext.core().transferEnergy(source, target, limit);
        if (moved > 0 && level.getBlockEntity(pos) instanceof EnergyOwner owner) owner.setChanged();
        return moved;
    }
    @Override public long pullEnergy(Level level, BlockPos pos, Direction side, EnergyStore target, long limit) {
        if (limit < 0) throw new IllegalArgumentException("Negative transfer limit");
        if (limit == 0 || !level.hasChunkAt(pos)) return 0;
        if (FabricLoader.getInstance().isModLoaded("team_reborn_energy")) return TeamRebornEnergyIntegration.pull(level, pos, side, target, limit);
        EnergyStore source = ENERGY.find(level, pos, side);
        if (source == null) return 0;
        long moved = DraconicNext.core().transferEnergy(source, target, limit);
        if (moved > 0 && level.getBlockEntity(pos) instanceof EnergyOwner owner) owner.setChanged();
        return moved;
    }
    @Override public boolean hasEnergy(Level level, BlockPos pos, Direction side) {
        if (!level.hasChunkAt(pos)) return false;
        if (FabricLoader.getInstance().isModLoaded("team_reborn_energy")) return TeamRebornEnergyIntegration.present(level, pos, side);
        return ENERGY.find(level, pos, side) != null;
    }
    @Override public long pushItemEnergy(net.minecraft.world.Container inventory, int slot, EnergyStore source, long limit) {
        if (limit < 0) throw new IllegalArgumentException("Negative transfer limit");
        var stack = inventory.getItem(slot);
        if (stack.isEmpty() || limit == 0) return 0;
        if (FabricLoader.getInstance().isModLoaded("team_reborn_energy")) return TeamRebornEnergyIntegration.pushItem(inventory, slot, source, limit);
        if (!(stack.getItem() instanceof net.solarspire.draconicnext.common.item.EnergyItem capacitor)) return 0;
        long moved = DraconicNext.core().transferEnergy(source, capacitor.energy(stack), limit);
        if (moved > 0) inventory.setChanged();
        return moved;
    }
    @Override public net.minecraft.server.level.ServerPlayer grinderPlayer(net.minecraft.server.level.ServerLevel level) {
        return net.fabricmc.fabric.api.entity.FakePlayer.get(level,
                net.solarspire.draconicnext.common.block.GrinderBlockEntity.PROFILE);
    }
    @Override public boolean canExtractItemEnergy(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (FabricLoader.getInstance().isModLoaded("team_reborn_energy")) return TeamRebornEnergyIntegration.canExtractItem(stack);
        return stack.getItem() instanceof net.solarspire.draconicnext.common.item.EnergyItem;
    }
    @Override public long pullItemEnergy(net.minecraft.world.Container inventory, int slot, EnergyStore target, long limit) {
        if (limit < 0) throw new IllegalArgumentException("Negative transfer limit");
        var stack = inventory.getItem(slot);
        if (stack.isEmpty() || limit == 0) return 0;
        if (FabricLoader.getInstance().isModLoaded("team_reborn_energy")) return TeamRebornEnergyIntegration.pullItem(inventory, slot, target, limit);
        if (!(stack.getItem() instanceof net.solarspire.draconicnext.common.item.EnergyItem capacitor)) return 0;
        long moved = DraconicNext.core().transferEnergy(capacitor.energy(stack), target, limit);
        if (moved > 0) inventory.setChanged(); return moved;
    }
    @Override public <T extends net.minecraft.world.inventory.AbstractContainerMenu> net.minecraft.world.inventory.MenuType<T> createMenuType(
            java.util.function.BiFunction<Integer, net.minecraft.world.entity.player.Inventory, T> factory) {
        return new net.minecraft.world.inventory.MenuType<>(factory::apply, net.minecraft.world.flag.FeatureFlags.VANILLA_SET);
    }
    @Override public void sendToServer(net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(payload);
    }
}
