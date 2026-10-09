package net.solarspire.draconicnext.common.block;

import net.solarspire.draconicnext.api.energy.EnergyStore;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Supplier;

/**
 * Block energy exposed through each loader's native API. Features register here during content construction;
 * loaders adapt every entry with endpoint-owned transaction journals. A null store hides the side.
 */
public final class EnergyEndpoints {
    public record Endpoint<T extends BlockEntity & EnergyOwner>(Supplier<BlockEntityType<T>> type, BiFunction<T, Direction, EnergyStore> store) {}
    private static final List<Endpoint<?>> ENTRIES = new ArrayList<>();
    public static final List<Endpoint<?>> ALL = Collections.unmodifiableList(ENTRIES);
    public static <T extends BlockEntity & EnergyOwner> void register(Supplier<BlockEntityType<T>> type, BiFunction<T, Direction, EnergyStore> store) {
        ENTRIES.add(new Endpoint<>(type, store));
    }
    private EnergyEndpoints() {}
}
