package net.solarspire.draconicnext.common.tools.client;

import net.solarspire.draconicnext.common.DraconicNext;
import net.solarspire.draconicnext.common.armor.client.ArmorClient;
import net.solarspire.draconicnext.common.client.ClientRegistrar;
import net.solarspire.draconicnext.common.tools.ConfigurableItem;
import net.solarspire.draconicnext.common.tools.ToolActionPayload;
import net.solarspire.draconicnext.common.tools.ToolItem;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Tool keys (config screen, profile change, dig/attack area cycling) and the dig area preview.
 * Mappings are created once; loaders call {@link #register} once per registration event.
 */
public final class ToolsClient {
    public static final KeyMapping TOOL_CONFIG = new KeyMapping("key.draconicnext.toolConfig", InputConstants.KEY_C, net.solarspire.draconicnext.common.client.DEClientSetup.KEYS);
    public static final KeyMapping PROFILE = new KeyMapping("key.draconicnext.toolProfileChange", InputConstants.KEY_BACKSLASH, net.solarspire.draconicnext.common.client.DEClientSetup.KEYS);
    public static final KeyMapping CYCLE_DIG_AOE = new KeyMapping("key.draconicnext.cycleDigAOE", InputConstants.UNKNOWN.getValue(), net.solarspire.draconicnext.common.client.DEClientSetup.KEYS);
    public static final KeyMapping CYCLE_ATTACK_AOE = new KeyMapping("key.draconicnext.cycleAttackAOE", InputConstants.UNKNOWN.getValue(), net.solarspire.draconicnext.common.client.DEClientSetup.KEYS);
    private static final DustParticleOptions MARKER = new DustParticleOptions(0x00FFFF, 0.6F);
    private ToolsClient() {}

    public static void register(ClientRegistrar registrar) {
        for (KeyMapping mapping : new KeyMapping[]{TOOL_CONFIG, PROFILE, CYCLE_DIG_AOE, CYCLE_ATTACK_AOE}) registrar.keyMapping(mapping);
        registrar.clientTick(ToolsClient::tick);
        for (var menu : net.solarspire.draconicnext.common.tools.ToolsContent.get().junkFilterMenus) registrar.screen(menu.get(), JunkFilterScreen::new);
        registrar.entityRenderer(net.solarspire.draconicnext.common.tools.ToolsContent.get().arrowShockwave.get(), ArrowShockwaveRenderer::new);
        net.solarspire.draconicnext.common.tools.ToolTooltips.controlDown = () -> Minecraft.getInstance().hasControlDown();
    }

    private static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        if (player == null || minecraft.level == null) return;
        boolean free = minecraft.gui.screen() == null;
        ItemStack held = player.getMainHandItem();
        while (TOOL_CONFIG.consumeClick()) {
            if (free) minecraft.gui.setScreen(new ToolConfigScreen());
        }
        // ALT + the shared key is the armor profile binding only.
        while (PROFILE.consumeClick()) if (free && !ArmorClient.armorProfileClaimsToolKey(minecraft)) send(new ToolActionPayload(ToolActionPayload.Action.NEXT_PROFILE));
        while (CYCLE_DIG_AOE.consumeClick()) if (free) send(new ToolActionPayload(ToolActionPayload.Action.CYCLE_DIG_AOE, "", player.isShiftKeyDown() ? 1 : 0));
        while (CYCLE_ATTACK_AOE.consumeClick()) if (free) send(new ToolActionPayload(ToolActionPayload.Action.CYCLE_ATTACK_AOE, "", player.isShiftKeyDown() ? 1 : 0));
        if (minecraft.level.getGameTime() % 10 == 0) previewDigArea(minecraft, held);
    }
    private static void send(ToolActionPayload payload) { DraconicNext.platform().sendToServer(payload); }

    /** Marks each block face of the configured dig area that faces the player. */
    private static void previewDigArea(Minecraft minecraft, ItemStack stack) {
        if (!(stack.getItem() instanceof ToolItem tool) || !tool.type().mining() || !ConfigurableItem.flag(stack, "showDigAOE")) return;
        if (!(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        var level = minecraft.level;
        BlockPos origin = hit.getBlockPos();
        if (!tool.effective(level.getBlockState(origin))) return;
        Direction face = hit.getDirection();
        BlockPos[] area = tool.miningArea(stack, origin, face);
        if (area == null) return;
        int spawned = 0;
        for (BlockPos pos : BlockPos.betweenClosed(area[0], area[1])) {
            if (spawned >= 400) break;
            if (!tool.effective(level.getBlockState(pos)) || !level.isEmptyBlock(pos.relative(face))) continue;
            level.addParticle(MARKER, pos.getX() + 0.5 + face.getStepX() * 0.55, pos.getY() + 0.5 + face.getStepY() * 0.55,
                    pos.getZ() + 0.5 + face.getStepZ() * 0.55, 0, 0, 0);
            spawned++;
        }
    }
}
