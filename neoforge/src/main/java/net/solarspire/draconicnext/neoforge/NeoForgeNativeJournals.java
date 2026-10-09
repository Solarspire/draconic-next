package net.solarspire.draconicnext.neoforge;

import net.solarspire.draconicnext.api.energy.*;
import net.solarspire.draconicnext.api.machine.FlowGateController.Budget;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.*;
import net.neoforged.neoforge.transfer.transaction.*;
import java.util.function.Supplier;

/** Transient journals belong to the loaded endpoint, not to individual capability lookups. */
final class NeoForgeNativeJournals {
    private static Supplier<AttachmentType<NeoForgeNativeJournals>> attachment;
    private EnergyJournal energy;
    private GateJournal gate;
    static void register(IEventBus bus) {
        var registry = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, DraconicNext.MOD_ID);
        attachment = registry.register("transaction_journals", () -> AttachmentType.builder(NeoForgeNativeJournals::new).build());
        registry.register(bus);
    }
    static EnergyJournal energy(EnergyOwner owner) {
        if (owner instanceof EnergyPylonBlockEntity pylon && pylon.connectedCore() != null) owner = pylon.connectedCore();
        var holder = ((BlockEntity) owner).getData(attachment.get());
        if (holder.energy == null) holder.energy = new EnergyJournal(owner::energy, owner::setChanged);
        return holder.energy;
    }
    static GateJournal gate(FlowGateBlockEntity owner) {
        var holder = owner.getData(attachment.get());
        if (holder.gate == null) holder.gate = new GateJournal(owner);
        return holder.gate;
    }
    /** Snapshots are store rollback points, so stores backed by richer owner state (such as reactors) journal it all. */
    static final class EnergyJournal extends SnapshotJournal<Runnable> {
        private final Supplier<EnergyStore> store;
        private final Runnable changed;
        EnergyJournal(Supplier<EnergyStore> store, Runnable changed) { this.store = store; this.changed = changed; }
        void capture(TransactionContext transaction) { updateSnapshots(transaction); }
        protected Runnable createSnapshot() { return store.get().rollbackPoint(); }
        protected void revertToSnapshot(Runnable rollback) { rollback.run(); }
        protected void onRootCommit(Runnable previous) { changed.run(); }
    }
    static final class GateJournal extends SnapshotJournal<Budget> {
        private final FlowGateBlockEntity owner;
        GateJournal(FlowGateBlockEntity owner) { this.owner = owner; }
        void capture(TransactionContext transaction) { updateSnapshots(transaction); }
        protected Budget createSnapshot() { return owner.controller().snapshotBudget(); }
        protected void revertToSnapshot(Budget state) { owner.controller().restoreBudget(state); }
    }
}
