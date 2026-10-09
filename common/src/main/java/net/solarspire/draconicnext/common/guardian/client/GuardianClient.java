package net.solarspire.draconicnext.common.guardian.client;

import net.solarspire.draconicnext.api.guardian.MusicStage;
import net.solarspire.draconicnext.common.client.ClientRegistrar;
import net.solarspire.draconicnext.common.guardian.DraconicGuardian;
import net.solarspire.draconicnext.common.guardian.GuardianBarPayload;
import net.solarspire.draconicnext.common.guardian.GuardianClientHooks;
import net.solarspire.draconicnext.common.guardian.GuardianContent;
import net.solarspire.draconicnext.common.guardian.GuardianWither;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.WitherBossRenderer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;

/** Client registration for the guardian family: renderers, soundtrack, effects, boss bar and local player access. */
public final class GuardianClient {
    private static int clientTicks;

    private GuardianClient() {}

    /** Client tick counter (pauses with the game) used as the guardian effects' animation clock. */
    public static int clientTicks() { return clientTicks; }

    @SuppressWarnings("unchecked")
    public static void register(ClientRegistrar registrar) {
        GuardianContent content = GuardianContent.get();
        registrar.entityRenderer(content.guardian.get(), DraconicGuardianRenderer::new);
        registrar.entityRenderer(content.crystal.get(), GuardianCrystalRenderer::new);
        registrar.entityRenderer(content.projectile.get(), GuardianProjectileRenderer::new);
        registrar.entityRenderer(content.implosion.get(), ChaosImplosionRenderer::new);
        registrar.entityRenderer(content.shatter.get(), ChaosCrystalShatterRenderer::new);
        // Guardian withers render exactly like vanilla withers.
        EntityRendererProvider<?> wither = (EntityRendererProvider<net.minecraft.world.entity.boss.wither.WitherBoss>) WitherBossRenderer::new;
        registrar.entityRenderer(content.wither.get(), (EntityRendererProvider<GuardianWither>) wither);
        registrar.blockEntityRenderer(content.chaosCrystalEntity.get(), ChaosCrystalRenderer::new);
        CrystalLinkShaders.register(registrar);
        registrar.clientTick(GuardianClient::tick);
        registrar.clientTick(GuardianMusic::tick);
        registrar.clientTick(GuardianDeathEffects::tick);
        registrar.clientTick(GuardianTitle::tick);
        GuardianClientHooks.install(new Hooks());
    }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            GuardianBossBar.clear();
            return;
        }
        if (!mc.isPaused()) clientTicks++;
    }

    private static final class Hooks implements GuardianClientHooks {
        @Override public Player localPlayer() { return Minecraft.getInstance().player; }
        @Override public boolean drawsChargeSiphon() { return net.solarspire.draconicnext.common.client.shader.ShaderSettings.useShaders(); }

        @Override
        public void playBeamSound(DraconicGuardian guardian, DoubleSupplier pitch, BooleanSupplier stopped) {
            Minecraft.getInstance().getSoundManager().play(new GuardianBeamSound(guardian, pitch, stopped));
        }

        @Override
        public void playChargeSound(DraconicGuardian guardian, DoubleSupplier progress, BooleanSupplier stopped) {
            Minecraft.getInstance().getSoundManager().play(new GuardianChargeSound(guardian, progress, stopped));
        }

        @Override public void setMusic(MusicStage stage) { GuardianMusic.setStage(stage); }

        @Override public void spawnBeamParticles(Vec3 start, Vec3 end, float power) { GuardianBeamParticle.spawnLine(start, end, power); }

        @Override public void updateBossBar(GuardianBarPayload info) { GuardianBossBar.update(info); }

        @Override public void spawnImplosionTracers(net.minecraft.world.entity.Entity vortex) { ChaosImplosionRenderer.spawnTracers(vortex); }

        @Override public void showTitle(net.solarspire.draconicnext.common.guardian.GuardianTitlePayload title) { GuardianTitle.show(title); }

        @Override public void spawnCrystalDebris(Vec3 pos, Vec3 motion, int variant) { ChaosDebrisParticle.spawn(pos, motion, variant); }
    }
}
