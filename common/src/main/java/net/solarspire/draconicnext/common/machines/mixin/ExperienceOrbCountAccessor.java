package net.solarspire.draconicnext.common.machines.mixin;

import net.minecraft.world.entity.ExperienceOrb;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Merged orbs carry a count; the grinder needs it to gather the full experience value. */
@Mixin(ExperienceOrb.class)
public interface ExperienceOrbCountAccessor {
    @Accessor("count") int de$getCount();
}
