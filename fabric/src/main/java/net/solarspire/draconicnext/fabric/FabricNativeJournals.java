package net.solarspire.draconicnext.fabric;

import net.solarspire.draconicnext.api.energy.*;
import net.solarspire.draconicnext.api.machine.FlowGateController.Budget;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.*;
import net.fabricmc.fabric.api.attachment.v1.*;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import java.util.function.Supplier;

/** Transient journals are attached to loaded endpoints; this class has no optional energy dependency. */
final class FabricNativeJournals {
    private static final AttachmentType<FabricNativeJournals> ATTACHMENT = AttachmentRegistry.createDefaulted(
            DraconicNext.id("transaction_journals"), FabricNativeJournals::new);
    private EnergyJournal energy;
    private GateJournal gate;
    static EnergyJournal energy(EnergyOwner owner) {
        if (owner instanceof EnergyPylonBlockEntity pylon && pylon.connectedCore() != null) owner = pylon.connectedCore();
        var holder = ((AttachmentTarget) owner).getAttachedOrCreate(ATTACHMENT);
        if (holder.energy == null) holder.energy = new EnergyJournal(owner::energy, owner::setChanged);
        return holder.energy;
    }
    static GateJournal gate(FlowGateBlockEntity owner) {
        var holder = ((AttachmentTarget) owner).getAttachedOrCreate(ATTACHMENT);
        if (holder.gate == null) holder.gate = new GateJournal(owner);
        return holder.gate;
    }
    /** Snapshots are store rollback points, so stores backed by richer owner state (such as reactors) journal it all. */
    static final class EnergyJournal extends SnapshotParticipant<Runnable> {
        private final Supplier<EnergyStore> store;
        private final Runnable changed;
        EnergyJournal(Supplier<EnergyStore> store, Runnable changed) { this.store = store; this.changed = changed; }
        void capture(TransactionContext transaction) { updateSnapshots(transaction); }
        protected Runnable createSnapshot() { return store.get().rollbackPoint(); }
        protected void readSnapshot(Runnable rollback) { rollback.run(); }
        protected void onFinalCommit() { changed.run(); }
    }
    static final class GateJournal extends SnapshotParticipant<Budget> {
        private final FlowGateBlockEntity owner;
        GateJournal(FlowGateBlockEntity owner) { this.owner = owner; }
        void capture(TransactionContext transaction) { updateSnapshots(transaction); }
        protected Budget createSnapshot() { return owner.controller().snapshotBudget(); }
        protected void readSnapshot(Budget state) { owner.controller().restoreBudget(state); }
    }
}
