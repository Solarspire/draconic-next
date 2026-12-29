package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.api.machine.FlowGateController;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.item.FlowSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import java.util.function.Supplier;

/**
 * Flux/fluid gate: forwards what enters its back face to the block in front, limited by {@link FlowGateController}
 * (docs/next/transport.md section 5). Loader adapters call {@link #available} and {@link #consume}.
 */
public final class FlowGateBlockEntity extends MachineInventory {
    private final FlowGateController controller = DraconicNext.core().createFlowGate();
    private boolean forwarding;
    /** A computer's fixed rate; it replaces both redstone rates while {@link #overridden}. */
    private long overrideFlow;
    private boolean overridden;
    public FlowGateBlockEntity(BlockPos pos, BlockState state) { super(DraconicNext.content().flowGateEntity.get(), pos, state, 0); }
    public FlowGateController controller() { return controller; }
    public boolean fluid() { return ((FlowGateBlock) getBlockState().getBlock()).fluid(); }
    public Direction direction() { return getBlockState().getValue(FlowGateBlock.FACING); }
    public BlockPos target() { return worldPosition.relative(direction()); }
    public int signal() { return level == null ? 0 : level.getBestNeighborSignal(worldPosition); }
    public long available(long request, int scale) { return controller.available(level.getGameTime(), signal(), request, scale); }
    public void consume(long amount, int scale) { controller.consume(level.getGameTime(), signal(), amount, scale); }
    /** The effective limit right now (after soft start), for displays. */
    public long currentLimit() { return level == null ? 0 : controller.limit(level.getGameTime(), signal()); }
    /** Stops loops in forwarding chains without loading chunks. All mutations run on the server thread. */
    public <T> T forward(Supplier<T> action, T empty) {
        if (forwarding || level == null || !level.hasChunkAt(target())) return empty;
        forwarding = true;
        try { return action.get(); } finally { forwarding = false; }
    }
    public boolean overridden() { return overridden; }
    public long overrideFlow() { return overrideFlow; }
    public void setOverride(boolean enabled, long flow) {
        if (flow < 0) throw new IllegalArgumentException("Negative gate rate");
        overridden = enabled; overrideFlow = flow;
        controller.override(enabled ? flow : FlowGateController.NO_OVERRIDE);
        inventoryChanged();
    }
    public boolean configure(long low, long high) { return configure(low, high, controller.response()); }
    public boolean configure(long low, long high, FlowGateController.Response response) {
        if (low < 0 || high < 0 || response == null) return false;
        controller.configure(low, high, response);
        inventoryChanged();
        return true;
    }
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putLong("low_flow", controller.low());
        output.putLong("high_flow", controller.high());
        output.putString("response", controller.response().name());
        output.putLong("override_flow", overrideFlow);
        output.putBoolean("overridden", overridden);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        controller.configure(Math.max(0, input.getLongOr("low_flow", 0)), Math.max(0, input.getLongOr("high_flow", 0)),
                FlowSettings.response(input.getStringOr("response", "")));
        overrideFlow = Math.max(0, input.getLongOr("override_flow", 0));
        overridden = input.getBooleanOr("overridden", false);
        controller.override(overridden ? overrideFlow : FlowGateController.NO_OVERRIDE);
    }
    @Override protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        builder.set(DraconicNext.content().flowSettings.get(), new FlowSettings(controller.low(), controller.high(), controller.response()));
    }
    @Override protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        var settings = components.get(DraconicNext.content().flowSettings.get());
        if (settings != null) controller.configure(settings.low(), settings.high(), settings.response());
    }
}
