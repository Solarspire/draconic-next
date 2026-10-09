package net.solarspire.draconicnext.fabric;

import net.solarspire.draconicnext.api.energy.*;
import net.solarspire.draconicnext.common.block.FlowGateBlockEntity;
import net.minecraft.core.Direction;

/** Internal DE forwarding when optional Team Reborn Energy is absent. */
final class FabricGateEnergyStore implements EnergyStore {
    private final FlowGateBlockEntity gate;
    private final Direction side;
    FabricGateEnergyStore(FlowGateBlockEntity gate, Direction side) { this.gate = gate; this.side = side; }
    private EnergyStore target() { return DraconicNextFabric.ENERGY.find(gate.getLevel(), gate.target(), gate.direction().getOpposite()); }
    public long amount() { return gate.forward(() -> { var target = target(); return target == null ? 0L : target.amount(); }, 0L); }
    public EnergyLimits limits() { return gate.forward(() -> { var target = target(); return target == null ? new EnergyLimits(0) : new EnergyLimits(target.limits().capacity(), side == gate.direction().getOpposite() ? gate.available(Long.MAX_VALUE, 1) : 0, 0); }, new EnergyLimits(0)); }
    public long insert(long amount, boolean simulate) {
        if (amount < 0) throw new IllegalArgumentException("Negative energy request");
        if (side != gate.direction().getOpposite()) return 0;
        return gate.forward(() -> {
            var target = target(); if (target == null) return 0L;
            long offered = gate.available(amount, 1);
            long accepted = target.insert(offered, simulate);
            if (accepted < 0 || accepted > offered) throw new IllegalStateException("Invalid forwarded energy transfer");
            if (!simulate) {
                gate.consume(accepted, 1);
                if (accepted > 0 && gate.getLevel().getBlockEntity(gate.target()) instanceof net.solarspire.draconicnext.common.block.EnergyOwner owner) owner.setChanged();
            }
            return accepted;
        }, 0L);
    }
    public long extract(long amount, boolean simulate) { if (amount < 0) throw new IllegalArgumentException("Negative energy request"); return 0; }
    public EnergyState snapshot() { return gate.forward(() -> { var target = target(); return target == null ? new EnergyState(0, new EnergyLimits(0)) : target.snapshot(); }, new EnergyState(0, new EnergyLimits(0))); }
    public void restore(EnergyState state) { gate.forward(() -> { var target = target(); if (target != null) target.restore(state); return false; }, false); }
    @Override public Runnable rollbackPoint() {
        return gate.forward(() -> {
            var target = target(); var point = target == null ? (Runnable) () -> {} : target.rollbackPoint();
            var budget = gate.controller().snapshotBudget();
            return (Runnable) () -> { point.run(); gate.controller().restoreBudget(budget); };
        }, () -> {});
    }
    public void configure(EnergyLimits limits) { throw new UnsupportedOperationException("Gate forwards target capacity"); }
}
