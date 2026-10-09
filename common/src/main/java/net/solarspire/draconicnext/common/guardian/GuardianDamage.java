package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.common.DraconicNext;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * Guardian damage types ({@code data/draconicnext/damage_type/*.json}). Armour handling follows the vanilla
 * {@code bypasses_*} damage type tags those types are listed in; the fight itself treats damage generically.
 */
public final class GuardianDamage {
    public static final ResourceKey<DamageType> GUARDIAN = key("guardian");
    public static final ResourceKey<DamageType> GUARDIAN_LASER = key("guardian_laser");
    public static final ResourceKey<DamageType> GUARDIAN_PROJECTILE = key("guardian_projectile");
    public static final ResourceKey<DamageType> CRYSTAL_MOVED = key("chaos_crystal_moved");

    private GuardianDamage() {}

    private static ResourceKey<DamageType> key(String name) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, DraconicNext.id(name));
    }

    public static DamageSource source(Level level, ResourceKey<DamageType> type, Entity direct, Entity causing) {
        return new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(type), direct, causing);
    }

    public static DamageSource guardian(Entity guardian) { return source(guardian.level(), GUARDIAN, guardian, guardian); }
    public static DamageSource laser(Entity guardian) { return source(guardian.level(), GUARDIAN_LASER, guardian, guardian); }
    public static DamageSource projectile(Entity projectile, Entity shooter) { return source(projectile.level(), GUARDIAN_PROJECTILE, projectile, shooter); }
    public static DamageSource crystalMoved(Level level) { return source(level, CRYSTAL_MOVED, null, null); }
}
