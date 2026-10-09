package net.solarspire.draconicnext.api.crystal;

public record GridPosition(int x, int y, int z) {
    public boolean within(GridPosition other, int range) {
        long dx = (long) x - other.x, dy = (long) y - other.y, dz = (long) z - other.z;
        if (Math.abs(dx) > range || Math.abs(dy) > range || Math.abs(dz) > range) return false;
        return dx * dx + dy * dy + dz * dz <= (long) range * range;
    }
}
