package net.solarspire.draconicnext.common.world;

import net.minecraft.server.level.ServerLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Server-thread work spread over level ticks, driven by {@code ServerLevelTickMixin}.
 * Keys are weak so unloaded levels are not retained; tasks are not persisted.
 */
public final class WorldTasks {
    /** Returns true once finished. */
    @FunctionalInterface
    public interface Task {
        boolean tick(ServerLevel level);
    }

    private static final Map<ServerLevel, List<Task>> TASKS = new WeakHashMap<>();

    private WorldTasks() {}

    /** Server thread only. */
    public static void add(ServerLevel level, Task task) {
        TASKS.computeIfAbsent(level, key -> new ArrayList<>()).add(task);
    }

    /** Called at the end of every server level tick. */
    public static void tick(ServerLevel level) {
        List<Task> tasks = TASKS.get(level);
        if (tasks == null) return;
        // Tasks may schedule follow-up tasks; run a snapshot and keep anything added meanwhile.
        List<Task> running = new ArrayList<>(tasks);
        tasks.clear();
        List<Task> remaining = new ArrayList<>();
        for (Task task : running) {
            if (!task.tick(level)) remaining.add(task);
        }
        tasks.addAll(0, remaining);
        if (tasks.isEmpty()) TASKS.remove(level);
    }
}
