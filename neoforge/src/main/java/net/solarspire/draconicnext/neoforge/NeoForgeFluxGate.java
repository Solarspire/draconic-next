package net.solarspire.draconicnext.neoforge;

import net.solarspire.draconicnext.api.machine.FlowGateController.Budget;
import net.solarspire.draconicnext.common.block.FlowGateBlockEntity;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.*;

final class NeoForgeFluxGate implements EnergyHandler {
    private final FlowGateBlockEntity gate;
    private final Direction side;
    NeoForgeFluxGate(FlowGateBlockEntity gate, Direction side) { this.gate = gate; this.side = side; }
    private EnergyHandler target() { return gate.getLevel().getCapability(Capabilities.Energy.BLOCK, gate.target(), gate.direction().getOpposite()); }
    public long getAmountAsLong() { return gate.forward(() -> { var target = target(); return target == null ? 0L : target.getAmountAsLong(); }, 0L); }
    public long getCapacityAsLong() { return gate.forward(() -> { var target = target(); return target == null ? 0L : target.getCapacityAsLong(); }, 0L); }
    public int insert(int amount, TransactionContext transaction) {
        if (amount < 0) throw new IllegalArgumentException("Negative energy request");
        if (side != gate.direction().getOpposite()) return 0;
        return gate.forward(() -> {
            var target = target(); if (target == null) return 0;
            int offered = (int) gate.available(amount, 1);
            NeoForgeNativeJournals.gate(gate).capture(transaction);
            int accepted = target.insert(offered, transaction);
            if (accepted < 0 || accepted > offered) throw new IllegalStateException("Invalid forwarded energy transfer");
            gate.consume(accepted, 1); return accepted;
        }, 0);
    }
    public int extract(int amount, TransactionContext transaction) { if (amount < 0) throw new IllegalArgumentException("Negative energy request"); return 0; }
}
