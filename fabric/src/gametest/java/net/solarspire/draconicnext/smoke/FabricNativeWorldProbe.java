package net.solarspire.draconicnext.smoke;

import net.solarspire.draconicnext.verification.PortWorldChecks.EnergyProbe;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import team.reborn.energy.api.EnergyStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;

final class FabricNativeWorldProbe {
    static void checkNestedGate(ServerLevel level, BlockPos pos, java.util.function.BiConsumer<Boolean, String> require) {
        var gate = (net.solarspire.draconicnext.common.block.FlowGateBlockEntity) level.getBlockEntity(pos);
        var target = (net.solarspire.draconicnext.common.block.EnergyInfuserBlockEntity) level.getBlockEntity(pos.east());
        var before = gate.controller().snapshotBudget();
        var handler = EnergyStorage.SIDED.find(level, pos, Direction.WEST);
        try (var root = Transaction.openOuter()) {
            handler.insert(100, root);
            try (var child = root.openNested()) { EnergyStorage.SIDED.find(level, pos, Direction.WEST).insert(50, child); }
            require.accept(target.energy().amount() == 100 && gate.controller().snapshotBudget().spent() == before.spent() + 100, "Nested flux abort must retain outer energy and budget");
            try (var child = root.openNested()) { EnergyStorage.SIDED.find(level, pos, Direction.WEST).insert(50, child); child.commit(); }
        }
        require.accept(target.energy().amount() == 0 && gate.controller().snapshotBudget().equals(before), "Outer flux abort must revert committed child through separate lookups");
        try (var root = Transaction.openOuter()) { handler.insert(25, root); root.commit(); }
        require.accept(target.energy().amount() == 25 && gate.controller().snapshotBudget().spent() == before.spent() + 25, "Committed flux transaction must retain target energy and budget");
    }
    static EnergyProbe block(ServerLevel level, BlockPos pos, Direction side) {
        return probe(EnergyStorage.SIDED.find(level, pos, side), false);
    }
    static EnergyProbe item(Container inventory, int slot, boolean extract) {
        var context = ContainerItemContext.ofSingleSlot(ContainerStorage.of(inventory, null).getSlot(slot));
        return probe(context.find(EnergyStorage.ITEM), extract);
    }
    private static EnergyProbe probe(EnergyStorage handler, boolean extract) {
        if (handler == null) return null;
        return (amount, commit) -> {
            try (Transaction transaction = Transaction.openOuter()) {
                long moved = extract ? handler.extract(amount, transaction) : handler.insert(amount, transaction);
                if (commit) transaction.commit();
                return moved;
            }
        };
    }
}
