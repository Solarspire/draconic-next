package net.solarspire.draconicnext.neoforge;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.platform.Platform;
import net.solarspire.draconicnext.api.CoreFactories;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.neoforged.neoforge.transfer.transaction.Transaction;

@Mod(DraconicNext.MOD_ID)
public final class DraconicNextNeoForge implements Platform {
    private final Map<ResourceKey<?>, DeferredRegister<?>> registers = new HashMap<>();
    private final IEventBus bus;

    public DraconicNextNeoForge(IEventBus bus) {
        this.bus = bus;
        NeoForgeNativeJournals.register(bus);
        DraconicNext.initialize(CoreFactories.load(), this);
        bus.addListener(this::registerCapabilities);
        if (net.neoforged.fml.ModList.get().isLoaded("hbm")) NtmNextMachines.register();
        if (net.neoforged.fml.ModList.get().isLoaded("curios")) {
            bus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent event) -> event.enqueueWork(CuriosIntegration::register));
        }
        register(net.neoforged.neoforge.registries.NeoForgeRegistries.Keys.CONDITION_CODECS, DraconicNext.id("config"), () -> ConfigCondition.CODEC);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent event) ->
                net.solarspire.draconicnext.common.commands.DECommands.register(event.getDispatcher(), event.getBuildContext()));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent event) ->
                net.solarspire.draconicnext.common.guardian.GuardianCommands.register(event.getDispatcher(), event.getBuildContext()));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) -> {
            if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel level) net.solarspire.draconicnext.common.guardian.GuardianFights.tick(level);
        });
        bus.addListener((net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent event) ->
                net.solarspire.draconicnext.common.guardian.GuardianContent.get().registerAttributes(event::put));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.AttackEntityEvent event) -> {
            var player = event.getEntity(); var stack = player.getMainHandItem();
            if (stack.getItem() instanceof net.solarspire.draconicnext.common.item.DislocatorItem item) {
                if (player instanceof net.minecraft.server.level.ServerPlayer user && player.mayBuild() && player.level().mayInteract(player, event.getTarget().blockPosition())) {
                    item.teleport(stack, user, event.getTarget(), net.minecraft.world.InteractionHand.MAIN_HAND, true);
                }
                event.setCanceled(true);
            }
        });
        // 26.2 clients get no full recipes; fusion recipes travel in their own payload for recipe viewers.
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.OnDatapackSyncEvent event) ->
                event.getRelevantPlayers().forEach(net.solarspire.draconicnext.common.recipe.FusionRecipesPayload::send));
        bus.addListener((net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent event) -> {
            var registrar = event.registrar("1");
            for (var payload : net.solarspire.draconicnext.common.network.DEPayloads.SERVERBOUND) registerServerbound(registrar, payload);
            for (var payload : net.solarspire.draconicnext.common.network.DEPayloads.CLIENTBOUND) registerClientbound(registrar, payload);
        });
    }
    @Override public java.nio.file.Path configDirectory() { return net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get(); }
    private static <T extends net.minecraft.network.protocol.common.custom.CustomPacketPayload> void registerServerbound(
            net.neoforged.neoforge.network.registration.PayloadRegistrar registrar, net.solarspire.draconicnext.common.network.DEPayloads.Serverbound<T> payload) {
        registrar.playToServer(payload.type(), payload.codec(), (value, context) ->
                context.enqueueWork(() -> payload.handler().accept(value, (net.minecraft.server.level.ServerPlayer) context.player())));
    }
    private static <T extends net.minecraft.network.protocol.common.custom.CustomPacketPayload> void registerClientbound(
            net.neoforged.neoforge.network.registration.PayloadRegistrar registrar, net.solarspire.draconicnext.common.network.DEPayloads.Clientbound<T> payload) {
        registrar.playToClient(payload.type(), payload.codec(), (value, context) -> context.enqueueWork(() -> payload.handler().accept(value)));
    }
    @Override public void sendToPlayer(net.minecraft.server.level.ServerPlayer player, net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, payload);
    }
    @Override @SuppressWarnings("unchecked")
    public <T, S extends T> Supplier<S> register(ResourceKey<? extends Registry<T>> key, Identifier id, Supplier<S> factory) {
        DeferredRegister<T> registry = (DeferredRegister<T>) registers.computeIfAbsent(key, ignored -> {
            DeferredRegister<T> created = DeferredRegister.create(key, DraconicNext.MOD_ID);
            created.register(bus);
            return created;
        });
        return registry.register(id.getPath(), factory);
    }
    private static <T extends net.minecraft.world.level.block.entity.BlockEntity & net.solarspire.draconicnext.common.block.EnergyOwner> void registerEndpoint(
            RegisterCapabilitiesEvent event, net.solarspire.draconicnext.common.block.EnergyEndpoints.Endpoint<T> endpoint) {
        event.registerBlockEntity(Capabilities.Energy.BLOCK, endpoint.type().get(), (owner, side) ->
                endpoint.store().apply(owner, side) == null ? null : NeoForgeEnergyAdapter.forBlock(owner, () -> endpoint.store().apply(owner, side)));
    }
    private void registerCapabilities(RegisterCapabilitiesEvent event) {
        if (net.neoforged.fml.ModList.get().isLoaded("computercraft")) ComputerCraftIntegration.register(event);
        for (var endpoint : net.solarspire.draconicnext.common.block.EnergyEndpoints.ALL) registerEndpoint(event, endpoint);
        event.registerBlockEntity(Capabilities.Energy.BLOCK, DraconicNext.content().flowGateEntity.get(), (gate, side) ->
                !gate.fluid() && (side == gate.direction() || side == gate.direction().getOpposite()) ? new NeoForgeFluxGate(gate, side) : null);
        event.registerBlockEntity(Capabilities.Fluid.BLOCK, DraconicNext.content().flowGateEntity.get(), (gate, side) ->
                gate.fluid() && side == gate.direction().getOpposite() ? new NeoForgeFluidGate(gate, side) : null);
        for (var item : DraconicNext.content().items.values()) {
            if (item.get() instanceof net.solarspire.draconicnext.common.item.EnergyItem) {
                event.registerItem(Capabilities.Energy.ITEM, (stack, access) -> new NeoForgeItemEnergyAdapter(access), item.get());
            }
        }
        event.registerBlockEntity(Capabilities.Energy.BLOCK, DraconicNext.content().relayEntity.get(),
                (owner, side) -> owner.externalEnergy(side) == null ? null : NeoForgeEnergyAdapter.forBlock(owner, () -> owner.externalEnergy(side)));
        event.registerBlockEntity(Capabilities.Energy.BLOCK, DraconicNext.content().fusionInjectorEntity.get(),
                (owner, side) -> owner.acceptsEnergy(side) ? NeoForgeEnergyAdapter.forBlock(owner, owner::energy) : null);
        event.registerBlockEntity(Capabilities.Energy.BLOCK, DraconicNext.content().generatorEntity.get(),
                (owner, side) -> NeoForgeEnergyAdapter.forBlock(owner, owner::energy));
        event.registerBlockEntity(Capabilities.Energy.BLOCK, DraconicNext.content().infuserEntity.get(),
                (owner, side) -> NeoForgeEnergyAdapter.forBlock(owner, owner::energy));
        event.registerBlockEntity(Capabilities.Energy.BLOCK, DraconicNext.content().grinderEntity.get(),
                (owner, side) -> NeoForgeEnergyAdapter.forBlock(owner, owner::inputEnergy));
        event.registerBlockEntity(Capabilities.Energy.BLOCK, DraconicNext.content().pylonEntity.get(),
                (owner, side) -> NeoForgeEnergyAdapter.forBlock(owner, owner::energy));
        event.registerBlockEntity(Capabilities.Energy.BLOCK, DraconicNext.content().creativeEnergyEntity.get(),
                (owner, side) -> NeoForgeEnergyAdapter.forBlock(owner, owner::energy));
        // Reactor stabilizers are the reactor's item port: awakened draconium in, chaos fragments out.
        event.registerBlockEntity(Capabilities.Item.BLOCK, DraconicNext.content().reactor.componentEntity.get(), (component, side) ->
                component.injector() ? null : side == null ? net.neoforged.neoforge.transfer.item.VanillaContainerWrapper.of(component)
                        : new net.neoforged.neoforge.transfer.item.WorldlyContainerWrapper(component, side));
        // Draconium chest storage slots, on every face, for pipes and hoppers. Furnace, capacitor and core slots stay GUI-only.
        event.registerBlockEntity(Capabilities.Item.BLOCK, net.solarspire.draconicnext.common.machines.MachinesContent.get().chestEntity.get(), (chest, side) ->
                new net.neoforged.neoforge.transfer.item.WorldlyContainerWrapper(chest, side == null ? net.minecraft.core.Direction.UP : side));
        // Fusion injectors take and give their item through any face (pipes, Modular Routers), except while the craft is sealed.
        event.registerBlockEntity(Capabilities.Item.BLOCK, DraconicNext.content().fusionInjectorEntity.get(), (injector, side) ->
                new net.neoforged.neoforge.transfer.item.WorldlyContainerWrapper(injector, side == null ? net.minecraft.core.Direction.UP : side));
        // Fusion core: catalyst in, result out, through any face (pipes, Modular Routers). Sealed while fusing.
        event.registerBlockEntity(Capabilities.Item.BLOCK, DraconicNext.content().fusionCoreEntity.get(), (core, side) ->
                new net.neoforged.neoforge.transfer.item.WorldlyContainerWrapper(core, side == null ? net.minecraft.core.Direction.UP : side));
    }
    /** The previous tab registered here; each new tab sorts right after it, so tabs keep their registration order. */
    private Identifier previousTab;
    @Override public void registerCreativeTab(Identifier id, Component title, Supplier<ItemStack> icon, Consumer<Consumer<ItemStack>> contents) {
        Identifier after = previousTab;
        previousTab = id;
        register(Registries.CREATIVE_MODE_TAB, id, () -> {
            var builder = CreativeModeTab.builder().title(title).icon(icon).displayItems((parameters, output) -> contents.accept(output::accept));
            if (after != null) builder.withTabsBefore(net.minecraft.resources.ResourceKey.create(Registries.CREATIVE_MODE_TAB, after));
            return builder.build();
        });
    }
    @Override public long pushEnergy(Level level, BlockPos targetPos, Direction side, EnergyStore source, long limit) {
        if (limit < 0) throw new IllegalArgumentException("Negative transfer limit");
        if (limit == 0 || !level.hasChunkAt(targetPos)) return 0;
        var target = level.getCapability(Capabilities.Energy.BLOCK, targetPos, side);
        if (target == null) return 0;
        int offered = (int) source.extract(Math.min(limit, Integer.MAX_VALUE), true);
        if (offered == 0) return 0;
        var snapshot = source.snapshot();
        boolean committed = false;
        try (Transaction transaction = Transaction.openRoot()) {
            int accepted = target.insert(offered, transaction);
            if (accepted < 0 || accepted > offered || source.extract(accepted, false) != accepted) throw new IllegalStateException("Inconsistent native energy transfer");
            transaction.commit();
            committed = true;
            return accepted;
        } finally { if (!committed) source.restore(snapshot); }
    }
    @Override public long pullEnergy(Level level, BlockPos sourcePos, Direction side, EnergyStore target, long limit) {
        if (limit < 0) throw new IllegalArgumentException("Negative transfer limit");
        if (limit == 0 || !level.hasChunkAt(sourcePos)) return 0;
        var source = level.getCapability(Capabilities.Energy.BLOCK, sourcePos, side);
        if (source == null) return 0;
        int wanted = (int) target.insert(Math.min(limit, Integer.MAX_VALUE), true);
        if (wanted == 0) return 0;
        var rollback = target.rollbackPoint();
        boolean committed = false;
        try (Transaction transaction = Transaction.openRoot()) {
            int extracted = source.extract(wanted, transaction);
            if (extracted < 0 || extracted > wanted || target.insert(extracted, false) != extracted) throw new IllegalStateException("Inconsistent native energy import");
            transaction.commit(); committed = true;
            return extracted;
        } finally { if (!committed) rollback.run(); }
    }
    @Override public boolean hasEnergy(Level level, BlockPos pos, Direction side) {
        return level.hasChunkAt(pos) && level.getCapability(Capabilities.Energy.BLOCK, pos, side) != null;
    }
    @Override public long pushItemEnergy(net.minecraft.world.Container inventory, int slot, EnergyStore source, long limit) {
        if (limit < 0) throw new IllegalArgumentException("Negative transfer limit");
        if (limit == 0 || inventory.getItem(slot).isEmpty()) return 0;
        var access = net.neoforged.neoforge.transfer.access.ItemAccess.forHandlerIndex(
                net.neoforged.neoforge.transfer.item.VanillaContainerWrapper.of(inventory), slot);
        var target = access.getCapability(Capabilities.Energy.ITEM);
        if (target == null) return 0;
        int offered = (int) source.extract(Math.min(limit, Integer.MAX_VALUE), true);
        var snapshot = source.snapshot();
        boolean committed = false;
        try (Transaction transaction = Transaction.openRoot()) {
            int accepted = target.insert(offered, transaction);
            if (accepted < 0 || accepted > offered || source.extract(accepted, false) != accepted) throw new IllegalStateException("Inconsistent item energy transfer");
            transaction.commit(); committed = true;
            return accepted;
        } finally { if (!committed) source.restore(snapshot); }
    }
    @Override public <T extends net.minecraft.world.inventory.AbstractContainerMenu> net.minecraft.world.inventory.MenuType<T> createMenuType(
            java.util.function.BiFunction<Integer, net.minecraft.world.entity.player.Inventory, T> factory) {
        return new net.minecraft.world.inventory.MenuType<>(factory::apply, net.minecraft.world.flag.FeatureFlags.VANILLA_SET);
    }
    @Override public net.minecraft.server.level.ServerPlayer grinderPlayer(net.minecraft.server.level.ServerLevel level) {
        return net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                net.solarspire.draconicnext.common.block.GrinderBlockEntity.PROFILE);
    }
    @Override public boolean canExtractItemEnergy(ItemStack stack) {
        return !stack.isEmpty() && net.neoforged.neoforge.transfer.access.ItemAccess.forStack(stack)
                .getCapability(Capabilities.Energy.ITEM) != null;
    }
    @Override public long pullItemEnergy(net.minecraft.world.Container inventory, int slot, EnergyStore target, long limit) {
        if (limit < 0) throw new IllegalArgumentException("Negative transfer limit");
        if (limit == 0 || inventory.getItem(slot).isEmpty()) return 0;
        var access = net.neoforged.neoforge.transfer.access.ItemAccess.forHandlerIndex(
                net.neoforged.neoforge.transfer.item.VanillaContainerWrapper.of(inventory), slot);
        var source = access.getCapability(Capabilities.Energy.ITEM);
        if (source == null) return 0;
        int wanted = (int) target.insert(Math.min(limit, Integer.MAX_VALUE), true);
        var snapshot = target.snapshot(); boolean committed = false;
        try (Transaction transaction = Transaction.openRoot()) {
            int extracted = source.extract(wanted, transaction);
            if (extracted < 0 || extracted > wanted || target.insert(extracted, false) != extracted) throw new IllegalStateException("Inconsistent item discharge");
            transaction.commit(); committed = true; return extracted;
        } finally { if (!committed) target.restore(snapshot); }
    }
    @Override public void sendToServer(net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(payload);
    }
}
