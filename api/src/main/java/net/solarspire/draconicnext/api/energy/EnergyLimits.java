package net.solarspire.draconicnext.api.energy;

public record EnergyLimits(long capacity, long receive, long extract) {
    public EnergyLimits {
        if (capacity < 0 || receive < 0 || extract < 0) {
            throw new IllegalArgumentException("Energy capacity and transfer limits must be non-negative");
        }
    }

    public EnergyLimits(long capacity) { this(capacity, capacity, capacity); }
}
