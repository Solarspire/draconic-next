package net.solarspire.draconicnext.api.transport;

import net.solarspire.draconicnext.api.crystal.GridPosition;
import java.util.List;
import java.util.function.Predicate;

/**
 * Stateless transport rules (docs/next/transport.md): dislocator trip costs, advanced dislocator list and fuel rules,
 * receptacle portal geometry and timing, pedestal recharge, magnet profiles and the manipulator ritual factory.
 * Coordinates are plain grid cells; adapters classify world blocks into {@link Cell}s.
 */
public interface TransportRules {
    /** Why a dislocator moves something. */
    enum Use { SELF, SEND, PEDESTAL, PORTAL }

    /**
     * Price of one trip. {@code charges} are basic dislocator durability or advanced dislocator fuel points,
     * {@code strain} is health taken from the user and {@code cooldown} an item cooldown in ticks.
     */
    record TripCost(int charges, float strain, int cooldown) {
        public static final TripCost FREE = new TripCost(0, 0, 0);
        public TripCost {
            if (charges < 0 || cooldown < 0 || !Float.isFinite(strain) || strain < 0) throw new IllegalArgumentException("Invalid trip cost");
        }
    }

    // region dislocators

    /** Basic dislocator charges (item durability). */
    int basicCharges();
    TripCost basicTrip(Use use, double distance, boolean crossDimension);
    /** Whether a user at {@code health} may pay {@code strain} and keep the required reserve. */
    boolean canBearStrain(float health, float strain);
    /** Whether a basic dislocator with {@code remaining} charges may pay {@code cost} for {@code use}. */
    boolean canSpendCharges(Use use, int remaining, int cost);

    int fuelCapacity();
    /** Advanced dislocator fuel points for one jump; {@code otherPlayer} when a consenting player is sent. */
    int advancedTripFuel(double distance, boolean crossDimension, boolean otherPlayer);
    /** Pearls to take for a refuel request without passing the fuel capacity. */
    int pearlsToConsume(int fuel, int requested, int available, int chargePerPearl);
    int fuelAfterRefuel(int fuel, int pearls, int chargePerPearl);
    /** Pearls taken by one press of "add fuel", plain or with shift. */
    int refuelRequest(boolean bulk);

    /** Cooldown ticks after a bound dislocator jump. */
    int boundCooldown(boolean playerLink, boolean crossDimension);
    /** Ticks between reports of a carried bound half's holder. */
    int boundReportInterval();

    int maxDestinations();
    int maxNameLength();
    /** A stored selection brought inside a list of {@code count} entries (0 for empty lists). */
    int clampSelection(int selected, int count);
    /** Sneak-scroll stepping: moves by one and wraps at both ends. */
    int cycleSelection(int selected, int count, int direction);
    /** Index swapped with {@code index} by a move, or -1 when it would leave the list. */
    int moveTarget(int index, int count, boolean up);
    /** Selection after removing {@code removed} from a list that now has {@code countAfter} entries. */
    int selectionAfterRemove(int selected, int removed, int countAfter);

    // endregion
    // region receptacle and pedestal

    /**
     * Finds the open region enclosed by frame cells next to {@code receptacle}, or null when no complete frame within the
     * size limits exists.
     */
    PortalScan scanPortal(GridPosition receptacle, PortalCells cells);
    /** Arrival cell for travellers delivered to a portal; null when no cell has headroom. */
    GridPosition portalArrival(List<GridPosition> cells, Predicate<GridPosition> headroom);
    PortalTiming portalTiming();
    /** Ticks between one-charge recharges of a basic dislocator resting on a pedestal. */
    int pedestalRechargeInterval();

    record PortalTiming(int reentryCooldown, int arrivalGrace, int travellersPerTick, int ignitionRetry, int linkRefresh) {}
    /** The axis normal to a portal plane. */
    enum PortalPlane { X, Y, Z }
    enum Cell { OPEN, FRAME, BLOCKED }
    @FunctionalInterface interface PortalCells { Cell at(int x, int y, int z); }
    record PortalScan(PortalPlane plane, List<GridPosition> cells) {
        public PortalScan { cells = List.copyOf(cells); }
    }

    // endregion
    // region magnets

    MagnetProfile magnet(boolean advanced);
    /**
     * Magnet tuning. {@code range} is spherical (blocks), {@code glide} is the distance an item moves per pulse,
     * {@code deliver} the distance at which it is handed to the holder.
     */
    record MagnetProfile(double range, double glide, double deliver, int pulseInterval, int itemsPerPulse, long capacity,
                         long energyPerItem, long energyPerOrb, int filterSlots, double inhibitorRadius, double rivalRadius) {}

    // endregion

    /** Starts a manipulator ritual, or resumes {@code saved} when it is valid. */
    ManipulatorRitual createRitual(ManipulatorRitual.State saved);
}
