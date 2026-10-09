package net.solarspire.draconicnext.common.transport;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Last reported holder of every point-to-point bound dislocator half: carried by a player or stored in a block
 * (receptacle, pedestal). Server-wide registry kept in the overworld's saved data.
 */
public final class BoundLinkData extends SavedData {
    public record Holder(Optional<UUID> player, ResourceKey<Level> dimension, BlockPos pos) {
        static final Codec<Holder> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.optionalFieldOf("player").forGetter(Holder::player),
                ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(Holder::dimension),
                BlockPos.CODEC.fieldOf("pos").forGetter(Holder::pos)
        ).apply(instance, Holder::new));
    }
    private static final Codec<BoundLinkData> CODEC = Codec.unboundedMap(Codec.STRING, Holder.CODEC)
            .xmap(BoundLinkData::new, data -> data.links);
    /*
     * Vanilla requires a non-null fixer type; command storage fixers never touch this payload, and data written by the
     * running version is not upgraded.
     */
    private static final SavedDataType<BoundLinkData> TYPE = new SavedDataType<>(DraconicNext.id("bound_dislocator_links"),
            BoundLinkData::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    private final Map<String, Holder> links;

    public BoundLinkData() { this(Map.of()); }
    private BoundLinkData(Map<String, Holder> links) { this.links = new HashMap<>(links); }

    public static BoundLinkData get(MinecraftServer server) { return server.overworld().getDataStorage().computeIfAbsent(TYPE); }
    public Holder get(String linkId) { return links.get(linkId); }
    public void carriedBy(String linkId, UUID player, ResourceKey<Level> dimension, BlockPos pos) {
        Holder holder = new Holder(Optional.of(player), dimension, pos);
        Holder previous = links.put(linkId, holder);
        // Only a change of carrier is persisted; the carried position is advisory.
        if (previous == null || !previous.player().equals(holder.player())) setDirty();
    }
    public void storedAt(String linkId, ResourceKey<Level> dimension, BlockPos pos) {
        Holder holder = new Holder(Optional.empty(), dimension, pos.immutable());
        if (!holder.equals(links.put(linkId, holder))) setDirty();
    }
    public void remove(String linkId) { if (links.remove(linkId) != null) setDirty(); }
}
