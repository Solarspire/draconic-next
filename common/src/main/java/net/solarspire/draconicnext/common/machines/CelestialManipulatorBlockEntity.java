package net.solarspire.draconicnext.common.machines;

import net.solarspire.draconicnext.api.energy.EnergyLimits;
import net.solarspire.draconicnext.api.energy.EnergyState;
import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.solarspire.draconicnext.api.machines.MachineRules.CelestialAction;
import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.block.EnergyOwner;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.slf4j.Logger;

/**
 * Celestial manipulator (docs/next/machines.md section 8). Phases: idle, weather ritual (energy drawn evenly, weather
 * applied at the end), time warp (spin-up, eased advance to the target) and wind-down. Runtime phases are not saved.
 */
public final class CelestialManipulatorBlockEntity extends BlockEntity implements EnergyOwner, net.solarspire.draconicnext.common.block.ClientEffectHooks.Holder {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** GUI buttons after the action ordinals; {@code SET_MODE + n} selects redstone action n. */
    public static final int STOP = 10, NEXT_MODE = 11, PREVIOUS_MODE = 12, SET_MODE = 13;
    public enum Phase { IDLE, RITUAL, WARP, WIND_DOWN }
    private final EnergyStore energy = DraconicNext.core().createEnergyStore(new EnergyLimits(
            MachinesContent.rules().celestialCapacity(), MachinesContent.rules().celestialReceive(), MachinesContent.rules().celestialCapacity()));
    private final EnergyStore input = new ReceiveOnlyEnergy(energy);
    private Phase phase = Phase.IDLE;
    private CelestialAction ritual;
    private boolean redstoneSignal;
    private int rsMode, timer, warpTicks;
    private long targetTime, ritualPaid;

    public CelestialManipulatorBlockEntity(BlockPos pos, BlockState state) { super(MachinesContent.get().celestialEntity.get(), pos, state); }

    @Override public EnergyStore energy() { return energy; }
    public EnergyStore inputEnergy() { return input; }
    public int rsMode() { return rsMode; }
    public Phase phase() { return phase; }
    public boolean weatherRunning() { return phase == Phase.RITUAL; }
    public boolean timeWarpRunning() { return phase == Phase.WARP; }
    public boolean timeWarpStopping() { return phase == Phase.WIND_DOWN; }
    public boolean active() { return phase == Phase.RITUAL || phase == Phase.WARP; }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CelestialManipulatorBlockEntity manipulator) {
        if (!(level instanceof ServerLevel server)) return;
        switch (manipulator.phase) {
            case RITUAL -> manipulator.tickRitual(server);
            case WARP -> manipulator.tickWarp(server);
            case WIND_DOWN -> {
                if (--manipulator.timer <= 0) manipulator.enter(Phase.IDLE);
            }
            case IDLE -> {}
        }
    }
    private void tickRitual(ServerLevel server) {
        var rules = MachinesContent.rules();
        timer++;
        long cost = rules.weatherCost(ritual);
        long due = cost * Math.min(timer, rules.ritualTicks()) / rules.ritualTicks() - ritualPaid;
        if (due > 0) {
            ritualPaid += energy.extract(Math.min(due, energy.amount()), false);
            setChanged();
        }
        if (timer < rules.ritualTicks()) return;
        int duration = rules.weatherDuration(ritual, bound -> server.getRandom().nextInt(bound));
        switch (ritual) {
            case STOP_RAIN -> server.getServer().setWeatherParameters(duration, 0, false, false);
            case START_RAIN -> server.getServer().setWeatherParameters(0, duration, true, false);
            default -> server.getServer().setWeatherParameters(0, duration, true, true);
        }
        enter(Phase.IDLE);
    }
    private void tickWarp(ServerLevel server) {
        var rules = MachinesContent.rules();
        if (++timer <= rules.warpSpinUpTicks()) return;
        var clock = server.dimensionType().defaultClock();
        if (clock.isEmpty()) { stopWarp(); return; }
        long remaining = targetTime - server.getDefaultClockTime();
        int step = rules.warpStep(warpTicks++, remaining);
        long price = rules.warpCostPerClockTick();
        if (price > 0) step = (int) Math.min(step, energy.amount() / price);
        if (step > 0) {
            energy.extract(step * price, false);
            server.getServer().clockManager().addTicks(clock.get(), step);
            setChanged();
        }
        if (server.getDefaultClockTime() >= targetTime) stopWarp();
    }

    /** Handles a GUI button (action ordinal, {@link #STOP}, mode selection) or a redstone trigger (null player). */
    public void handle(int button, ServerPlayer player) {
        if (button >= SET_MODE && button < SET_MODE + CelestialAction.values().length) {
            rsMode = button - SET_MODE;
            setChanged();
            return;
        }
        if (button == NEXT_MODE || button == PREVIOUS_MODE) {
            rsMode = Math.floorMod(rsMode + (button == NEXT_MODE ? 1 : -1), CelestialAction.values().length);
            setChanged();
            return;
        }
        if (button == STOP) {
            if (phase == Phase.WARP) stopWarp();
            return;
        }
        if (button < 0 || button >= CelestialAction.values().length || !(level instanceof ServerLevel server)) return;
        if (active()) { message(player, Component.translatable("msg.de.alreadyRunning.txt")); return; }
        var action = CelestialAction.values()[button];
        var rules = MachinesContent.rules();
        if (action.weather()) {
            if (action == CelestialAction.STOP_RAIN && !server.isRaining()) { message(player, Component.translatable("msg.de.notRaining.txt")); return; }
            if (action == CelestialAction.START_RAIN && server.isRaining()) { message(player, Component.translatable("msg.de.alreadyRaining.txt")); return; }
            if (action == CelestialAction.START_STORM && server.isThundering()) { message(player, Component.translatable("msg.de.alreadyStorm.txt")); return; }
            long cost = rules.weatherCost(action);
            if (energy.amount() < cost) {
                message(player, Component.translatable("msg.de.insufficientPower.txt").append(" (" + cost + "RF)"));
                return;
            }
            ritual = action;
            ritualPaid = 0;
            enter(Phase.RITUAL);
        } else {
            if (server.dimensionType().defaultClock().isEmpty()) return;
            targetTime = rules.celestialTarget(action, server.getDefaultClockTime());
            warpTicks = 0;
            enter(Phase.WARP);
        }
        LOGGER.info("Celestial Manipulator {} at {} in {}", action, worldPosition, server.dimension().identifier());
    }
    public void redstone(boolean powered) {
        if (powered && !redstoneSignal) {
            redstoneSignal = true;
            handle(rsMode, null);
        } else if (!powered && redstoneSignal) {
            redstoneSignal = false;
            if (phase == Phase.WARP && rsMode == CelestialAction.SKIP_24.ordinal()) stopWarp();
        }
        setChanged();
    }
    private void stopWarp() {
        timer = Math.min(timer, MachinesContent.rules().warpWindDownTicks());
        phase = Phase.WIND_DOWN;
        sync();
    }
    private void enter(Phase next) {
        phase = next;
        timer = 0;
        sync();
    }
    private static void message(ServerPlayer player, Component message) { if (player != null) player.sendSystemMessage(message); }
    private void sync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    // ---- Client effects: orbs, energy bolts, sparks and looping sounds are drawn by the client effect hook ----

    private Object clientEffects;
    @Override public Object clientEffects() { return clientEffects; }
    @Override public void clientEffects(Object effects) { clientEffects = effects; }
    /** Effect timer: ticks into a ritual or warp, counting down during the wind-down. */
    public int timer() { return timer; }
    public static void clientTick(Level level, BlockPos pos, BlockState state, CelestialManipulatorBlockEntity manipulator) {
        if (manipulator.active()) manipulator.timer++;
        else if (manipulator.phase == Phase.WIND_DOWN) {
            manipulator.timer = Math.min(manipulator.timer, MachinesContent.rules().warpWindDownTicks()) - 1;
        }
        net.solarspire.draconicnext.common.block.ClientEffectHooks.tick(manipulator);
    }

    // ---- Persistence ----

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putLong("energy", energy.amount());
        output.putInt("rs_mode", rsMode);
        output.putBoolean("redstone_signal", redstoneSignal);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        energy.restore(new EnergyState(Math.clamp(input.getLongOr("energy", 0), 0, energy.limits().capacity()), energy.limits()));
        rsMode = Math.clamp(input.getIntOr("rs_mode", 0), 0, CelestialAction.values().length - 1);
        redstoneSignal = input.getBooleanOr("redstone_signal", false);
        if (level != null && level.isClientSide()) {
            // Client phase comes only from update packets; restart the local effect timer when an effect begins.
            Phase next;
            try { next = Phase.valueOf(input.getStringOr("phase", Phase.IDLE.name())); }
            catch (IllegalArgumentException unknown) { next = Phase.IDLE; }
            if (next != phase && (next == Phase.RITUAL || next == Phase.WARP)) timer = 0;
            phase = next;
        }
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag = new CompoundTag();
        tag.putString("phase", phase.name());
        return tag;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
