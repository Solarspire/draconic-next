package net.solarspire.draconicnext.common.transport;

import net.solarspire.draconicnext.common.particle.CustomParticleOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Portal cell: remembers its receptacle as an offset and emits drifting motes on the client. */
public final class DislocatorPortalBlockEntity extends BlockEntity {
    private BlockPos masterOffset;
    public DislocatorPortalBlockEntity(BlockPos pos, BlockState state) { super(TransportContent.get().portalEntity.get(), pos, state); }
    public void setMaster(BlockPos master) { masterOffset = master.subtract(worldPosition); setChanged(); }
    public BlockPos master() { return masterOffset == null ? null : worldPosition.offset(masterOffset); }

    /**
     * A mote leaves a random point of the far face and drifts a third of a block through the plane towards the local
     * player. Motes thin out with the square of the viewing distance (one per tick nearby, about one in 40 at 40 blocks).
     */
    public static void clientTick(Level level, BlockPos pos, BlockState state, DislocatorPortalBlockEntity portal) {
        Player viewer = null;
        for (var candidate : level.players()) if (candidate.isLocalPlayer()) viewer = candidate;
        if (viewer == null || !(state.getBlock() instanceof DislocatorPortalBlock)) return;
        var random = level.getRandom();
        double distanceSq = viewer.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
        if (random.nextDouble() * (1 + distanceSq / 40) > 1) return;
        // Stars start on the face towards the viewer and fall 2.5 to 4 blocks into the portal.
        double u = .1 + random.nextDouble() * .8, v = .1 + random.nextDouble() * .8, drift = 2.5 + random.nextDouble() * 1.5;
        double x = pos.getX(), y = pos.getY(), z = pos.getZ();
        double sx, sy, sz, tx, ty, tz;
        switch (state.getValue(DislocatorPortalBlock.AXIS)) {
            // Start on the face nearest the viewer and fall away from them, into the portal.
            case X -> {
                double side = viewer.getX() < x + .5 ? 0 : 1, toward = side == 0 ? drift : -drift;
                sx = x + side; sy = y + u; sz = z + v; tx = sx + toward; ty = sy; tz = sz;
            }
            case Z -> {
                double side = viewer.getZ() < z + .5 ? 0 : 1, toward = side == 0 ? drift : -drift;
                sx = x + u; sy = y + v; sz = z + side; tx = sx; ty = sy; tz = sz + toward;
            }
            default -> {
                double side = viewer.getEyeY() < y + .5 ? 0 : 1, toward = side == 0 ? drift : -drift;
                sx = x + u; sy = y + side; sz = z + v; tx = sx; ty = sy + toward; tz = sz;
            }
        }
        // They draw through blocks, so only for a viewer who can actually see this face.
        var eye = viewer.getEyePosition();
        var face = new net.minecraft.world.phys.Vec3(sx, sy, sz);
        var hit = level.clip(new net.minecraft.world.level.ClipContext(eye, face, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, viewer));
        if (hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS && hit.getLocation().distanceToSqr(eye) < face.distanceToSqr(eye) - .25) return;
        level.addAlwaysVisibleParticle(CustomParticleOptions.effect(CustomParticleOptions.Kind.PORTAL, -1, 1, tx, ty, tz, 0), sx, sy, sz, 0, 0, 0);
    }
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.storeNullable("receptacle", BlockPos.CODEC, masterOffset);
    }
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        masterOffset = input.read("receptacle", BlockPos.CODEC).orElse(null);
    }
}
