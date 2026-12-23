package net.solarspire.draconicnext.common.wireless;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Finds where a machine takes or gives energy, so a wireless crystal can be bound by clicking any part of it.
 * Machines larger than one block are described by a {@link Structure}, registered by the loader's mod integrations.
 */
public final class EnergyDevices {
    /** One block face that exposes energy. */
    public record Port(BlockPos pos, Direction side) {}

    /** Another mod's multiblock machines. {@link #owns} and {@link #root} are also called on the client. */
    public interface Structure {
        boolean owns(BlockState state);
        /** The block that identifies the whole machine; null while it is unknown, such as in an unloaded chunk. */
        BlockPos root(Level level, BlockPos pos);
        /** Candidate energy faces for the machine. {@code input} is true when the crystal drains the machine. Server only. */
        List<Port> ports(Level level, BlockPos root, boolean input);
    }

    private static final List<Structure> STRUCTURES = new ArrayList<>();
    private EnergyDevices() {}

    public static void register(Structure structure) { STRUCTURES.add(structure); }

    private static Structure structure(BlockState state) {
        for (Structure structure : STRUCTURES) if (structure.owns(state)) return structure;
        return null;
    }
    /** True when the block is part of a known multiblock machine; such blocks may have no block entity. */
    public static boolean structural(Level level, BlockPos pos) { return structure(level.getBlockState(pos)) != null; }

    /** The machine's identifying block: the position itself for ordinary blocks, null for a machine that is not fully loaded. */
    public static BlockPos root(Level level, BlockPos pos) {
        Structure structure = structure(level.getBlockState(pos));
        return structure == null ? pos : structure.root(level, pos);
    }

    /**
     * Faces of the machine at {@code pos} that expose energy, best first: the given face, then the nearest ones.
     * Never loads chunks. Empty when nothing there exposes energy.
     */
    public static List<Port> ports(Level level, BlockPos pos, Direction face, boolean input) {
        Structure structure = structure(level.getBlockState(pos));
        List<Port> candidates = new ArrayList<>();
        if (structure == null) {
            for (Direction side : Direction.values()) candidates.add(new Port(pos, side));
        } else {
            BlockPos root = structure.root(level, pos);
            if (root != null) candidates.addAll(structure.ports(level, root, input));
        }
        candidates.removeIf(port -> !DraconicNext.platform().hasEnergy(level, port.pos(), port.side()));
        candidates.sort(Comparator.<Port>comparingDouble(port -> port.pos().distSqr(pos)).thenComparing(port -> port.side() != face));
        return candidates;
    }
}
