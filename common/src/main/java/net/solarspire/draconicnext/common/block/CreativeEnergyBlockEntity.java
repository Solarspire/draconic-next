package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class CreativeEnergyBlockEntity extends BlockEntity implements EnergyOwner {
    private final EnergyStore energy = DraconicNext.core().capacitorRules().create(2, 0);
    public CreativeEnergyBlockEntity(BlockPos pos, BlockState state) { super(DraconicNext.content().creativeEnergyEntity.get(), pos, state); }
    @Override public EnergyStore energy() { return energy; }
    public static void tick(Level level, BlockPos pos, BlockState state, CreativeEnergyBlockEntity owner) {
        for (Direction direction : Direction.values()) {
            DraconicNext.platform().pushEnergy(level, pos.relative(direction), direction.getOpposite(), owner.energy, Long.MAX_VALUE);
        }
    }
}
