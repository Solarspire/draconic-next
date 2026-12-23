package net.solarspire.draconicnext.neoforge;

import com.hbm.blocks.multiblock.MultiblockCoreBlock;
import com.hbm.blocks.multiblock.MultiblockSurface;
import com.hbm.capability.NtmCapabilities.CapRole;
import net.solarspire.draconicnext.common.wireless.EnergyDevices;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import java.util.ArrayList;
import java.util.List;

/**
 * NTM NEXT machines: one core block entity plus cells without block entities, with energy only at certain cell faces.
 * Loaded only when NTM NEXT is installed; it is a compile-only dependency.
 */
final class NtmNextMachines implements EnergyDevices.Structure {
    private NtmNextMachines() {}
    static void register() {
        try {
            // Resolve the classes now, so a changed NTM NEXT disables the integration instead of failing on use.
            MultiblockSurface.class.getMethod("forEachActiveFace", MultiblockCoreBlock.class, BlockPos.class, Direction.class,
                    CapRole.class, MultiblockSurface.ActiveFaceVisitor.class);
            MultiblockSurface.class.getMethod("coreOfAny", Level.class, BlockPos.class);
            MultiblockSurface.class.getMethod("foldedCore", BlockState.class);
            MultiblockSurface.class.getMethod("isSurface", BlockState.class);
            EnergyDevices.register(new NtmNextMachines());
        } catch (ReflectiveOperationException | LinkageError changed) {
            com.mojang.logging.LogUtils.getLogger().warn("NTM NEXT changed its multiblock API; wireless crystals only reach its single blocks and clicked ports", changed);
        }
    }

    @Override public boolean owns(BlockState state) { return MultiblockSurface.isSurface(state); }
    @Override public BlockPos root(Level level, BlockPos pos) { return MultiblockSurface.coreOfAny(level, pos); }
    @Override public List<EnergyDevices.Port> ports(Level level, BlockPos root, boolean input) {
        BlockState state = level.getBlockState(root);
        MultiblockCoreBlock core = MultiblockSurface.foldedCore(state);
        if (core == null) return List.of();
        Direction facing = state.getValue(MultiblockCoreBlock.FACING);
        List<EnergyDevices.Port> ports = faces(core, root, facing, input ? CapRole.POWER_OUT : CapRole.POWER_IN);
        // A machine without a port for this direction still links; the crystal's mode can be switched afterwards.
        return ports.isEmpty() ? faces(core, root, facing, input ? CapRole.POWER_IN : CapRole.POWER_OUT) : ports;
    }
    private static List<EnergyDevices.Port> faces(MultiblockCoreBlock core, BlockPos root, Direction facing, CapRole role) {
        List<EnergyDevices.Port> faces = new ArrayList<>();
        MultiblockSurface.forEachActiveFace(core, root, facing, role, (cell, side) -> faces.add(new EnergyDevices.Port(cell.immutable(), side)));
        return faces;
    }
}
