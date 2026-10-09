package net.solarspire.draconicnext.common.wireless.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

/**
 * The crystal screen's "Identify" action: for 4 seconds a
 * line of tier-coloured dust marks the link from the crystal to the chosen crystal or device. {@link #active()} exposes
 * the running links so a renderer can draw a beam instead.
 */
public final class CrystalIdentifyEffect {
    /** Crystal effect colours per tier (basic, wyvern, draconic, chaotic). */
    private static final int[] COLOURS = {0x40D8FF, 0xB848FF, 0xFF9E2E, 0x9E0D38};
    public static final class Link {
        public final BlockPos crystal;
        public final Vec3 target;
        public final int tier;
        public int timeout = 80;
        Link(BlockPos crystal, Vec3 target, int tier) { this.crystal = crystal; this.target = target; this.tier = tier; }
    }
    private static final List<Link> ACTIVE = new ArrayList<>();

    private CrystalIdentifyEffect() {}
    public static List<Link> active() { return ACTIVE; }

    /** {@code face} is the linked side of a wireless receiver (the beam ends 0.6 out from it), or -1 for crystal links. */
    public static void start(BlockPos crystal, BlockPos target, int face, int tier) {
        Vec3 end = Vec3.atCenterOf(target);
        if (face >= 0) end = end.add(Vec3.atLowerCornerOf(net.minecraft.core.Direction.from3DDataValue(face).getUnitVec3i()).scale(0.6));
        ACTIVE.add(new Link(crystal.immutable(), end, Math.clamp(tier, 0, 3)));
    }

    /** Registered as a client tick task. */
    public static void tick() {
        var level = Minecraft.getInstance().level;
        if (level == null) { ACTIVE.clear(); return; }
        var random = level.getRandom();
        ACTIVE.removeIf(link -> --link.timeout < 0);
        for (Link link : ACTIVE) {
            if (link.timeout % 2 != 0) continue;
            Vec3 start = Vec3.atCenterOf(link.crystal), delta = link.target.subtract(start);
            int points = Math.min(96, Math.max(2, (int) (delta.length() / 0.3)));
            float scale = 0.5F + link.timeout * 0.0125F;
            var particle = new DustParticleOptions(COLOURS[link.tier], scale);
            for (int i = 0; i <= points; i++) {
                Vec3 at = start.add(delta.scale(i / (double) points));
                level.addParticle(particle, at.x + (random.nextDouble() - 0.5) * 0.05, at.y + (random.nextDouble() - 0.5) * 0.05,
                        at.z + (random.nextDouble() - 0.5) * 0.05, 0, 0, 0);
            }
        }
    }
}
