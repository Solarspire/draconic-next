package net.solarspire.draconicnext.common.mixin;

import net.minecraft.world.entity.ExperienceOrb;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ExperienceOrb.class)
public interface ExperienceOrbAge {
    @Accessor("age") int de$getAge();
    @Accessor("age") void de$setAge(int age);
}
