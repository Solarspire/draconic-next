package net.solarspire.draconicnext.fabric;

import net.solarspire.draconicnext.api.machine.FlowGateController.Budget;
import net.solarspire.draconicnext.common.block.FlowGateBlockEntity;
import net.minecraft.core.Direction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import team.reborn.energy.api.EnergyStorage;

final class FabricFluxGate implements EnergyStorage {
    private final FlowGateBlockEntity gate;
    private final Direction side;
    FabricFluxGate(FlowGateBlockEntity gate, Direction side) { this.gate = gate; this.side = side; }
    private EnergyStorage target() { return EnergyStorage.SIDED.find(gate.getLevel(), gate.target(), gate.direction().getOpposite()); }
    public long getAmount() { return gate.forward(() -> { var target = target(); return target == null ? 0L : target.getAmount(); }, 0L); }
    public long getCapacity() { return gate.forward(() -> { var target = target(); return target == null ? 0L : target.getCapacity(); }, 0L); }
    public boolean supportsInsertion() { return side == gate.direction().getOpposite(); }
    public boolean supportsExtraction() { return false; }
    public long insert(long amount, TransactionContext transaction) {
        if (amount < 0) throw new IllegalArgumentException("Negative energy request");
        if (!supportsInsertion()) return 0;
        return gate.forward(() -> {
            var target = target(); if (target == null) return 0L;
            long offered = gate.available(amount, 1);
            FabricNativeJournals.gate(gate).capture(transaction);
            long accepted = target.insert(offered, transaction);
            if (accepted < 0 || accepted > offered) throw new IllegalStateException("Invalid forwarded energy transfer");
            gate.consume(accepted, 1); return accepted;
        }, 0L);
    }
    public long extract(long amount, TransactionContext transaction) { if (amount < 0) throw new IllegalArgumentException("Negative energy request"); return 0; }
}
