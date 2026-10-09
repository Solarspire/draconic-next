package net.solarspire.draconicnext.neoforge;

import net.solarspire.draconicnext.api.energy.EnergyLimits;
import net.solarspire.draconicnext.api.CoreFactories;
import net.neoforged.neoforge.transfer.transaction.Transaction;

public final class NeoForgeEnergyContractTest {
    public static void main(String[] args) {
        var store = CoreFactories.load().createEnergyStore(new EnergyLimits(Long.MAX_VALUE));
        int[] notifications = {0};
        var adapter = new NeoForgeEnergyAdapter(store, () -> notifications[0]++);
        try (Transaction tx = Transaction.openRoot()) {
            require(adapter.insert(Integer.MAX_VALUE, tx) == Integer.MAX_VALUE, "native integer transfer boundary");
        }
        require(store.amount() == 0 && notifications[0] == 0, "rollback must not persist or notify");
        try (Transaction root = Transaction.openRoot()) {
            adapter.insert(100, root);
            try (Transaction child = Transaction.open(root)) { adapter.extract(80, child); }
            require(store.amount() == 100, "nested rollback restores outer state");
            try (Transaction child = Transaction.open(root)) { adapter.insert(50, child); child.commit(); }
            require(store.amount() == 150 && notifications[0] == 0, "nested commit waits for root");
        }
        require(store.amount() == 0 && notifications[0] == 0, "root rollback also reverts committed child");
        try (Transaction root = Transaction.openRoot()) { adapter.insert(100, root); root.commit(); }
        require(store.amount() == 100 && notifications[0] == 1, "root commit notifies once");
        try (Transaction root = Transaction.openRoot()) {
            adapter.extract(100, root);
            try (Transaction child = Transaction.open(root)) { adapter.insert(50, child); child.commit(); }
            root.commit();
        }
        require(store.amount() == 50 && notifications[0] == 2, "nested committed result persisted once");
        System.out.println("NeoForge transaction checks passed: 7");
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
