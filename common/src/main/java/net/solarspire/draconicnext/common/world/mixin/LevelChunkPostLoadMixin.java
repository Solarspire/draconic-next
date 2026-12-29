package net.solarspire.draconicnext.common.world.mixin;

import net.solarspire.draconicnext.common.world.scar.BlastScars;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Chunk load hook for ore retro generation and reactor blast scars on both loaders: a server chunk becoming full is checked for scar biome cells,
 * which {@link BlastScars} audits on the next level tick (reverting expired or orphaned cells).
 */
@Mixin(LevelChunk.class)
public abstract class LevelChunkPostLoadMixin {
    @Inject(method = "runPostLoad", at = @At("TAIL"))
    private void de$blastScarAudit(CallbackInfo callback) {
        LevelChunk chunk = (LevelChunk) (Object) this;
        if (chunk.getLevel() instanceof ServerLevel level) {
            BlastScars.onChunkLoaded(level, chunk);
            net.solarspire.draconicnext.common.world.OreRetroGen.onChunkLoaded(level, chunk);
        }
    }
}
