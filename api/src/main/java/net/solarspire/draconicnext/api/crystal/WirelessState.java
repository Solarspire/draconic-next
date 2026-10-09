package net.solarspire.draconicnext.api.crystal;

import java.util.List;
import java.util.Objects;

/** Persistent wireless crystal state (schema 2): crystal network state plus device links and transfer direction. */
public record WirelessState(int schema, CrystalState crystal, List<WirelessReceiver> receivers, boolean inputMode) {
    public static final int SCHEMA = 2;
    public WirelessState {
        if (schema != SCHEMA) throw new IllegalArgumentException("Unsupported wireless crystal schema " + schema);
        Objects.requireNonNull(crystal);
        receivers = List.copyOf(receivers);
    }
}
