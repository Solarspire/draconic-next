package net.solarspire.draconicnext.api.crystal;

import java.util.Objects;

/**
 * A device powered by a wireless crystal. {@code side} is the clicked face of the device in vanilla 3D data order
 * (down, up, north, south, west, east); it is the face the crystal accesses.
 */
public record WirelessReceiver(GridPosition position, int side) {
    public WirelessReceiver {
        Objects.requireNonNull(position);
        if (side < 0 || side > 5) throw new IllegalArgumentException("Invalid receiver side");
    }
}
