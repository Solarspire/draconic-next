package net.solarspire.draconicnext.api.crystal;

import java.util.List;

/**
 * Wireless energy crystal: a crystal network node that also exchanges energy with linked devices. Device access is
 * performed by the Minecraft adapter; this controller owns links, limits, the service order, fair shares and the
 * back-off schedule (docs/next/energy-network.md section 4).
 */
public interface WirelessCrystalController extends CrystalController {
    enum ReceiverLink { LINKED, UNLINKED, LIMIT_REACHED, OUT_OF_RANGE, INVALID }

    int maxReceivers();
    /** Maximum distance to a wireless receiver. */
    int receiverReach();
    /** Maximum energy moved per device per tick. */
    long maxTransfer();
    /** True when the crystal extracts from its devices instead of supplying them; also sets the balancing role. */
    boolean inputMode();
    void setInputMode(boolean input);
    List<WirelessReceiver> receivers();
    /** Links the device, or unlinks it when already linked. */
    ReceiverLink toggleReceiver(GridPosition position, int side);
    boolean removeReceiver(GridPosition position);
    void clearReceivers();
    /** Devices to service on this game tick, in this tick's rotated service order. */
    List<WirelessReceiver> due(long gameTick);
    /** Fair share offered to the next device: {@code min(maxTransfer, ceil(pool / remaining))}. */
    long share(long pool, int remaining);
    void reportTransfer(GridPosition receiver, long gameTick, long transferred);
    /** The device's chunk is not loaded; it is kept and retried after the longest back-off. */
    void reportUnloaded(GridPosition receiver, long gameTick);
    /** No valid device at a loaded position. Returns true once the link should be dropped. */
    boolean reportInvalid(GridPosition receiver, long gameTick);
    /** Moving average of the energy moved per tick. */
    long averageTransfer(GridPosition receiver);
    /** Presentation level 0..15 of the device's flow. */
    int flowLevel(GridPosition receiver);
    WirelessState wirelessSnapshot();
    void restoreWireless(WirelessState state);
}
