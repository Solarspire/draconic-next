package net.solarspire.draconicnext.fabric;

import net.solarspire.draconicnext.common.DraconicNext;
import team.reborn.energy.api.EnergyStorage;
import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

/** Loaded only when the optional energy API is installed. */
final class TeamRebornEnergyIntegration {
    private TeamRebornEnergyIntegration() {}
    private static <T extends net.minecraft.world.level.block.entity.BlockEntity & net.solarspire.draconicnext.common.block.EnergyOwner> void registerEndpoint(
            net.solarspire.draconicnext.common.block.EnergyEndpoints.Endpoint<T> endpoint) {
        EnergyStorage.SIDED.registerForBlockEntity((owner, side) -> endpoint.store().apply(owner, side) == null ? null
                : FabricEnergyAdapter.forBlock(owner, () -> endpoint.store().apply(owner, side)), endpoint.type().get());
    }
    static void register() {
        for (var endpoint : net.solarspire.draconicnext.common.block.EnergyEndpoints.ALL) registerEndpoint(endpoint);
        EnergyStorage.SIDED.registerForBlockEntity((gate, side) -> !gate.fluid() && (side == gate.direction() || side == gate.direction().getOpposite())
                ? new FabricFluxGate(gate, side) : null, DraconicNext.content().flowGateEntity.get());
        for (var item : DraconicNext.content().items.values()) {
            if (item.get() instanceof net.solarspire.draconicnext.common.item.EnergyItem) {
                EnergyStorage.ITEM.registerForItems((stack, context) -> new FabricItemEnergyAdapter(context), item.get());
            }
        }
        EnergyStorage.SIDED.registerForBlockEntity((owner, side) ->
                owner.externalEnergy(side) == null ? null : FabricEnergyAdapter.forBlock(owner, () -> owner.externalEnergy(side)), DraconicNext.content().relayEntity.get());
        EnergyStorage.SIDED.registerForBlockEntity((owner, side) -> owner.acceptsEnergy(side) ?
                FabricEnergyAdapter.forBlock(owner, owner::energy) : null, DraconicNext.content().fusionInjectorEntity.get());
        EnergyStorage.SIDED.registerForBlockEntity((owner, side) ->
                FabricEnergyAdapter.forBlock(owner, owner::energy), DraconicNext.content().generatorEntity.get());
        EnergyStorage.SIDED.registerForBlockEntity((owner, side) ->
                FabricEnergyAdapter.forBlock(owner, owner::energy), DraconicNext.content().infuserEntity.get());
        EnergyStorage.SIDED.registerForBlockEntity((owner, side) ->
                FabricEnergyAdapter.forBlock(owner, owner::inputEnergy), DraconicNext.content().grinderEntity.get());
        EnergyStorage.SIDED.registerForBlockEntity((owner, side) ->
                FabricEnergyAdapter.forBlock(owner, owner::energy), DraconicNext.content().pylonEntity.get());
        EnergyStorage.SIDED.registerForBlockEntity((owner, side) ->
                FabricEnergyAdapter.forBlock(owner, owner::energy), DraconicNext.content().creativeEnergyEntity.get());
    }
    static boolean present(Level level, BlockPos pos, Direction side) { return EnergyStorage.SIDED.find(level, pos, side) != null; }
    static long push(Level level, BlockPos pos, Direction side, EnergyStore source, long limit) {
        EnergyStorage target = EnergyStorage.SIDED.find(level, pos, side);
        if (target == null) return 0;
        long offered = source.extract(limit, true);
        if (offered == 0) return 0;
        var snapshot = source.snapshot();
        boolean committed = false;
        try (Transaction transaction = Transaction.openOuter()) {
            long accepted = target.insert(offered, transaction);
            if (accepted < 0 || accepted > offered || source.extract(accepted, false) != accepted) throw new IllegalStateException("Inconsistent native energy transfer");
            transaction.commit();
            committed = true;
            return accepted;
        } finally { if (!committed) source.restore(snapshot); }
    }
    static long pull(Level level, BlockPos pos, Direction side, EnergyStore target, long limit) {
        EnergyStorage source = EnergyStorage.SIDED.find(level, pos, side);
        if (source == null) return 0;
        long wanted = target.insert(limit, true);
        if (wanted == 0) return 0;
        var rollback = target.rollbackPoint();
        boolean committed = false;
        try (Transaction transaction = Transaction.openOuter()) {
            long extracted = source.extract(wanted, transaction);
            if (extracted < 0 || extracted > wanted || target.insert(extracted, false) != extracted) throw new IllegalStateException("Inconsistent native energy import");
            transaction.commit(); committed = true;
            return extracted;
        } finally { if (!committed) rollback.run(); }
    }
    static long pushItem(net.minecraft.world.Container inventory, int slot, EnergyStore source, long limit) {
        var context = net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext.ofSingleSlot(
                net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage.of(inventory, null).getSlot(slot));
        EnergyStorage target = context.find(EnergyStorage.ITEM);
        if (target == null) return 0;
        long offered = source.extract(limit, true);
        var snapshot = source.snapshot();
        boolean committed = false;
        try (Transaction transaction = Transaction.openOuter()) {
            long accepted = target.insert(offered, transaction);
            if (accepted < 0 || accepted > offered || source.extract(accepted, false) != accepted) throw new IllegalStateException("Inconsistent item energy transfer");
            transaction.commit(); committed = true;
            return accepted;
        } finally { if (!committed) source.restore(snapshot); }
    }
    static boolean canExtractItem(net.minecraft.world.item.ItemStack stack) {
        var context = net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext.ofSingleSlot(
                net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage.of(new net.minecraft.world.SimpleContainer(stack), null).getSlot(0));
        var storage = context.find(EnergyStorage.ITEM);
        return storage != null && storage.supportsExtraction();
    }
    static long pullItem(net.minecraft.world.Container inventory, int slot, EnergyStore target, long limit) {
        var context = net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext.ofSingleSlot(
                net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage.of(inventory, null).getSlot(slot));
        var source = context.find(EnergyStorage.ITEM);
        if (source == null) return 0;
        long wanted = target.insert(limit, true);
        var snapshot = target.snapshot(); boolean committed = false;
        try (Transaction transaction = Transaction.openOuter()) {
            long extracted = source.extract(wanted, transaction);
            if (extracted < 0 || extracted > wanted || target.insert(extracted, false) != extracted) throw new IllegalStateException("Inconsistent item discharge");
            transaction.commit(); committed = true; return extracted;
        } finally { if (!committed) target.restore(snapshot); }
    }
}
