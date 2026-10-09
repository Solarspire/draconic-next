package net.solarspire.draconicnext.common.block;

import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.function.Consumer;

/**
 * Client effect seam for shared block entities. Client tickers call {@link #tick}; the client renderer setup installs the
 * implementation, so dedicated servers never resolve client classes. Effect state lives in {@link Holder#clientEffects}.
 */
public final class ClientEffectHooks {
    private static volatile Consumer<BlockEntity> ticker = blockEntity -> {};
    private ClientEffectHooks() {}
    public static void install(Consumer<BlockEntity> clientTicker) { ticker = clientTicker; }
    public static void tick(BlockEntity blockEntity) { ticker.accept(blockEntity); }

    /** Block entities that keep client-only presentation state (particles, orbs, sounds). */
    public interface Holder {
        Object clientEffects();
        void clientEffects(Object effects);
    }
}
