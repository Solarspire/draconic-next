package net.solarspire.draconicnext.common.mixin.client;

import net.solarspire.draconicnext.common.client.shader.ShaderPacks;
import net.solarspire.draconicnext.common.reactor.client.ReactorCollapsePass;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds the reactor collapse screen pass to the level frame graph right after the main pass, which in 26.3 draws terrain,
 * features, weather, the transparency composite and the always-on-top features, so before the hand and the HUD.
 */
@Mixin(LevelRenderer.class)
public abstract class ReactorCollapsePassMixin {
    @Shadow @Final private LevelTargetBundle targets;

    @Inject(method = "addMainPass", at = @At("TAIL"))
    private void draconicnext$reactorCollapse(FrameGraphBuilder frame, FeatureRenderDispatcher.PreparedFrame featureFrame, GpuBufferSlice fog,
            ChunkSectionsToRender chunkSections, boolean consistentDepthRequired, CallbackInfo callback) {
        ReactorCollapsePass.addToFrame(frame, targets);
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void draconicnext$levelStarts(CallbackInfo callback) {
        ShaderPacks.renderingLevel(true);
    }

    /** Iris finishes its image late in {@code render}, over anything the frame graph drew into the main target. */
    @Inject(method = "render", at = @At("RETURN"))
    private void draconicnext$reactorCollapseAfterShaderPack(CallbackInfo callback) {
        ShaderPacks.renderingLevel(false);
        ReactorCollapsePass.afterShaderPack();
    }
}
