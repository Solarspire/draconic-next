package net.solarspire.draconicnext.common.guardian;

import net.solarspire.draconicnext.common.DraconicNext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Per-dimension guardian fight storage: active fights, every island origin that
 * was ever armed (so world generation re-runs never restart a won fight) and the persisted kill counter.
 */
public final class GuardianFightData extends SavedData {
    public static final int SCHEMA_VERSION = 1;
    public static final Codec<GuardianFightData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("schema", SCHEMA_VERSION).forGetter(data -> SCHEMA_VERSION),
            GuardianFightManager.CODEC.listOf().optionalFieldOf("managers", List.of()).forGetter(data -> List.copyOf(data.managers)),
            BlockPos.CODEC.listOf().optionalFieldOf("armed_islands", List.of()).forGetter(data -> List.copyOf(data.armed)),
            Codec.INT.optionalFieldOf("guardians_killed", 0).forGetter(data -> data.guardiansKilled)
    ).apply(instance, GuardianFightData::new));
    /** Vanilla always runs the data fixer, so a fixer type with no structural fixes for this layout is required. */
    public static final SavedDataType<GuardianFightData> TYPE = new SavedDataType<>(DraconicNext.id("guardian_fights"),
            GuardianFightData::new, CODEC, net.minecraft.util.datafix.DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final List<GuardianFightManager> managers = new ArrayList<>();
    private final Set<BlockPos> armed = new LinkedHashSet<>();
    private int guardiansKilled;
    /** Running Devourer hand-offs. Not persisted: the ritual is a saved entity, only its glitched bar is lost. */
    private final List<DevourerSummonSequence> sequences = new ArrayList<>();
    /** Game time of the last tick, so loader hooks and the world task never double tick. Not persisted. */
    long lastTick = Long.MIN_VALUE;
    /** Whether the per-level tick task has been installed for this level instance. Not persisted. */
    boolean taskInstalled;

    public GuardianFightData() {}

    private GuardianFightData(int schema, List<GuardianFightManager> managers, List<BlockPos> armed, int guardiansKilled) {
        if (schema > SCHEMA_VERSION) throw new IllegalStateException("Unsupported guardian fight data schema " + schema + " (supported " + SCHEMA_VERSION + ")");
        this.managers.addAll(managers);
        this.armed.addAll(armed);
        this.guardiansKilled = guardiansKilled;
    }

    void bind(ServerLevel level) {
        for (GuardianFightManager manager : managers) manager.bind(level, this);
    }

    public List<GuardianFightManager> managers() { return managers; }

    public int guardiansKilled() { return guardiansKilled; }

    /** @return the new total. */
    int incrementGuardiansKilled() {
        guardiansKilled++;
        setDirty();
        return guardiansKilled;
    }

    void addSequence(DevourerSummonSequence sequence) { sequences.add(sequence); }

    boolean isArmed(BlockPos origin) { return armed.contains(origin); }

    void add(ServerLevel level, GuardianFightManager manager) {
        manager.bind(level, this);
        managers.add(manager);
        armed.add(manager.origin());
        setDirty();
    }

    void remove(GuardianFightManager manager) {
        managers.remove(manager);
        setDirty();
    }

    void tick() {
        for (GuardianFightManager manager : new ArrayList<>(managers)) {
            if (manager.isRemoved()) {
                managers.remove(manager);
                setDirty();
                continue;
            }
            manager.tick();
        }
        sequences.removeIf(sequence -> {
            sequence.tick();
            return sequence.isFinished();
        });
    }
}
