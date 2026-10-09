package net.solarspire.draconicnext.common.guardian;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Keeps the guardian over its arena (docs/next/guardian.md section 1.3). Distances are measured from the Chaos Crystal:
 * horizontally for the radii, as height above it for the altitude band.
 * <ul>
 * <li>Every phase goal is pulled inside {@link #RADIUS} and the altitude band, so no attack, patrol or charge-up ever
 * aims the guardian out of the arena.</li>
 * <li>From {@link #STEER} outward a guardian heading away from the centre turns harder and slows (glider), so it
 * banks round instead of sailing out on its momentum.</li>
 * <li>Past {@link #RETURN} (or far outside the altitude band, e.g. after a reload) it drops what it is doing and flies
 * home to the arena centre until it is back inside {@link #HOME}.</li>
 * <li>{@link #HARD} is a wall: a step that would carry it further out than both the wall and where it already is gets
 * cut back, so it can never get further away.</li>
 * </ul>
 */
public final class GuardianLeash {
    /** Phase goals stay within this radius: the outer guardian crystals sit at 86, the Chaos Tide holds players at 96. */
    public static final double RADIUS = 96D;
    /** Turning pressure builds from here out to {@link #RETURN} while heading outward. */
    public static final double STEER = 80D;
    /** Beyond this the guardian flies home. */
    public static final double RETURN = 104D;
    /** Flying home ends once it is back inside this radius. */
    public static final double HOME = 72D;
    /** Hard horizontal wall. */
    public static final double HARD = 112D;
    /** Altitude band for goals, relative to the Chaos Crystal. */
    public static final double FLOOR = -16D, CEILING = 72D;
    /** Hard altitude limits. */
    public static final double HARD_FLOOR = -32D, HARD_CEILING = 96D;
    /** Where it heads when flying home: above the crystal at patrol height. */
    public static final double HOME_HEIGHT = 36D;

    private GuardianLeash() {}

    private static double cx(BlockPos origin) { return origin.getX() + 0.5D; }
    private static double cz(BlockPos origin) { return origin.getZ() + 0.5D; }

    /** Horizontal distance from the Chaos Crystal. */
    public static double horizontal(Vec3 pos, BlockPos origin) {
        double dx = pos.x - cx(origin), dz = pos.z - cz(origin);
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** {@code goal} pulled inside the goal radius and altitude band. */
    public static Vec3 goal(Vec3 goal, BlockPos origin) {
        double dx = goal.x - cx(origin), dz = goal.z - cz(origin);
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance > RADIUS) {
            dx *= RADIUS / distance;
            dz *= RADIUS / distance;
        }
        double y = Mth.clamp(goal.y, origin.getY() + FLOOR, origin.getY() + CEILING);
        return new Vec3(cx(origin) + dx, y, cz(origin) + dz);
    }

    /** Whether the guardian should fly home this tick ({@code returning}: it already was). */
    public static boolean returning(boolean returning, Vec3 pos, BlockPos origin) {
        double distance = horizontal(pos, origin), height = pos.y - origin.getY();
        if (returning) return distance > HOME || height > CEILING || height < FLOOR;
        return distance > RETURN || height > CEILING + 16D || height < FLOOR - 8D;
    }

    /** The point it flies home to. */
    public static Vec3 home(BlockPos origin) {
        return new Vec3(cx(origin), origin.getY() + HOME_HEIGHT, cz(origin));
    }

    /**
     * 0 inside {@link #STEER} or when not heading outward, rising to 1 at {@link #RETURN} when heading straight out:
     * how much harder the glider must turn back in.
     */
    public static double pressure(Vec3 pos, Vec3 heading, BlockPos origin) {
        double dx = pos.x - cx(origin), dz = pos.z - cz(origin);
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance <= STEER || heading.horizontalDistanceSqr() < 1.0E-8) return 0D;
        double outward = (heading.x * dx + heading.z * dz) / (distance * heading.horizontalDistance());
        if (outward <= 0) return 0D;
        return Mth.clamp((distance - STEER) / (RETURN - STEER), 0D, 1D) * Math.max(0.35D, outward);
    }

    /** {@code step} cut back so that it never carries the guardian further out than the hard wall or its current distance. */
    public static Vec3 constrain(Vec3 pos, Vec3 step, BlockPos origin) {
        Vec3 next = pos.add(step);
        double dx = next.x - cx(origin), dz = next.z - cz(origin);
        double distance = Math.sqrt(dx * dx + dz * dz);
        double limit = Math.max(HARD, horizontal(pos, origin));
        if (distance > limit) {
            dx *= limit / distance;
            dz *= limit / distance;
        }
        double height = pos.y - origin.getY();
        double y = Mth.clamp(next.y, origin.getY() + Math.min(HARD_FLOOR, height), origin.getY() + Math.max(HARD_CEILING, height));
        return new Vec3(cx(origin) + dx - pos.x, y - pos.y, cz(origin) + dz - pos.z);
    }
}
