package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.api.energy.*;
import net.solarspire.draconicnext.api.machine.*;
import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;
import java.util.Optional;
import java.util.ArrayList;

/** Fuel generator adapter (docs/next/machines.md section 1): fuel slot, redstone pause and neighbour push. */
public final class GeneratorBlockEntity extends MachineInventory implements EnergyOwner {
    private final GeneratorController controller = DraconicNext.core().createGenerator();
    private long lastOutput;
    public GeneratorBlockEntity(BlockPos pos, BlockState state) {
        super(DraconicNext.content().generatorEntity.get(), pos, state, 1);
    }
    public EnergyStore energy() { return controller.energy(); }
    /** Remaining share of the burning item, per mille. */
    public int fuelProgress() {
        var state = controller.snapshot();
        return state.fuelDuration() == 0 ? 0 : (int) ((long) state.fuelRemaining() * 1000 / state.fuelDuration());
    }
    public int heat() { return controller.heat(); }
    /** Energy generated on the last tick. */
    public long lastOutput() { return lastOutput; }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        return level instanceof ServerLevel server && burnDuration(server, stack) > 0;
    }
    /** Furnace burn time of a stack, resolved like a plain furnace would (not a smoker or blast furnace). */
    public int burnDuration(ServerLevel server, ItemStack stack) {
        var context = new LootContext.Builder(new LootParams.Builder(server).withParameter(LootContextParams.BLOCK_STATE, getBlockState())
                .withParameter(LootContextParams.BLOCK_ENTITY, this).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(worldPosition))
                .withParameter(LootContextParams.CONTAINER, this).create(LootContextParamSets.CONTAINER_PROCESS)).create(Optional.empty());
        return ResolvableInt.getFromItem(stack, DataComponents.COOKING_FUEL, CookingFuel::burnTime, context, 0);
    }
    public static void tick(Level level, BlockPos pos, BlockState state, GeneratorBlockEntity owner) {
        if (!(level instanceof ServerLevel server)) return;
        var before = owner.controller.snapshot();
        boolean powered = level.hasNeighborSignal(pos);
        owner.lastOutput = owner.controller.tick(powered);
        boolean active = owner.lastOutput > 0;
        if (state.hasProperty(GeneratorBlock.ACTIVE) && state.getValue(GeneratorBlock.ACTIVE) != active) {
            state = state.setValue(GeneratorBlock.ACTIVE, active);
            level.setBlock(pos, state, Block.UPDATE_CLIENTS);
        }
        if (owner.controller.needsFuel(powered)) {
            int duration = owner.burnDuration(server, owner.getItem(0));
            if (duration > 0) {
                var remainders = new ArrayList<ItemStack>();
                owner.consume(0, 1, remainders);
                owner.controller.refuel(duration);
                remainders.forEach(remainder -> Block.popResource(level, pos, remainder));
            }
        }
        long budget = owner.energy().limits().extract();
        for (Direction face : Direction.values()) {
            if (budget <= 0 || owner.energy().amount() == 0) break;
            budget -= DraconicNext.platform().pushEnergy(level, pos.relative(face), face.getOpposite(), owner.energy(), budget);
        }
        if (!before.equals(owner.controller.snapshot())) {
            owner.setChanged();
            if (level.getGameTime() % 10 == 0) level.sendBlockUpdated(pos, state, state, 2);
        }
    }
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        var snapshot = controller.snapshot();
        output.putInt("generator_schema", snapshot.schema()); output.putInt("fuel_remaining", snapshot.fuelRemaining());
        output.putInt("fuel_duration", snapshot.fuelDuration()); output.putInt("heat", snapshot.heat());
        output.putLong("energy", snapshot.energy().amount());
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        var limits = controller.energy().limits();
        int duration = Math.max(0, input.getIntOr("fuel_duration", 0));
        int remaining = Math.clamp(input.getIntOr("fuel_remaining", 0), 0, duration);
        // Schema 1 saves have no heat; anything unreadable starts cold.
        int heat = input.getIntOr("generator_schema", 1) == GeneratorState.SCHEMA ? Math.clamp(input.getIntOr("heat", 0), 0, GeneratorController.MAX_HEAT) : 0;
        controller.restore(new GeneratorState(GeneratorState.SCHEMA, remaining, duration, heat,
                new EnergyState(Math.clamp(input.getLongOr("energy", 0), 0, limits.capacity()), limits)));
    }
}
