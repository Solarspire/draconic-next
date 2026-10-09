package net.solarspire.draconicnext.fabric;

import net.solarspire.draconicnext.api.energy.EnergyLimits;
import net.solarspire.draconicnext.api.CoreFactories;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;

public final class FabricEnergyContractTest {
    public static void main(String[] args) {
        var store = CoreFactories.load().createEnergyStore(new EnergyLimits(Long.MAX_VALUE));
        int[] notifications = {0};
        var adapter = new FabricEnergyAdapter(store, () -> notifications[0]++);
        try (Transaction tx = Transaction.openOuter()) { require(adapter.insert(Long.MAX_VALUE, tx) == Long.MAX_VALUE, "long transfer boundary"); }
        require(store.amount() == 0 && notifications[0] == 0, "probe rollback");
        try (Transaction root = Transaction.openOuter()) {
            adapter.insert(100, root);
            try (Transaction child = root.openNested()) { adapter.extract(80, child); }
            require(store.amount() == 100, "nested rollback");
            try (Transaction child = root.openNested()) { adapter.insert(50, child); child.commit(); }
            require(store.amount() == 150 && notifications[0] == 0, "nested commit waits for root");
        }
        require(store.amount() == 0 && notifications[0] == 0, "outer rollback reverts committed child");
        try (Transaction root = Transaction.openOuter()) { adapter.insert(Long.MAX_VALUE, root); root.commit(); }
        require(store.amount() == Long.MAX_VALUE && notifications[0] == 1, "outer commit persists once");
        try (Transaction root = Transaction.openOuter()) { adapter.extract(Long.MAX_VALUE, root); root.commit(); }
        require(store.amount() == 0 && notifications[0] == 2, "long extraction commits");
        System.out.println("Fabric transaction checks passed: 7");
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
