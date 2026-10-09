package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Persists the exact replaced state so dismantling and orphan recovery cannot lose building materials. */
public final class EnergyCorePartBlockEntity extends BlockEntity {
    private BlockState original = Blocks.AIR.defaultBlockState();
    private BlockPos core;
    private boolean restoring;
    public EnergyCorePartBlockEntity(BlockPos pos, BlockState state) { super(DraconicNext.content().energyPartEntity.get(), pos, state); }
    public void initialize(BlockState original, BlockPos core) { this.original = original; this.core = core.immutable(); setChanged(); }
    public BlockState original() { return original; }
    public boolean belongsTo(BlockPos target) { return target.equals(core); }
    /** The core this shell block belongs to, or null. */
    public BlockPos core() { return core; }
    public void restore() { restoring = true; level.setBlock(worldPosition, original, 3); }
    public static void tick(Level level, BlockPos pos, BlockState state, EnergyCorePartBlockEntity part) {
        // Orphan check, spread over 40 ticks: a part whose core is gone or not online turns back into its block.
        if ((level.getGameTime() + pos.asLong()) % 40 != 0 || part.core == null || !level.hasChunkAt(part.core)) return;
        if (!(level.getBlockEntity(part.core) instanceof EnergyCoreBlockEntity owner) || !owner.controller().active()) part.restore();
    }
    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (!restoring && level != null && !level.isClientSide() && core != null && level.hasChunkAt(core)
                && level.getBlockEntity(core) instanceof EnergyCoreBlockEntity owner && !owner.transitioning()) owner.deactivate(pos);
        super.preRemoveSideEffects(pos, state);
    }
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output); output.store("original", BlockState.CODEC, original);
        if (core != null) output.store("core", BlockPos.CODEC, core);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input); original = input.read("original", BlockState.CODEC).orElse(Blocks.AIR.defaultBlockState());
        core = input.read("core", BlockPos.CODEC).orElse(null);
    }
}
