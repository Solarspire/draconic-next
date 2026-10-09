package net.solarspire.draconicnext.common.guardian.phase;

import net.solarspire.draconicnext.common.guardian.ArenaField;
import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.solarspire.draconicnext.common.guardian.GuardianClientHooks;
import net.solarspire.draconicnext.common.guardian.GuardianContent;
import net.solarspire.draconicnext.common.guardian.GuardianFightManager;
import net.solarspire.draconicnext.common.guardian.GuardianSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Charged attacks: the guardian hovers at its launch point and draws on the Chaos Crystal (the siphon) until charged,
 * immune meanwhile, with the Chaos Tide holding players in the arena. The renderer reads {@link #getChargeProgress()}
 * (0..1) and {@link #animState()} (a pulse falling from 1 to 0) to draw the siphon column from the arena origin.
 * <p>
 * A charge never builds in silence (docs/next/guardian.md section 1.4, "Charge warning"): it opens with a roar and an
 * action bar warning, a hum swells in every nearby player's head with crystal pulses quickening at the guardian, a sonic
 * charge-up plays in the last moments and the release is a boom.
 */
public abstract class ChargeUpPhase extends GuardianPhaseInstance {
    /** Sync function: restart the charge; the value is the new required charge time. */
    protected static final int SYNC_RECHARGE = 0;
    /** Ticks before release at which the sonic charge-up starts (the length of the warden's charge sound). */
    private static final int FINAL_WARNING = 34;
    /** Players this close to the guardian hear (and see) the warning, whether or not they are targets. */
    private static final double WARNING_RANGE = 224D;

    protected final ArenaField field = new ArenaField();
    protected int requiredChargeTime;
    protected int chargeTime;
    protected int chargedTime;
    protected boolean trapPlayers;
    protected boolean denyFlight;
    private final int initialChargeTime;
    private int pulseTimer;
    private int pulseLength;
    private @Nullable Vec3 anchor;
    /** Counts charges (the first and every recharge); the client starts one hum per charge. */
    private int chargeCycle;
    private int humCycle = -1;
    private boolean firstCharge;

    protected ChargeUpPhase(DraconicGuardian guardian, int requiredChargeTime) {
        super(guardian);
        this.initialChargeTime = requiredChargeTime;
        this.requiredChargeTime = requiredChargeTime;
    }

    @Override
    public void init() {
        requiredChargeTime = initialChargeTime;
        chargeTime = 0;
        chargedTime = 0;
        pulseTimer = 0;
        anchor = null;
        chargeCycle++;
        firstCharge = true;
        field.clear();
    }

    @Override public void end() { field.clear(); }

    /** Restarts the charge (server: also tells clients). Recharges are announced more quietly than the first charge. */
    protected void recharge(int ticks) {
        requiredChargeTime = Math.max(1, ticks);
        chargeTime = 0;
        chargedTime = 0;
        chargeCycle++;
        firstCharge = false;
        if (!guardian.level().isClientSide()) guardian.sendPhaseSync(SYNC_RECHARGE, requiredChargeTime);
    }

    @Override
    public void handleSync(int func, int value) {
        if (func == SYNC_RECHARGE) {
            requiredChargeTime = Math.max(1, value);
            chargeTime = 0;
            chargedTime = 0;
            chargeCycle++;
            firstCharge = false;
        }
    }

    private void advanceCharge() {
        if (chargeTime < requiredChargeTime) chargeTime++;
        else chargedTime++;
    }

    @Override
    public void serverTick(ServerLevel level) {
        if (anchor == null) anchor = guardian.position();
        if (chargeTime == 0 && chargedTime == 0 && firstCharge) announce(level);
        advanceCharge();
        int remaining = requiredChargeTime - chargeTime;
        if (remaining == FINAL_WARNING || (remaining > 0 && remaining < FINAL_WARNING && chargeTime == 1)) finalWarning(level);
        if (chargeTime == requiredChargeTime && chargedTime == 0) release(level);
        if (!isCharged()) watchNearest(level);
        GuardianFightManager fight = guardian.fight();
        BlockPos origin = guardian.arenaOrigin();
        if (fight != null && origin != null) field.serverTick(guardian, fight, origin, (float) getChargeProgress(), trapPlayers, denyFlight);
    }

    /** Translation key of this attack's action bar warning. */
    protected String warningKey() {
        return "msg.draconicnext.guardian.charge." + type().name().toLowerCase(Locale.ROOT);
    }

    private List<ServerPlayer> listeners(ServerLevel level) {
        List<ServerPlayer> players = new ArrayList<>();
        for (ServerPlayer player : level.players()) {
            if (!player.isSpectator() && player.distanceToSqr(guardian) <= WARNING_RANGE * WARNING_RANGE) players.add(player);
        }
        return players;
    }

    /** The charge begins: a roar, the beacon's power-up and a warning on the action bar. */
    private void announce(ServerLevel level) {
        GuardianSounds.play(level, guardian.getX(), guardian.getY(), guardian.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 10F, 0.7F,
                WARNING_RANGE);
        Component warning = Component.translatable(warningKey()).withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD);
        for (ServerPlayer player : listeners(level)) {
            GuardianSounds.play(level, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.2F, 0.6F, 4D);
            player.sendSystemMessage(warning, true);
        }
    }

    /** The last moments: the sonic charge-up rises in every listener's head. */
    private void finalWarning(ServerLevel level) {
        for (ServerPlayer player : listeners(level)) {
            GuardianSounds.play(level, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE,
                    firstCharge ? 1.6F : 0.9F, firstCharge ? 0.8F : 1.1F, 4D);
        }
    }

    /** Charged: a boom and a roar for the first release, a sharp discharge for each recharge. */
    private void release(ServerLevel level) {
        double x = guardian.getX(), y = guardian.getY(), z = guardian.getZ();
        if (firstCharge) {
            GuardianSounds.play(level, x, y, z, "guardian_boom", 12F, 0.8F, WARNING_RANGE);
            GuardianSounds.play(level, x, y, z, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 12F, 0.9F, WARNING_RANGE);
        } else {
            GuardianSounds.play(level, x, y, z, "guardian_discharge", 8F, 1.3F, WARNING_RANGE);
        }
        level.sendParticles(ColorParticleOption.create(ParticleTypes.FLASH, 0xFFE060FF), true, true, x, y, z, 1, 0, 0, 0, 0);
    }

    /** While charging the guardian keeps its eyes on the closest player. */
    private void watchNearest(ServerLevel level) {
        Player nearest = level.getNearestPlayer(guardian.getX(), guardian.getY(), guardian.getZ(), 224D, false);
        if (nearest != null && nearest.isAlive()) guardian.turnToward(nearest.position(), 6F);
    }

    @Override
    public void clientTick() {
        advanceCharge();
        BlockPos origin = guardian.arenaOrigin();
        Player player = GuardianClientHooks.get().localPlayer();
        if (origin == null || player == null || player.distanceToSqr(guardian) > WARNING_RANGE * WARNING_RANGE) return;
        var level = guardian.level();
        float progress = (float) getChargeProgress();
        if (!isCharged()) {
            if (humCycle != chargeCycle) {
                humCycle = chargeCycle;
                int cycle = chargeCycle;
                GuardianClientHooks.get().playChargeSound(guardian, this::getChargeProgress, () -> isEnded() || isCharged() || chargeCycle != cycle);
            }
            if (pulseTimer <= 0) {
                pulseLength = pulseTimer = Math.max(4, (int) (14F - progress * 10F));
                level.playLocalSound(guardian.getX(), guardian.getY(), guardian.getZ(), GuardianContent.get().sound("guardian_crystal_beam"),
                        SoundSource.HOSTILE, 48F, 0.9F + progress * 0.9F, false);
                // Without shaders portal particles stand in for the siphon column.
                if (!GuardianClientHooks.get().drawsChargeSiphon()) siphonParticles(origin);
            } else {
                pulseTimer--;
            }
        } else if (pulseTimer > 0) {
            pulseTimer--;
        }
        if (isValidTarget(player)) field.clientTick(guardian, player, origin, progress, trapPlayers, denyFlight, random);
    }

    private void siphonParticles(BlockPos origin) {
        double ox = origin.getX() + 0.5, oy = origin.getY() + 0.5, oz = origin.getZ() + 0.5;
        for (int i = 0; i < 28; i++) {
            double t = random.nextDouble();
            double x = ox + (guardian.getX() - ox) * t, y = oy + (guardian.getY() - oy) * t, z = oz + (guardian.getZ() - oz) * t;
            guardian.level().addParticle(ParticleTypes.PORTAL, true, true, x, y, z, 0, 0.15, 0);
        }
    }

    /** 1 right after a charge pulse, falling to 0 before the next. */
    public float animState() { return pulseTimer > 0 && pulseLength > 0 ? pulseTimer / (float) pulseLength : 0F; }

    /** Charge progress, 0..1 (clamped). */
    public double getChargeProgress() { return requiredChargeTime <= 0 ? 1D : Math.min(1D, chargeTime / (double) requiredChargeTime); }

    public boolean isCharged() { return chargeTime >= requiredChargeTime; }

    /** Immune while drawing on the crystal. */
    @Override public boolean invulnerable() { return !isCharged(); }

    @Override public @Nullable Vec3 targetLocation() { return anchor; }
}
