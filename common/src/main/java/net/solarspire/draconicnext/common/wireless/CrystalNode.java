package net.solarspire.draconicnext.common.wireless;

import net.solarspire.draconicnext.api.crystal.CrystalController;
import net.solarspire.draconicnext.common.block.CrystalBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;

/** A block entity that participates in the crystal network (relay, direct and wireless crystals). */
public interface CrystalNode {
    CrystalController controller();
    /** Persists and re-syncs after link changes. */
    void linksChanged();
    void setChanged();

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
