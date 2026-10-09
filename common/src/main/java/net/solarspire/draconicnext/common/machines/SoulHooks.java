package net.solarspire.draconicnext.common.machines;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;

/** Game hooks called from the machines mixins: reaper soul drops and core-on-spawner stabilization (docs/next/machines.md section 6). */
public final class SoulHooks {
    private static final TagKey<EntityType<?>> BOSSES = TagKey.create(Registries.ENTITY_TYPE, net.minecraft.resources.Identifier.fromNamespaceAndPath("c", "bosses"));
    private SoulHooks() {}

    /** Rolls for a soul (once per reaper level) when a player kills a mob, by hand or with their own projectile. */
    public static void onDeathLoot(LivingEntity entity, ServerLevel level, DamageSource source) {
        if (entity instanceof Player || !(source.getEntity() instanceof Player player) || player.isSpectator()) return;
        var config = MachinesContent.config();
        boolean boss = entity instanceof EnderDragon || entity instanceof WitherBoss || entity.getType().builtInRegistryHolder().is(BOSSES);
        if (boss && !config.allowBossSouls() || !config.allowsEntity(entity.getType())) return;
        int reaper = reaperLevel(level, player.getMainHandItem());
        if (!MachinesContent.rules().dropSoul(entity instanceof Animal, reaper, config.soulDropChance(), config.passiveSoulDropChance(),
                level.getRandom()::nextDouble)) return;
        level.addFreshEntity(new ItemEntity(level, entity.getX(), entity.getY(), entity.getZ(), MachinesContent.get().soul(entity.getType())));
    }

    /** Built-in reaper level of DE weapons plus the Reaper enchantment level. */
    public static int reaperLevel(ServerLevel level, ItemStack stack) {
        if (stack.isEmpty()) return 0;
        int reaper = stack.getItem() instanceof net.solarspire.draconicnext.common.tools.ReaperItem item ? item.reaperLevel(stack) : 0;
        var enchantment = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(MachinesContent.REAPER);
        if (enchantment.isPresent()) reaper += stack.getEnchantments().getLevel(enchantment.get());
        return reaper;
    }

    /** A DE core used on a vanilla spawner turns it into a stabilized spawner item holding the spawner's mob. Null when not applicable. */
    public static InteractionResult stabilize(UseOnContext context) {
        var content = MachinesContent.get();
        int tier = content.coreTier(context.getItemInHand());
        if (tier < 0) return null;
        var level = context.getLevel();
        var pos = context.getClickedPos();
        if (!(level.getBlockEntity(pos) instanceof SpawnerBlockEntity spawner)) return null;
        var player = context.getPlayer();
        if (player == null || !player.mayBuild() || !level.mayInteract(player, pos)) return InteractionResult.FAIL;
        if (level instanceof ServerLevel server) {
            var display = spawner.getSpawner().getOrCreateDisplayEntity(server, pos);
            ItemStack item = new ItemStack(content.spawner.get());
            item.set(content.spawnerTier.get(), tier);
            if (display != null) item.set(content.mobSoul.get(), BuiltInRegistries.ENTITY_TYPE.getKey(display.getType()));
            server.removeBlock(pos, false);
            server.addFreshEntity(new ItemEntity(server, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, item));
            if (!player.hasInfiniteMaterials()) context.getItemInHand().shrink(1);
        }
        return InteractionResult.SUCCESS;
    }
}
