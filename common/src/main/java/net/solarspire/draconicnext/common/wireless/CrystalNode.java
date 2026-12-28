package net.solarspire.draconicnext.common.wireless;

import net.solarspire.draconicnext.api.crystal.CrystalController;
import net.solarspire.draconicnext.common.block.CrystalBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/** A block entity that participates in the crystal network (relay, direct and wireless crystals). */
public interface CrystalNode {
    CrystalController controller();
    /** Persists and re-syncs after link changes. */
    void linksChanged();
    void setChanged();

    /**
     * Server: the block entity a binder points at. A long link starts in a chunk that is usually unloaded by the time the
     * player reaches the other end, so that one chunk is loaded for the click. Null when it is unloaded and
     * further away than any crystal reaches from {@code target}.
     */
    static BlockEntity selected(Level level, BlockPos selected, BlockPos target) {
        double reach = CrystalController.MAX_LINK_RANGE + 1;
        if (!level.hasChunkAt(selected) && selected.distSqr(target) > reach * reach) return null;
        level.getChunkAt(selected);
        return level.getBlockEntity(selected);
    }

    /** Resolves a crystal node without loading chunks; null when the block entity is not a crystal. */
    static CrystalNode of(BlockEntity blockEntity) {
        if (blockEntity instanceof CrystalNode node) return node;
        if (blockEntity instanceof CrystalBlockEntity relay) return new CrystalNode() {
            @Override public CrystalController controller() { return relay.controller(); }
            @Override public void linksChanged() { relay.linksChanged(); }
            @Override public void setChanged() { relay.setChanged(); }
        };
        return null;
    }
}
