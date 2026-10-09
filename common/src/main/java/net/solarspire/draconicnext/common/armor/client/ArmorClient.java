package net.solarspire.draconicnext.common.armor.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.armor.ArmorActionPayload;
import net.solarspire.draconicnext.common.armor.ArmorContent;
import net.solarspire.draconicnext.common.armor.ArmorSettings;
import net.solarspire.draconicnext.common.armor.ShieldHitPayload;
import net.solarspire.draconicnext.common.client.ClientRegistrar;
import net.solarspire.draconicnext.common.client.DEClientSetup;
import net.solarspire.draconicnext.common.tools.client.ToolsClient;
import com.mojang.blaze3d.platform.InputConstants;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/** Armor keys, the shield hit effect state, HUD state, the custom arrow renderer and the bow pull model property. */
public final class ArmorClient {
    private ArmorClient() {}
    /**
     * Static so every loader registration pass sees the same mappings. Defaults: toggle flight, toggle shields and the
     * config screen unbound; armor profile change ALT + backslash (see {@link #armorProfilePressed}).
     */
    private static final class Keys {
        static final KeyMapping TOGGLE_FLIGHT = key("key.draconicnext.toggleFlight", InputConstants.UNKNOWN.getValue());
        static final KeyMapping TOGGLE_SHIELDS = key("key.draconicnext.toggleShields", InputConstants.UNKNOWN.getValue());
        static final KeyMapping ARMOR_PROFILE = key("key.draconicnext.armorProfileChange", InputConstants.KEY_BACKSLASH);
        static final KeyMapping ARMOR_CONFIG = key("key.draconicnext.armorConfig", InputConstants.UNKNOWN.getValue());
        private static KeyMapping key(String name, int key) { return new KeyMapping(name, key, DEClientSetup.KEYS); }
    }
    /** Remaining shield fraction and the client tick of the last hit, by entity id. */
    private record Hit(float power, long tick) {}
    /** Shield sphere tint input and fade for one render frame. */
    public record ShieldFlash(float power, float alpha) {}
    /** Flash length in ticks (0.85 s). */
    private static final int SHIELD_FLASH_TICKS = 17;
    private static final Int2ObjectOpenHashMap<Hit> SHIELD_HITS = new Int2ObjectOpenHashMap<>();
    private static long ticks;
    /** The local player's shield entropy (0-1) as last reported by the server. */
    private static float localStrain;
    public static float localStrain() { return localStrain; }
    public static void onShieldState(net.solarspire.draconicnext.common.armor.ShieldStatePayload payload) { localStrain = payload.entropy(); }

    public static void register(ClientRegistrar registrar) {
        registrar.keyMapping(Keys.TOGGLE_FLIGHT);
        registrar.keyMapping(Keys.TOGGLE_SHIELDS);
        registrar.keyMapping(Keys.ARMOR_PROFILE);
        registrar.keyMapping(Keys.ARMOR_CONFIG);
        registrar.clientTick(ArmorClient::tick);
        registrar.entityRenderer(ArmorContent.get().arrow.get(), CustomArrowRenderer::new);
        registrar.rangeSelectProperty(BowDrawProperty.ID, BowDrawProperty.MAP_CODEC);
    }

    private static void tick() {
        ticks++;
        SHIELD_HITS.values().removeIf(hit -> ticks - hit.tick > SHIELD_FLASH_TICKS);
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.player;
        ArmorHud.tick(player);
        if (player == null) return;
        boolean free = minecraft.gui.screen() == null;
        while (Keys.TOGGLE_FLIGHT.consumeClick()) if (free) toggleFlight(player);
        while (Keys.TOGGLE_SHIELDS.consumeClick()) if (free) send(ArmorActionPayload.Action.TOGGLE_SHIELDS);
        while (Keys.ARMOR_PROFILE.consumeClick()) if (free && armorProfilePressed(minecraft)) send(ArmorActionPayload.Action.CYCLE_ARMOR_PROFILES);
        while (Keys.ARMOR_CONFIG.consumeClick()) if (free) minecraft.gui.setScreen(new net.solarspire.draconicnext.common.tools.client.ToolConfigScreen());
    }
    /**
     * Key mappings have no modifiers. While the armor profile key shares its key with the tool profile key (both
     * default to backslash), ALT must be held for the armor profile; a separately bound key needs none.
     */
    private static boolean armorProfilePressed(Minecraft minecraft) {
        return !Keys.ARMOR_PROFILE.same(ToolsClient.PROFILE) || minecraft.hasAltDown();
    }
    /** True while ALT + the shared profile key means "armor profile", so the tool profile key should ignore the press. */
    public static boolean armorProfileClaimsToolKey(Minecraft minecraft) {
        return Keys.ARMOR_PROFILE.same(ToolsClient.PROFILE) && minecraft.hasAltDown();
    }
    private static void send(ArmorActionPayload.Action action) { DraconicNext.platform().sendToServer(ArmorActionPayload.of(action)); }

    /** Toggle-flight key: switches flight when the player may fly and tells the server. */
    private static void toggleFlight(Player player) {
        var abilities = player.getAbilities();
        if (!abilities.mayfly) return;
        abilities.flying = !abilities.flying;
        if (abilities.flying && player.onGround()) {
            player.setPos(player.getX(), player.getY() + 0.05, player.getZ());
            player.setDeltaMovement(player.getDeltaMovement().x, 0, player.getDeltaMovement().z);
        }
        player.onUpdateAbilities();
    }

    /** Strike sound and the shield sphere flash coloured from red (empty) to blue (full). */
    public static void onShieldHit(ShieldHitPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !(minecraft.level.getEntity(payload.entityId()) instanceof Player hit)) return;
        SHIELD_HITS.put(hit.getId(), new Hit(payload.power(), ticks));
        if (!ArmorSettings.get().disableShieldHitSound()) {
            minecraft.level.playLocalSound(hit.getX() + 0.5, hit.getY() + 0.5, hit.getZ() + 0.5, ArmorContent.get().shieldStrike.get(),
                    SoundSource.PLAYERS, 0.8F, 0.6F + 0.5F * payload.power() + minecraft.level.getRandom().nextFloat() * 0.08F, false);
        }
    }
    /** The current flash for an entity, or null. Alpha fades from 1 to 0 over the flash. */
    static ShieldFlash shieldFlash(int entityId) {
        Hit hit = SHIELD_HITS.get(entityId);
        if (hit == null) return null;
        // Smooth between ticks: the flash lasts long enough for whole-tick steps to show.
        float age = ticks - hit.tick + Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        return new ShieldFlash(hit.power, Math.max(0F, (SHIELD_FLASH_TICKS - age) / SHIELD_FLASH_TICKS));
    }
}
