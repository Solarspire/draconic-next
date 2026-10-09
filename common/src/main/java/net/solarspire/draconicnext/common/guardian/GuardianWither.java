package net.solarspire.draconicnext.common.guardian;

import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import java.lang.reflect.Field;

/**
 * Withers summoned by the ground effect attack. Unlike vanilla withers they hunt only players (without needing line
 * of sight), never chew through the arena, drop nothing and give no experience.
 */
public class GuardianWither extends WitherBoss {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Field DESTROY_BLOCKS_TICK = findDestroyBlocksTick();

    public GuardianWither(EntityType<? extends GuardianWither> type, Level level) {
        super(type, level);
        this.xpReward = 0;
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createGuardianWitherAttributes() {
        return WitherBoss.createAttributes().add(Attributes.MAX_HEALTH, 450.0D).add(Attributes.MOVEMENT_SPEED, 1.4D)
                .add(Attributes.FLYING_SPEED, 1.4D).add(Attributes.FOLLOW_RANGE, 200.0D).add(Attributes.ARMOR, 6.0D);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        // Vanilla only targets non-undead mobs it can see, which makes the withers wander off in an arena fight.
        targetSelector.removeAllGoals(goal -> true);
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 0, false, false, null));
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        suppressBlockBreaking();
        super.customServerAiStep(level);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        boolean hurt = super.hurtServer(level, source, damage);
        suppressBlockBreaking();
        return hurt;
    }

    /**
     * Pins the private block-destruction countdown above zero.
     * A mixin accessor would be cleaner; reflection keeps the guardian family self contained.
     */
    public void suppressBlockBreaking() {
        if (DESTROY_BLOCKS_TICK == null) return;
        try {
            DESTROY_BLOCKS_TICK.setInt(this, 500);
        } catch (IllegalAccessException ignored) {
        }
    }

    private static Field findDestroyBlocksTick() {
        try {
            Field field = WitherBoss.class.getDeclaredField("destroyBlocksTick");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.error("Could not access WitherBoss.destroyBlocksTick; guardian withers may damage the arena.", e);
            return null;
        }
    }

    @Override protected boolean shouldDropLoot(ServerLevel level) { return false; }
    @Override protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean killedByPlayer) {}
    @Override public void checkDespawn() {}
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 512 * 512; }
}
