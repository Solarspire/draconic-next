package net.solarspire.draconicnext.api.transport;

import java.util.UUID;

/**
 * Identity of one half of a point-to-point bound dislocator pair. Both halves share the key; side 0 is half "a" and
 * side 1 half "b". Ids have the form {@code <uuid>/a}.
 */
public record BoundLinkKey(UUID key, int side) {
    public BoundLinkKey {
        java.util.Objects.requireNonNull(key);
        if (side != 0 && side != 1) throw new IllegalArgumentException("Bound dislocator side must be 0 or 1");
    }
    public BoundLinkKey partner() { return new BoundLinkKey(key, 1 - side); }
    public char label() { return side == 0 ? 'a' : 'b'; }
    public String id() { return key + "/" + label(); }
}
