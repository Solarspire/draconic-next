package net.solarspire.draconicnext.common.integration.computercraft;

import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.solarspire.draconicnext.common.block.EnergyPylonBlockEntity;
import net.solarspire.draconicnext.common.block.FlowGateBlockEntity;
import net.solarspire.draconicnext.common.reactor.ReactorComponentBlockEntity;
import net.solarspire.draconicnext.common.reactor.ReactorCoreBlockEntity;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * ComputerCraft peripherals (CC: Tweaked, optional) with the names and methods of the original mod, so its programs keep
 * working. Only loaded by the loader hooks once ComputerCraft is present. Every method runs on the server thread.
 */
public final class DEPeripherals {
    private DEPeripherals() {}

    private abstract static class Machine<T extends BlockEntity> implements IPeripheral {
        protected final T machine;
        private final String type;
        Machine(T machine, String type) { this.machine = machine; this.type = type; }
        @Override public final String getType() { return type; }
        @Override public final Object getTarget() { return machine; }
        @Override public final boolean equals(IPeripheral other) { return other instanceof Machine<?> peripheral && peripheral.machine == machine; }
        @Override public final boolean equals(Object other) { return other instanceof IPeripheral peripheral && equals(peripheral); }
        @Override public final int hashCode() { return Objects.hash(type, System.identityHashCode(machine)); }
    }

    /** Energy pylon: reads its energy core. */
    public static final class Pylon extends Machine<EnergyPylonBlockEntity> {
        public Pylon(EnergyPylonBlockEntity pylon) { super(pylon, "draconic_rf_storage"); }
        @LuaFunction(mainThread = true) public long getEnergyStored() { return machine.energy().amount(); }
        @LuaFunction(mainThread = true) public long getMaxEnergyStored() { return machine.energy().limits().capacity(); }
        /** Average change of the stored energy per tick; nothing without a core. */
        @LuaFunction(mainThread = true) public Object[] getTransferPerTick() {
            var core = machine.connectedCore();
            return core == null ? new Object[0] : new Object[]{core.transferRate()};
        }
    }

    /** Flux and fluid gates. The override replaces both redstone rates until it is switched off. */
    public static final class Gate extends Machine<FlowGateBlockEntity> {
        public Gate(FlowGateBlockEntity gate) { super(gate, gate.fluid() ? "fluid_gate" : "flux_gate"); }
        @LuaFunction(mainThread = true) public long getFlow() { return machine.controller().target(machine.signal()); }
        @LuaFunction(mainThread = true) public void setOverrideEnabled(boolean enabled) { machine.setOverride(enabled, machine.overrideFlow()); }
        @LuaFunction(mainThread = true) public boolean getOverrideEnabled() { return machine.overridden(); }
        @LuaFunction(mainThread = true) public void setFlowOverride(long flow) { machine.setOverride(machine.overridden(), Math.max(0, flow)); }
        @LuaFunction(mainThread = true) public void setSignalHighFlow(long flow) { machine.configure(machine.controller().low(), Math.max(0, flow)); }
        @LuaFunction(mainThread = true) public long getSignalHighFlow() { return machine.controller().high(); }
        @LuaFunction(mainThread = true) public void setSignalLowFlow(long flow) { machine.configure(Math.max(0, flow), machine.controller().high()); }
        @LuaFunction(mainThread = true) public long getSignalLowFlow() { return machine.controller().low(); }
    }

    /** Reactor stabilizers and injectors. Every method returns nothing while the part has no core. */
    public static final class Reactor extends Machine<ReactorComponentBlockEntity> {
        private static final Object[] NONE = {};
        public Reactor(ReactorComponentBlockEntity component) { super(component, "draconic_reactor"); }
        private interface Action { Object run(ReactorCoreBlockEntity core); }
        private Object[] with(Action action) {
            var core = machine.core();
            return core == null ? NONE : new Object[]{action.run(core)};
        }
        private static double round(double value, double steps) { return Math.round(value * steps) / steps; }

        @LuaFunction(mainThread = true) public Object[] getReactorInfo() {
            return with(core -> {
                var state = core.controller().snapshot();
                var rates = core.rates();
                Map<String, Object> info = new HashMap<>();
                info.put("temperature", round(state.temperature(), 100));
                info.put("fieldStrength", round(state.containment(), 100));
                info.put("maxFieldStrength", round(state.maxContainment(), 100));
                info.put("energySaturation", state.reservoir());
                info.put("maxEnergySaturation", state.maxReservoir());
                info.put("fuelConversion", round(state.chaos(), 1000));
                info.put("maxFuelConversion", round(state.fuel() + state.chaos(), 1000));
                info.put("generationRate", (long) rates.generation());
                info.put("fieldDrainRate", rates.containmentUpkeep());
                info.put("fuelConversionRate", Math.round(rates.fuelBurn() * 1_000_000));
                info.put("status", state.phase().name().toLowerCase(Locale.ROOT));
                info.put("failSafe", state.failSafe());
                // This reactor's own controls, which the original did not have.
                info.put("drive", round(state.drive() * 100, 1));
                info.put("stress", round(state.stress(), 1000));
                return info;
            });
        }
        @LuaFunction(mainThread = true) public Object[] chargeReactor() { return with(core -> core.controller().canCharge() && core.charge()); }
        @LuaFunction(mainThread = true) public Object[] activateReactor() { return with(core -> core.controller().canActivate() && core.activate()); }
        @LuaFunction(mainThread = true) public Object[] stopReactor() { return with(core -> core.controller().canStop() && core.shutdown()); }
        @LuaFunction(mainThread = true) public Object[] setFailSafe(boolean enabled) {
            return with(core -> {
                if (core.controller().snapshot().failSafe() != enabled) core.toggleFailSafe();
                return true;
            });
        }
        /** Drive throttle in percent, 0 to 200; returns the throttle now set. */
        @LuaFunction(mainThread = true) public Object[] setDrive(double percent) {
            return with(core -> {
                core.adjustDrive(percent / 100 - core.controller().snapshot().drive());
                return round(core.controller().snapshot().drive() * 100, 1);
            });
        }
    }
}
