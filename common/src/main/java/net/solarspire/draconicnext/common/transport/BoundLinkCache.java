package net.solarspire.draconicnext.common.transport;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Client view of bound dislocator partner locations for tooltips. Each link is queried at most every two seconds while
 * its tooltip is shown; the server answers with {@link BoundLinkInfoPayload}.
 */
public final class BoundLinkCache {
    /** Installed by the client setup; sends a query to the server. Null on dedicated servers. */
    public static volatile Consumer<String> requester;
    private static final Map<String, BoundLinkInfoPayload> KNOWN = new ConcurrentHashMap<>();
    private static final Map<String, Long> REQUESTED = new ConcurrentHashMap<>();
    private BoundLinkCache() {}

    public static void accept(BoundLinkInfoPayload info) { KNOWN.put(info.linkId(), info); }
    public static Component describe(String partnerId) {
        Consumer<String> send = requester;
        long now = System.currentTimeMillis();
        if (send != null && now - REQUESTED.getOrDefault(partnerId, 0L) > 2000) {
            if (REQUESTED.size() > 128) { REQUESTED.clear(); KNOWN.clear(); }
            REQUESTED.put(partnerId, now);
            send.accept(partnerId);
        }
        BoundLinkInfoPayload info = KNOWN.get(partnerId);
        if (info == null || info.kind() == BoundLinkInfoPayload.UNKNOWN) {
            return Component.translatable("info.de.bound_dislocator.bound_to").append(": ")
                    .append(Component.translatable("info.de.bound_dislocator.unknown_link")).withStyle(ChatFormatting.BLUE);
        }
        if (info.kind() == BoundLinkInfoPayload.PLAYER) return Component.translatable("info.de.bound_dislocator.in_player_inventory").withStyle(ChatFormatting.BLUE);
        return Component.translatable("info.de.bound_dislocator.bound_to").append(String.format(java.util.Locale.ROOT, ": %d, %d, %d (%s)",
                info.pos().getX(), info.pos().getY(), info.pos().getZ(), info.dimension())).withStyle(ChatFormatting.BLUE);
    }
}
