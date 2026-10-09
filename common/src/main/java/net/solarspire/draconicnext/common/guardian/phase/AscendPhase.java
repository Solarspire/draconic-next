package net.solarspire.draconicnext.common.guardian.phase;

import net.solarspire.draconicnext.api.guardian.GuardianPhase;
import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Flies to the launch point of the queued charged attack, then starts it. */
public class AscendPhase extends GuardianPhaseInstance {
    private static final int TIMEOUT = 140;
    private static final double ARRIVED = 8D;
    private @Nullable GuardianPhase next;
    private @Nullable Vec3 launch;
    private int ticks;

    public AscendPhase(DraconicGuardian guardian) { super(guardian); }

    @Override public GuardianPhase type() { return GuardianPhase.ASCEND; }

    /** Queues {@code attack} and picks its launch point (high over the crystal, or low for the nova). */
    public void launch(GuardianPhase attack) {
        next = attack;
        var rules = DraconicGuardian.rules();
        launch = guardian.arenaPoint(attack == GuardianPhase.NOVA ? rules.novaOffset() : rules.launchOffset());
    }

    @Override
    public void init() {
        next = null;
        launch = null;
        ticks = 0;
    }

    @Override
    public void serverTick(ServerLevel level) {
        if (next == null || launch == null) {
            guardian.phases().set(GuardianPhase.CIRCLE);
            return;
        }
        if (++ticks >= TIMEOUT || guardian.position().distanceToSqr(launch) < ARRIVED * ARRIVED) guardian.phases().set(next);
    }

    @Override public @Nullable Vec3 targetLocation() { return launch; }
    // 1.12.2 approach pace: flat out until the last 24 blocks.
    @Override public double cruiseSpeed() { return 2.6D; }
    @Override public double acceleration() { return 0.2D; }
    @Override public float turnRate() { return 7F; }
    @Override public double climbRate() { return 2.6D; }
    @Override public double arrivalRadius() { return 24D; }
}
