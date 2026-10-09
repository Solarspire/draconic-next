package net.solarspire.draconicnext.common.machines.mixin;

import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Vanilla has no way to clear persistence; the stabilized spawner releases its temporarily persistent mobs. */
@Mixin(Mob.class)
public interface MobPersistenceAccessor {
    @Accessor("persistenceRequired") void de$setPersistenceRequired(boolean required);
}
