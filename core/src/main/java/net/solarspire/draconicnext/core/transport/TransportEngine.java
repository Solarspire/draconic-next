package net.solarspire.draconicnext.core.transport;

import net.solarspire.draconicnext.api.crystal.GridPosition;
import net.solarspire.draconicnext.api.transport.ManipulatorRitual;
import net.solarspire.draconicnext.api.transport.TransportRules;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Reference transport rules; numbers and procedures are documented in docs/next/transport.md. */
public final class TransportEngine implements TransportRules {
    private static final int BASIC_CHARGES = 32;
    private static final float STRAIN_RESERVE = 4, STRAIN_CAP = 4;
    private static final double STRAIN_STEP = 256, FUEL_STEP = 1024;
    private static final int FUEL_CAPACITY = 512, FUEL_CAP_SAME_DIMENSION = 4, FUEL_CROSS_DIMENSION = 5, BULK_PEARLS = 16;
    private static final int MAX_DESTINATIONS = 64, NAME_LENGTH = 32;
    private static final int PAIR_COOLDOWN = 60, PLAYER_COOLDOWN = 200, REPORT_INTERVAL = 40;
    private static final int MAX_PORTAL_CELLS = 441, MAX_PORTAL_SPAN = 21;
    private static final PortalTiming TIMING = new PortalTiming(40, 20, 4, 40, 200);
    private static final MagnetProfile BASIC_MAGNET = new MagnetProfile(7, 1, 1.25, 4, 12, 80_000, 6, 1, 4, 4, 2.5);
    private static final MagnetProfile ADVANCED_MAGNET = new MagnetProfile(15, 2, 1.25, 4, 32, 400_000, 6, 1, 9, 4, 2.5);
    /** Scan order of the receptacle's neighbours: up, north, south, west, east, down. */
    private static final int[][] STEPS = {{0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}, {0, -1, 0}};
    /** Plane preference: vertical planes first. Index = axis of the plane normal (0 x, 1 y, 2 z). */
    private static final int[] PLANE_ORDER = {0, 2, 1};

    @Override public int basicCharges() { return BASIC_CHARGES; }
    @Override public TripCost basicTrip(Use use, double distance, boolean crossDimension) {
        requireDistance(distance);
        return switch (use) {
            case SELF -> crossDimension ? new TripCost(2, STRAIN_CAP, 0)
                    : new TripCost(1, (float) Math.min(STRAIN_CAP, 1 + Math.floor(distance / STRAIN_STEP)), 0);
            case SEND -> new TripCost(2, 0, 0);
            case PEDESTAL, PORTAL -> new TripCost(1, 0, 0);
        };
    }
    @Override public boolean canBearStrain(float health, float strain) {
        if (!Float.isFinite(health) || health < 0 || !Float.isFinite(strain) || strain < 0) throw new IllegalArgumentException("Invalid strain check");
        return strain == 0 || health - strain >= STRAIN_RESERVE;
    }
    @Override public boolean canSpendCharges(Use use, int remaining, int cost) {
        if (remaining < 0 || cost < 0) throw new IllegalArgumentException("Invalid charge check");
        // Unattended uses never break the dislocator: one charge always stays.
        return use == Use.PEDESTAL || use == Use.PORTAL ? remaining > cost : remaining >= cost;
    }

    @Override public int fuelCapacity() { return FUEL_CAPACITY; }
    @Override public int advancedTripFuel(double distance, boolean crossDimension, boolean otherPlayer) {
        requireDistance(distance);
        int fuel = crossDimension ? FUEL_CROSS_DIMENSION : (int) Math.min(FUEL_CAP_SAME_DIMENSION, 1 + Math.floor(distance / FUEL_STEP));
        return otherPlayer ? fuel * 2 : fuel;
    }
    @Override public int pearlsToConsume(int fuel, int requested, int available, int chargePerPearl) {
        if (chargePerPearl < 1 || requested < 0 || available < 0 || fuel < 0) throw new IllegalArgumentException("Invalid refuel parameters");
        int room = Math.max(0, FUEL_CAPACITY - fuel) / chargePerPearl;
        return Math.min(room, Math.min(requested, available));
    }
    @Override public int fuelAfterRefuel(int fuel, int pearls, int chargePerPearl) {
        if (chargePerPearl < 1 || pearls < 0 || fuel < 0) throw new IllegalArgumentException("Invalid refuel parameters");
        return (int) Math.min(FUEL_CAPACITY, Math.max(fuel, fuel + (long) pearls * chargePerPearl));
    }
    @Override public int refuelRequest(boolean bulk) { return bulk ? BULK_PEARLS : 1; }

    @Override public int boundCooldown(boolean playerLink, boolean crossDimension) {
        if (playerLink) return PLAYER_COOLDOWN;
        return crossDimension ? PAIR_COOLDOWN * 2 : PAIR_COOLDOWN;
    }
    @Override public int boundReportInterval() { return REPORT_INTERVAL; }

    @Override public int maxDestinations() { return MAX_DESTINATIONS; }
    @Override public int maxNameLength() { return NAME_LENGTH; }
    @Override public int clampSelection(int selected, int count) {
        if (count <= 0) return 0;
        return Math.max(0, Math.min(selected, count - 1));
    }
    @Override public int cycleSelection(int selected, int count, int direction) {
        if (count <= 0) return 0;
        int step = Integer.signum(direction);
        return Math.floorMod(clampSelection(selected, count) + step, count);
    }
    @Override public int moveTarget(int index, int count, boolean up) {
        if (index < 0 || index >= count) return -1;
        int target = up ? index - 1 : index + 1;
        return target >= 0 && target < count ? target : -1;
    }
    @Override public int selectionAfterRemove(int selected, int removed, int countAfter) {
        return clampSelection(selected, countAfter);
    }

    @Override public PortalScan scanPortal(GridPosition receptacle, PortalCells cells) {
        for (int[] step : STEPS) {
            GridPosition start = new GridPosition(receptacle.x() + step[0], receptacle.y() + step[1], receptacle.z() + step[2]);
            if (cells.at(start.x(), start.y(), start.z()) != Cell.OPEN) continue;
            for (int normal : PLANE_ORDER) {
                if (step[normal] != 0) continue; // the plane must contain the step from the receptacle
                List<GridPosition> region = fill(start, normal, cells);
                if (region != null) return new PortalScan(PortalPlane.values()[normal], region);
            }
        }
        return null;
    }
    /** Flood fill inside the plane with the given normal axis; null when it leaks, hits blocked cells or grows too big. */
    private static List<GridPosition> fill(GridPosition start, int normal, PortalCells cells) {
        int[][] around = new int[4][];
        int n = 0;
        for (int axis = 0; axis < 3; axis++) {
            if (axis == normal) continue;
            int[] forward = new int[3], back = new int[3];
            forward[axis] = 1; back[axis] = -1;
            around[n++] = forward; around[n++] = back;
        }
        Set<GridPosition> seen = new HashSet<>();
        List<GridPosition> region = new ArrayList<>();
        ArrayDeque<GridPosition> open = new ArrayDeque<>();
        int[] min = {start.x(), start.y(), start.z()}, max = min.clone();
        seen.add(start); open.add(start);
        while (!open.isEmpty()) {
            GridPosition cell = open.poll();
            region.add(cell);
            if (region.size() > MAX_PORTAL_CELLS) return null;
            int[] at = {cell.x(), cell.y(), cell.z()};
            for (int axis = 0; axis < 3; axis++) {
                min[axis] = Math.min(min[axis], at[axis]); max[axis] = Math.max(max[axis], at[axis]);
                if (max[axis] - min[axis] + 1 > MAX_PORTAL_SPAN) return null;
            }
            for (int[] step : around) {
                GridPosition next = new GridPosition(cell.x() + step[0], cell.y() + step[1], cell.z() + step[2]);
                if (seen.contains(next)) continue;
                Cell kind = cells.at(next.x(), next.y(), next.z());
                if (kind == Cell.FRAME) continue;
                if (kind == Cell.BLOCKED) return null;
                seen.add(next); open.add(next);
            }
        }
        return region;
    }
    @Override public GridPosition portalArrival(List<GridPosition> cells, Predicate<GridPosition> headroom) {
        if (cells.isEmpty()) return null;
        double cx = 0, cz = 0;
        for (GridPosition cell : cells) { cx += cell.x(); cz += cell.z(); }
        double centreX = cx / cells.size(), centreZ = cz / cells.size();
        Comparator<GridPosition> order = Comparator.<GridPosition>comparingInt(GridPosition::y)
                .thenComparingDouble(cell -> (cell.x() - centreX) * (cell.x() - centreX) + (cell.z() - centreZ) * (cell.z() - centreZ))
                .thenComparingInt(GridPosition::x).thenComparingInt(GridPosition::z);
        GridPosition best = null;
        for (GridPosition cell : cells) {
            if (headroom.test(cell) && (best == null || order.compare(cell, best) < 0)) best = cell;
        }
        return best;
    }
    @Override public PortalTiming portalTiming() { return TIMING; }
    @Override public int pedestalRechargeInterval() { return 600; }

    @Override public MagnetProfile magnet(boolean advanced) { return advanced ? ADVANCED_MAGNET : BASIC_MAGNET; }

    @Override public ManipulatorRitual createRitual(ManipulatorRitual.State saved) { return new ManipulatorEngine(saved); }

    private static void requireDistance(double distance) {
        if (!Double.isFinite(distance) || distance < 0) throw new IllegalArgumentException("Invalid trip distance");
    }
}
