package net.solarspire.draconicnext.common.armor.client.pose;

import org.jspecify.annotations.Nullable;

/** How one submitted armor piece is posed. Asked on the render thread when the piece is drawn, after its layer has run. */
@FunctionalInterface
public interface ArmorPose {
    /** The pose of a limb, or null to leave armor on that limb on the vanilla model part. */
    @Nullable PartPose part(Limb limb);
}
