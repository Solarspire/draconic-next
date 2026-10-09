package net.solarspire.draconicnext.core.energy;

import net.solarspire.draconicnext.api.crystal.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Wireless crystal (docs/next/energy-network.md section 4): a network node plus remote devices served in a rotating
 * order with fair shares and an exponential back-off for devices that take nothing.
 */
public final class WirelessCrystal extends NetworkCrystal implements WirelessCrystalController {
    static final int MAX_BACKOFF = 64, INVALID_RECHECK = 20, INVALID_DROP = 600;
    private static final double AVERAGE_WEIGHT = 1 / 8D;

    private static final class Device {
        final WirelessReceiver receiver;
        long nextService;
        int backoff = 1;
        long invalidSince = -1;
        double average;
        Device(WirelessReceiver receiver) { this.receiver = receiver; }
    }

    private final long maxTransfer;
    private final Map<GridPosition, Device> devices = new LinkedHashMap<>();
    private boolean inputMode;

    public WirelessCrystal(GridPosition position, int tier, long capacity, long maxTransfer) {
        super(position, tier, CrystalNetwork.WIRELESS_LINKS[CrystalNetwork.checkedTier(tier)], capacity);
        if (maxTransfer < 0) throw new IllegalArgumentException("Negative wireless transfer rate");
        this.maxTransfer = maxTransfer;
        setRole(Role.SINK);
    }

    @Override boolean reserved(GridPosition target) { return devices.containsKey(target); }
    @Override public int maxReceivers() { return CrystalNetwork.WIRELESS_RECEIVERS[tier()]; }
    @Override public int receiverReach() { return CrystalNetwork.RECEIVER_REACH[tier()]; }
    @Override public long maxTransfer() { return maxTransfer; }
    @Override public boolean inputMode() { return inputMode; }
    @Override public void setInputMode(boolean input) {
        inputMode = input;
        setRole(input ? Role.SOURCE : Role.SINK);
    }
    @Override public void setRole(Role role) {
        // The role always follows the transfer direction.
        super.setRole(inputMode ? Role.SOURCE : Role.SINK);
    }
    @Override public List<WirelessReceiver> receivers() {
        List<WirelessReceiver> list = new ArrayList<>(devices.size());
        for (Device device : devices.values()) list.add(device.receiver);
        return list;
    }

    @Override public ReceiverLink toggleReceiver(GridPosition target, int side) {
        if (target == null || side < 0 || side > 5 || target.equals(position()) || links.contains(target)) return ReceiverLink.INVALID;
        if (devices.remove(target) != null) return ReceiverLink.UNLINKED;
        if (!position().within(target, receiverReach())) return ReceiverLink.OUT_OF_RANGE;
        if (devices.size() >= maxReceivers()) return ReceiverLink.LIMIT_REACHED;
        devices.put(target, new Device(new WirelessReceiver(target, side)));
        return ReceiverLink.LINKED;
    }
    @Override public boolean removeReceiver(GridPosition target) { return devices.remove(target) != null; }
    @Override public void clearReceivers() { devices.clear(); }

    @Override public List<WirelessReceiver> due(long gameTick) {
        List<Device> all = new ArrayList<>(devices.values());
        List<WirelessReceiver> due = new ArrayList<>();
        int count = all.size();
        if (count == 0) return due;
        int start = (int) Math.floorMod(gameTick, (long) count);
        for (int i = 0; i < count; i++) {
            Device device = all.get((start + i) % count);
            if (device.nextService <= gameTick) due.add(device.receiver);
        }
        return due;
    }
    @Override public long share(long pool, int remaining) {
        if (pool <= 0 || remaining <= 0) return 0;
        long fair = pool / remaining + (pool % remaining == 0 ? 0 : 1);
        return Math.min(maxTransfer, fair);
    }
    @Override public void reportTransfer(GridPosition receiver, long gameTick, long transferred) {
        Device device = devices.get(receiver);
        if (device == null) return;
        long moved = Math.max(0, transferred);
        device.invalidSince = -1;
        device.average += (moved - device.average) * AVERAGE_WEIGHT;
        device.backoff = moved > 0 ? 1 : Math.min(MAX_BACKOFF, device.backoff * 2);
        device.nextService = gameTick + device.backoff;
    }
    @Override public void reportUnloaded(GridPosition receiver, long gameTick) {
        Device device = devices.get(receiver);
        if (device == null) return;
        device.invalidSince = -1;
        device.average -= device.average * AVERAGE_WEIGHT;
        device.backoff = MAX_BACKOFF;
        device.nextService = gameTick + MAX_BACKOFF;
    }
    @Override public boolean reportInvalid(GridPosition receiver, long gameTick) {
        Device device = devices.get(receiver);
        if (device == null) return false;
        if (device.invalidSince < 0 || device.invalidSince > gameTick) device.invalidSince = gameTick;
        device.average = 0;
        device.nextService = gameTick + INVALID_RECHECK;
        return gameTick - device.invalidSince >= INVALID_DROP;
    }
    @Override public long averageTransfer(GridPosition receiver) {
        Device device = devices.get(receiver);
        return device == null ? 0 : (long) Math.floor(device.average + 1e-9);
    }
    @Override public int flowLevel(GridPosition receiver) {
        Device device = devices.get(receiver);
        return device == null ? 0 : CrystalController.flowLevel(device.average, maxTransfer);
    }

    @Override public WirelessState wirelessSnapshot() { return new WirelessState(WirelessState.SCHEMA, snapshot(), receivers(), inputMode); }
    @Override public void restoreWireless(WirelessState state) {
        Objects.requireNonNull(state);
        if (state.receivers().size() > maxReceivers()) throw new IllegalArgumentException("Wireless crystal exceeds receiver limit");
        Map<GridPosition, Device> restored = new LinkedHashMap<>();
        for (WirelessReceiver receiver : state.receivers()) {
            GridPosition target = receiver.position();
            if (target.equals(position()) || !position().within(target, receiverReach()) || restored.containsKey(target)
                    || state.crystal().links().contains(target)) throw new IllegalArgumentException("Invalid persisted wireless receiver");
            restored.put(target, new Device(receiver));
        }
        // Validate the crystal part against the new receiver set before changing anything.
        Map<GridPosition, Device> previous = new LinkedHashMap<>(devices);
        devices.clear();
        devices.putAll(restored);
        try {
            restore(state.crystal());
        } catch (RuntimeException e) {
            devices.clear();
            devices.putAll(previous);
            throw e;
        }
        setInputMode(state.inputMode());
    }
}
