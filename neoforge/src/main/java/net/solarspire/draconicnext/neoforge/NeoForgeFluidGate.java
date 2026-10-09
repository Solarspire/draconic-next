package net.solarspire.draconicnext.neoforge;

import net.solarspire.draconicnext.api.machine.FlowGateController.Budget;
import net.solarspire.draconicnext.common.block.FlowGateBlockEntity;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.*;

final class NeoForgeFluidGate implements ResourceHandler<FluidResource> {
    private final FlowGateBlockEntity gate;
    private final Direction side;
    NeoForgeFluidGate(FlowGateBlockEntity gate, Direction side) { this.gate = gate; this.side = side; }
    private ResourceHandler<FluidResource> target() { return gate.getLevel().getCapability(Capabilities.Fluid.BLOCK, gate.target(), gate.direction().getOpposite()); }
    public int size() { return gate.forward(() -> { var target = target(); return target == null ? 0 : target.size(); }, 0); }
    public FluidResource getResource(int index) { return gate.forward(() -> { var target = target(); return target == null ? FluidResource.EMPTY : target.getResource(index); }, FluidResource.EMPTY); }
    public long getAmountAsLong(int index) { return gate.forward(() -> { var target = target(); return target == null ? 0L : target.getAmountAsLong(index); }, 0L); }
    public long getCapacityAsLong(int index, FluidResource resource) { return gate.forward(() -> { var target = target(); return target == null ? 0L : target.getCapacityAsLong(index, resource); }, 0L); }
    public boolean isValid(int index, FluidResource resource) { return gate.forward(() -> { var target = target(); return target != null && target.isValid(index, resource); }, false); }
    public int insert(int index, FluidResource resource, int amount, TransactionContext transaction) {
        return insertForward(index, resource, amount, transaction);
    }
    @Override public int insert(FluidResource resource, int amount, TransactionContext transaction) { return insertForward(-1, resource, amount, transaction); }
    private int insertForward(int index, FluidResource resource, int amount, TransactionContext transaction) {
        if (amount < 0) throw new IllegalArgumentException("Negative fluid request");
        if (side != gate.direction().getOpposite() || resource.isEmpty()) return 0;
        return gate.forward(() -> {
            var target = target(); if (target == null) return 0;
            int offered = (int) gate.available(amount, 1);
            NeoForgeNativeJournals.gate(gate).capture(transaction);
            int accepted = index < 0 ? target.insert(resource, offered, transaction) : target.insert(index, resource, offered, transaction);
            if (accepted < 0 || accepted > offered) throw new IllegalStateException("Invalid forwarded fluid transfer");
            gate.consume(accepted, 1); return accepted;
        }, 0);
    }
    public int extract(int index, FluidResource resource, int amount, TransactionContext transaction) { if (amount < 0) throw new IllegalArgumentException("Negative fluid request"); return 0; }
}
