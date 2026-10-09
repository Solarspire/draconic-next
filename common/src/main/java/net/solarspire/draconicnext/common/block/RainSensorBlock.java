package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;

public final class RainSensorBlock extends Block {
    public static final MapCodec<RainSensorBlock> CODEC = simpleCodec(RainSensorBlock::new);
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 1, 16);
    public RainSensorBlock(Properties properties) { super(properties); registerDefaultState(stateDefinition.any().setValue(ACTIVE, false)); }
    @Override protected MapCodec<RainSensorBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(ACTIVE); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
    @Override protected boolean isSignalSource(BlockState state) { return true; }
    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) { return state.getValue(ACTIVE) ? 15 : 0; }
    @Override protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) { return getSignal(state, level, pos, direction); }
    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (!old.is(this) && level instanceof ServerLevel server) server.scheduleTick(pos, this, 10);
    }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // Rain must actually fall on the sensor: open sky above it and a biome where it rains.
        boolean active = DraconicNext.core().redstoneRules().rainSensor(level.isRaining(), level.isRainingAt(pos.above()));
        if (state.getValue(ACTIVE) != active) level.setBlock(pos, state.setValue(ACTIVE, active), 3);
        level.scheduleTick(pos, this, 20);
    }
    @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(ACTIVE)) level.addParticle(DustParticleOptions.REDSTONE,
                pos.getX() + 0.1875 + (random.nextBoolean() ? 0.625 : 0), pos.getY() + 0.0625,
                pos.getZ() + 0.1875 + (random.nextBoolean() ? 0.625 : 0), 0, 0.0625, 0);
    }
}
