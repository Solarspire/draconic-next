package net.solarspire.draconicnext.fabric;

import net.solarspire.draconicnext.api.machine.FlowGateController.Budget;
import net.solarspire.draconicnext.common.block.FlowGateBlockEntity;
import net.minecraft.core.Direction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.fabricmc.fabric.api.transfer.v1.storage.*;
import net.fabricmc.fabric.api.transfer.v1.fluid.*;
import java.util.*;

final class FabricFluidGate implements Storage<FluidVariant> {
    private final FlowGateBlockEntity gate;
    private final Direction side;
    private static final int SCALE = (int) (FluidConstants.BUCKET / 1000);
    FabricFluidGate(FlowGateBlockEntity gate, Direction side) { this.gate = gate; this.side = side; }
    private Storage<FluidVariant> target() { return FluidStorage.SIDED.find(gate.getLevel(), gate.target(), gate.direction().getOpposite()); }
    public boolean supportsInsertion() { return side == gate.direction().getOpposite(); }
    public boolean supportsExtraction() { return false; }
    public long insert(FluidVariant resource, long amount, TransactionContext transaction) {
        if (amount < 0) throw new IllegalArgumentException("Negative fluid request");
        if (!supportsInsertion() || resource.isBlank()) return 0;
        return gate.forward(() -> {
            var target = target(); if (target == null) return 0L;
            long offered = gate.available(amount, SCALE);
            FabricNativeJournals.gate(gate).capture(transaction);
            long accepted = target.insert(resource, offered, transaction);
            if (accepted < 0 || accepted > offered) throw new IllegalStateException("Invalid forwarded fluid transfer");
            gate.consume(accepted, SCALE); return accepted;
        }, 0L);
    }
    public long extract(FluidVariant resource, long amount, TransactionContext transaction) { if (amount < 0) throw new IllegalArgumentException("Negative fluid request"); return 0; }
    public Iterator<StorageView<FluidVariant>> iterator() { return Collections.emptyIterator(); }
}
