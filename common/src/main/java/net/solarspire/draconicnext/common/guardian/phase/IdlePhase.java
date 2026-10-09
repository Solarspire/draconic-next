package net.solarspire.draconicnext.common.guardian.phase;

import net.solarspire.draconicnext.api.guardian.GuardianPhase;
import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Holds position until something takes control (a fresh entity before its fight assigns {@code CIRCLE}). */
public class IdlePhase extends GuardianPhaseInstance {
    private @Nullable Vec3 anchor;

    public IdlePhase(DraconicGuardian guardian) { super(guardian); }

    @Override public GuardianPhase type() { return GuardianPhase.IDLE; }

    @Override public void init() { anchor = null; }

    @Override
    public void serverTick(ServerLevel level) {
        if (anchor == null) anchor = guardian.position();
        // A guardian that belongs to a fight never idles for long.
        if (guardian.fight() != null && guardian.tickCount > 20) guardian.phases().set(GuardianPhase.CIRCLE);
    }

    @Override public @Nullable Vec3 targetLocation() { return anchor; }
}
