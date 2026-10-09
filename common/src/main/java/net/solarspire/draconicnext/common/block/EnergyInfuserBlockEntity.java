package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.api.energy.*;
import net.solarspire.draconicnext.api.machines.MachineRules;
import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Energy infuser adapter (docs/next/machines.md section 3): receive-only buffer, spin-up charge rate into the held item. */
public final class EnergyInfuserBlockEntity extends MachineInventory implements EnergyOwner, ClientEffectHooks.Holder {
    private static MachineRules rules() { return DraconicNext.core().machineRules(); }
    private final EnergyStore energy = DraconicNext.core().createEnergyStore(
            new EnergyLimits(rules().infuserCapacity(), rules().infuserReceive(), rules().infuserCapacity()));
    private final EnergyStore receiveOnly = new net.solarspire.draconicnext.common.machines.ReceiveOnlyEnergy(energy);
    private boolean charging;
    private int spin;
    private long lastRate;
    private Object clientEffects;
    public EnergyInfuserBlockEntity(BlockPos pos, BlockState state) {
        super(DraconicNext.content().infuserEntity.get(), pos, state, 1);
    }
    @Override public EnergyStore energy() { return receiveOnly; }
    public boolean charging() { return charging; }
    /** Spin-up progress, 0..{@link MachineRules#infuserMaxSpin()}. */
    public int spin() { return spin; }
    /** Energy moved into the item on the last tick. */
    public long lastRate() { return lastRate; }
    @Override public int getMaxStackSize() { return 1; }
    @Override public Object clientEffects() { return clientEffects; }
    @Override public void clientEffects(Object effects) { clientEffects = effects; }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) {
        // Native energy lookup is context-dependent; allow foreign items and leave unsupported ones unchanged.
        return stack.getCount() == 1;
    }
    public static void tick(Level level, BlockPos pos, BlockState state, EnergyInfuserBlockEntity owner) {
        if (level.isClientSide()) return;
        long moved = owner.getItem(0).isEmpty() || owner.energy.amount() == 0 ? 0
                : DraconicNext.platform().pushItemEnergy(owner, 0, owner.energy, rules().infuserRate(owner.spin));
        int spin = rules().infuserSpin(owner.spin, moved > 0);
        boolean changed = owner.charging != (moved > 0) || owner.spin == 0 != (spin == 0);
        owner.charging = moved > 0;
        owner.spin = spin;
        owner.lastRate = moved;
        // Item energy changes are saved every tick; clients need the item (charge bar) and charging flag less often.
        if (moved > 0) owner.setChanged();
        if (changed || moved > 0 && level.getGameTime() % 10 == 0) owner.inventoryChanged();
    }
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("energy_schema", EnergyState.SCHEMA);
        output.putLong("energy", energy.amount());
        output.putBoolean("charging", charging);
        output.putInt("spin", spin);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        energy.restore(new EnergyState(Math.clamp(input.getLongOr("energy", 0), 0, energy.limits().capacity()), energy.limits()));
        charging = input.getBooleanOr("charging", false);
        spin = Math.clamp(input.getIntOr("spin", 0), 0, rules().infuserMaxSpin());
    }
}
